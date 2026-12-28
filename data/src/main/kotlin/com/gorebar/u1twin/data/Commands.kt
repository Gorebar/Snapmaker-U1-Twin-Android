package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.model.CommandRejectedException
import com.gorebar.u1twin.domain.model.PrinterCommand
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal class Rpc(val method: String, val params: JsonObject = JsonObject(emptyMap()))

/**
 * The printer.control.* methods act at once; a script waits for its turn between G-code lines.
 * [metadata] is only needed to start a print.
 */
internal fun PrinterCommand.toRpc(metadata: JsonObject? = null): Rpc = when (this) {
    PrinterCommand.Pause -> Rpc("printer.print.pause")
    PrinterCommand.Resume -> Rpc("printer.print.resume")
    PrinterCommand.Cancel -> Rpc("printer.print.cancel")
    is PrinterCommand.SetSpeed -> control("print_speed", "percentage" to percent.coerceIn(10, 300))
    is PrinterCommand.SetFan -> control("main_fan", "speed" to percent.coerceIn(0, 100))
    // map 0: the index is a physical head, not a tool of the file.
    is PrinterCommand.SetHeadTemperature ->
        control("extruder_temp", "temp" to degrees.coerceIn(0, 300), "index" to head, "map" to 0)
    is PrinterCommand.SetBedTemperature -> control("bed_temp", "temp" to degrees.coerceIn(0, 100))
    is PrinterCommand.ExcludeObject -> script("EXCLUDE_OBJECT NAME=${quoted(name)}")
    // The printer pauses as the given layer begins.
    is PrinterCommand.PauseAfterLayer ->
        script(layer?.let { "SET_PAUSE_AT_LAYER ENABLE=1 LAYER=${it + 1}" } ?: "SET_PAUSE_AT_LAYER ENABLE=0")
    is PrinterCommand.SetLight -> script("SET_LED LED=cavity_led WHITE=${if (on) 1 else 0}")
    is PrinterCommand.Start -> script(startScript(metadata ?: JsonObject(emptyMap())))
}

/** Firmware 2.2.0 answers to the stop but goes on until its own limit, some six minutes after the start. */
internal val START_CAMERA = Rpc("camera.start_monitor", buildJsonObject { put("domain", "lan"); put("interval", 1) })
internal val STOP_CAMERA = Rpc("camera.stop_monitor", buildJsonObject { put("domain", "lan") })

private fun control(name: String, vararg params: Pair<String, Int>) =
    Rpc("printer.control.$name", JsonObject(params.associate { it.first to JsonPrimitive(it.second) }))

private fun script(line: String) = Rpc("printer.gcode.script", buildJsonObject { put("script", line) })

/** Same command the printer runs for its own app, with what it uses to check nozzles and calibrate flow. */
private fun PrinterCommand.Start.startScript(metadata: JsonObject): String = buildString {
    append("SDCARD_PRINT_FILE_WITH_PARAMETERS FILENAME=").append(quoted(fileName))
    append(" MAP_TABLE=\"").append(headByTool.entries.joinToString(", ", "[", "]") { "[${it.key}, ${it.value}]" }).append('"')
    for ((parameter, field) in START_FIELDS) {
        val value = metadata[field] ?: continue
        val text = if (field == "filament_type") {
            value.text().split(';').joinToString(", ", "[", "]") { "'${clean(it.ifEmpty { "NONE" })}'" }
        } else {
            python(value)
        }
        append(" $parameter=\"$text\"")
    }
}

/** Python literal, which is how the firmware reads lists. */
private fun python(value: JsonElement): String = when {
    value is JsonArray -> value.joinToString(", ", "[", "]") { python(it) }
    value is JsonPrimitive && value.isString -> "'${clean(value.content)}'"
    else -> clean(value.toString())
}

private fun clean(text: String) = text.filter { it.isLetterOrDigit() || it in " .,_+-" }

/** Klipper has no escapes here: a name with one of these would be cut or, worse, run as another command. */
private fun quoted(text: String): String {
    if (text.isEmpty() || text.any { it in "\"\\#;*" || it.isISOControl() }) {
        throw CommandRejectedException("Unsupported name: $text")
    }
    return "\"$text\""
}

private val START_FIELDS = listOf(
    "LINE_WIDTH" to "line_width",
    "LAYER_HEIGHT" to "layer_height",
    "NOZZLE_DIAMETER_LIST" to "nozzle_diameter_list",
    "NOZZLE_TEMP" to "nozzle_temp",
    "FILAMENT_TYPE" to "filament_type",
    "FILAMENT_FLOW_RATIO" to "filament_flow_ratio",
    "FILAMENT_MAX_VOLUMETRIC_SPEED" to "filament_max_volumetric_speed",
    "FILAMENT_USED_G" to "filament_weight",
    "FILAMENT_USED_MM" to "filament_used_mm",
    "FILAMENT_VOLUME_TYPE" to "filament_volume_type",
    "OUTER_WALL_SPEED_LIST" to "outer_wall_speed_list",
    "OUTER_WALL_ACCELERATION_LIST" to "outer_wall_acceleration_list",
    "PROCESS_FLOW_SUPPORT" to "process_flow_support",
)

/** Fails if the printer refused. Its messages often come as a dictionary with the text inside. */
internal fun checkAccepted(answer: JsonObject) {
    val failure = answer["error"] as? JsonObject
        ?: (answer["result"] as? JsonObject)?.takeIf { it["state"].text() == "error" }
        ?: return
    val raw = failure["message"].text()
    throw CommandRejectedException(INNER_MESSAGE.find(raw)?.groupValues?.get(1) ?: raw)
}

private val INNER_MESSAGE = Regex("""['"](?:msg|message)['"]\s*:\s*['"](.+?)['"]\s*[,}]""")
