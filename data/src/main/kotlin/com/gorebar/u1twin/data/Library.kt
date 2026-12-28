package com.gorebar.u1twin.data

import com.gorebar.u1twin.domain.model.FileFilament
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrintResult
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlin.math.roundToInt

/** [folder] is empty or ends in a slash. */
internal fun parseFile(json: JsonObject, folder: String): PrintFile {
    val path = folder + json["filename"].text()
    val colors = json["filament_colour"].text().split(';')
    val types = json["filament_type"].text().split(';')
    return PrintFile(
        path = path,
        modified = json["modified"].millis(),
        minutes = (json["estimated_time"].float() / 60).roundToInt(),
        layers = json["layer_count"].int(),
        thumbnail = thumbnail(json, path),
        filaments = json["filament_weight"].floats().withIndex().filter { it.value > 0 }.map { (tool, grams) ->
            FileFilament(tool, parseRgba(colors.getOrNull(tool).orEmpty().removePrefix("#")), types.getOrNull(tool).orEmpty(), grams)
        },
    )
}

internal fun parsePastPrint(json: JsonObject): PastPrint {
    val metadata = json["metadata"] as? JsonObject ?: JsonObject(emptyMap())
    val file = json["filename"].text()
    val sliced = metadata["filament_total"].float()
    val result = when (json["status"].text()) {
        "completed" -> PrintResult.COMPLETED
        "cancelled" -> PrintResult.CANCELLED
        "in_progress" -> PrintResult.RUNNING
        else -> PrintResult.FAILED
    }
    val used = json["filament_used"].float()
    return PastPrint(
        id = json["job_id"].text(),
        fileName = file,
        result = result,
        startedAt = json["start_time"].millis(),
        minutes = (json["total_duration"].float() / 60).roundToInt(),
        // The history counts millimetres; the slicer knows what they weigh.
        grams = if (sliced > 0) metadata["filament_weight_total"].float() * used / sliced else 0f,
        thumbnail = thumbnail(metadata, file),
        available = json["exists"].primitive()?.booleanOrNull ?: false,
        stoppedAt = used.takeIf { it > 0 && (result == PrintResult.CANCELLED || result == PrintResult.FAILED) },
        fileModified = metadata["modified"].millis(),
    )
}

/** The biggest one, relative to the gcodes folder. */
private fun thumbnail(metadata: JsonObject, file: String): String? =
    metadata["thumbnails"].array().mapNotNull { it as? JsonObject }.maxByOrNull { it["width"].int() }
        ?.get("relative_path").text().ifEmpty { null }
        ?.let { file.substringBeforeLast('/', "").let { folder -> if (folder.isEmpty()) "" else "$folder/" } + it }

/** [name] without what Klipper cannot take, and with a number if it is already [taken]. */
internal fun freeName(name: String, taken: Collection<String>): String {
    val base = name.map { if (it in "/\"\\#;*" || it.isISOControl()) '_' else it }.joinToString("").substringBeforeLast('.').trimStart('.')
        .ifBlank { "print" }
    return generateSequence(1) { it + 1 }.map { if (it == 1) "$base.gcode" else "$base ($it).gcode" }
        .first { candidate -> taken.none { it.equals(candidate, ignoreCase = true) } }
}

private fun JsonElement?.millis() = (double() * 1000).toLong()
