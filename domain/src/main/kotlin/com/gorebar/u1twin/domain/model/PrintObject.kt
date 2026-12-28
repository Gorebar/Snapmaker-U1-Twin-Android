package com.gorebar.u1twin.domain.model

/** One of the pieces on the bed. The outline is convex, in bed millimetres: x0, y0, x1, y1... */
data class PrintObject(val name: String, val outline: List<Float>)

/** The first piece a ray goes through, taking each one as a column [height] mm tall. */
fun pickObject(objects: List<PrintObject>, origin: Vec3, direction: Vec3, height: Float): PrintObject? =
    objects.mapNotNull { piece -> piece.entry(origin, direction, height)?.let { piece to it } }.minByOrNull { it.second }?.first

/** How far along the ray the column starts, or null if it misses. Clips the ray against every side. */
private fun PrintObject.entry(origin: Vec3, direction: Vec3, height: Float): Float? {
    val sides = outline.size / 2
    if (sides < 3) return null
    var enter = 0f
    var exit = Float.MAX_VALUE

    /** Keeps the part of the ray where distance + t * slope >= 0. */
    fun clip(distance: Float, slope: Float): Boolean {
        if (slope == 0f) return distance >= 0
        val t = -distance / slope
        if (slope > 0) enter = maxOf(enter, t) else exit = minOf(exit, t)
        return enter <= exit
    }

    if (!clip(origin.z, direction.z) || !clip(height - origin.z, -direction.z)) return null
    val area = (0 until sides).sumOf { i ->
        val j = (i + 1) % sides
        (outline[i * 2] * outline[j * 2 + 1] - outline[j * 2] * outline[i * 2 + 1]).toDouble()
    }
    val turn = if (area >= 0) 1f else -1f
    for (i in 0 until sides) {
        val j = (i + 1) % sides
        val dx = (outline[j * 2] - outline[i * 2]) * turn
        val dy = (outline[j * 2 + 1] - outline[i * 2 + 1]) * turn
        val distance = dx * (origin.y - outline[i * 2 + 1]) - dy * (origin.x - outline[i * 2])
        if (!clip(distance, dx * direction.y - dy * direction.x)) return null
    }
    return enter
}
