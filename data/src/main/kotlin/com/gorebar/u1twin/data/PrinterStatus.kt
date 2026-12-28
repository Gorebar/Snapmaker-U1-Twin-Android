package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.model.Docking
import com.gorebar.u1twin.domain.model.Heater
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.PrintObject
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.model.Toolhead
import com.gorebar.u1twin.domain.model.Vec3
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.add

private const val PAUSE = "gcode_macro SET_PRINT_STATS_INFO"
private const val LIGHT = "led cavity_led"
private val EXTRUDERS = listOf("extruder", "extruder1", "extruder2", "extruder3")

/** Klipper objects the app listens to, with the fields it needs from each. */
internal val FULL_SUBSCRIPTION: JsonObject = subscription(motion = true)

/** Only fields that change a few times per layer: every message wakes the phone up. */
internal val LIGHT_SUBSCRIPTION: JsonObject = subscription(motion = false)

private fun subscription(motion: Boolean): JsonObject = buildJsonObject {
    fun fields(name: String, vararg fields: String) = putJsonArray(name) { fields.forEach { add(it) } }
    fields("display_status", "progress")
    fields(
        "print_task_config",
        "filament_color_rgba", "filament_type", "filament_exist", "extruder_map_table", "reprint_info",
    )
    if (motion) {
        fields("print_stats", "state", "message", "filename", "info", "total_duration")
        fields("virtual_sdcard", "file_position")
        fields("motion_report", "live_position", "live_velocity")
        fields("gcode_move", "homing_origin", "speed_factor")
        fields("fan", "speed")
        fields("exclude_object", "objects", "excluded_objects", "current_object")
        fields("heater_bed", "temperature", "target")
        fields(PAUSE, "pause_at_layer")
        fields(LIGHT, "color_data")
        EXTRUDERS.forEach { fields(it, "temperature", "target", "state", "switch_count") }
    } else {
        fields("print_stats", "state", "message", "filename", "info")
        fields("gcode_move", "speed_factor")
        EXTRUDERS.forEach { fields(it, "state") }
    }
}

/** Moonraker sends the full state once and then only what changed; this keeps the merged picture. */
internal class PrinterStatus {
    private val objects = mutableMapOf<String, JsonObject>()
    private var pieces = emptyList<PrintObject>()

    fun merge(update: JsonObject) {
        for ((name, fields) in update) {
            if (fields !is JsonObject) continue
            objects[name] = JsonObject(objects[name].orEmpty() + fields)
            // Parsed only when they change: this runs several times per second.
            if (name == "exclude_object" && "objects" in fields) pieces = fields["objects"].array().mapNotNull(::piece)
        }
    }

    fun toPrinter(eventTime: Double): Printer {
        val stats = objects["print_stats"]
        val info = stats?.get("info") as? JsonObject
        val file = objects["virtual_sdcard"]
        val task = objects["print_task_config"]
        val move = objects["gcode_move"]
        val live = objects["motion_report"]?.get("live_position").floats()
        val origin = move?.get("homing_origin").floats()
        fun axis(i: Int) = live.getOrElse(i) { 0f } - origin.getOrElse(i) { 0f }
        val colors = task?.get("filament_color_rgba").array()
        val types = task?.get("filament_type").array()
        val loaded = task?.get("filament_exist").array()

        val status = when (stats?.get("state").text()) {
            "printing" -> PrintStatus.PRINTING
            "paused" -> PrintStatus.PAUSED
            "complete" -> PrintStatus.COMPLETE
            "cancelled" -> PrintStatus.CANCELLED
            "error" -> PrintStatus.ERROR
            else -> PrintStatus.STANDBY
        }
        // The U1 resets the live map when a print ends and keeps the one it used in reprint_info.
        val busy = status == PrintStatus.PRINTING || status == PrintStatus.PAUSED
        val finishedMap = (task?.get("reprint_info") as? JsonObject)?.get("extruder_map_table").takeUnless { busy }

        return Printer(
            eventTime = eventTime,
            status = status,
            message = stats?.get("message").text(),
            fileName = stats?.get("filename").text(),
            filePosition = file?.get("file_position").primitive()?.longOrNull ?: 0,
            // Time-based, like the printer screen; Klipper falls back to the file position.
            progress = objects["display_status"]?.get("progress").float(),
            currentLayer = info?.get("current_layer").int(),
            totalLayers = info?.get("total_layer").int(),
            totalDuration = stats?.get("total_duration").float(),
            position = Vec3(axis(0), axis(1), axis(2)),
            velocity = objects["motion_report"]?.get("live_velocity").float(),
            speedFactor = move?.get("speed_factor").primitive()?.floatOrNull ?: 1f,
            heads = EXTRUDERS.mapIndexedNotNull { i, name ->
                val head = objects[name] ?: return@mapIndexedNotNull null
                Toolhead(
                    index = i,
                    heater = head.heater(),
                    docking = when (head["state"].text()) {
                        "PARKED" -> Docking.PARKED
                        "ACTIVATE" -> Docking.ACTIVE
                        else -> Docking.MOVING
                    },
                    switchCount = head["switch_count"].int(),
                    filamentType = types.getOrNull(i).text(),
                    filamentColor = parseRgba(colors.getOrNull(i).text()),
                    hasFilament = loaded.getOrNull(i).primitive()?.booleanOrNull ?: false,
                )
            },
            bed = objects["heater_bed"]?.heater() ?: Heater(),
            toolMap = (finishedMap ?: task?.get("extruder_map_table")).array().map { it.int() },
            fanSpeed = objects["fan"]?.get("speed").float(),
            objects = pieces,
            excludedObjects = objects["exclude_object"]?.get("excluded_objects").array().mapTo(mutableSetOf()) { it.text() },
            currentObject = objects["exclude_object"]?.get("current_object").text(),
            pauseAfterLayer = (objects[PAUSE]?.get("pause_at_layer") as? JsonObject)
                ?.takeIf { it["enable"].primitive()?.booleanOrNull == true }?.let { it["layer"].int() - 1 },
            light = objects[LIGHT]?.get("color_data")?.let { colors -> colors.array().any { led -> led.floats().any { it > 0 } } },
        )
    }

    private fun piece(json: JsonElement): PrintObject? {
        val fields = json as? JsonObject ?: return null
        val outline = fields["polygon"].array().flatMap { it.floats().take(2) }
        // Without an outline it can still be picked from the list.
        return fields["name"].text().ifEmpty { null }?.let { PrintObject(it, outline) }
    }

    private fun JsonObject.heater() = Heater(this["temperature"].float(), this["target"].float())
}

/** "RRGGBBAA" to opaque ARGB; grey if the printer reports something else. */
internal fun parseRgba(rgba: String): Int =
    rgba.take(6).takeIf { it.length == 6 }?.toIntOrNull(16)?.or(0xFF shl 24) ?: 0xFF9E9E9E.toInt()

internal fun JsonElement?.primitive(): JsonPrimitive? = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }
internal fun JsonElement?.text(): String = primitive()?.contentOrNull.orEmpty()
internal fun JsonElement?.float(): Float = primitive()?.floatOrNull ?: 0f
internal fun JsonElement?.int(): Int = primitive()?.intOrNull ?: 0
internal fun JsonElement?.double(): Double = primitive()?.doubleOrNull ?: 0.0
internal fun JsonElement?.array(): List<JsonElement> = (this as? JsonArray).orEmpty()
internal fun JsonElement?.floats(): List<Float> = array().map { it.float() }
