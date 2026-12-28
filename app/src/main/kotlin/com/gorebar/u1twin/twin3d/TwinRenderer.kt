package com.gorebar.u1twin.twin3d

import android.opengl.GLES30.*
import android.opengl.GLSurfaceView
import android.os.SystemClock
import androidx.compose.ui.unit.IntOffset
import com.gorebar.u1twin.domain.gcode.MoveInfo
import com.gorebar.u1twin.domain.gcode.Toolpath
import com.gorebar.u1twin.domain.model.Docking
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.motion.MotionTimeline
import com.gorebar.u1twin.domain.motion.NozzlePose
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.BitSet
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.cos
import kotlin.math.sin

enum class ColorMode { FILAMENT, FEATURE, SPEED, HEIGHT }

/** Everything the scene shows, replaced as a whole from the UI thread. */
data class Scene(
    val toolpath: Toolpath? = null,
    val printer: Printer? = null,
    /** Layer picked in the time machine; null means live. */
    val layer: Int? = null,
    val colorMode: ColorMode = ColorMode.FILAMENT,
    val hiddenFeatures: Int = 0,
    val ghost: Boolean = true,
    /** Name of the highlighted piece. */
    val selectedObject: String? = null,
)

internal fun nowSeconds(): Double = SystemClock.elapsedRealtimeNanos() / 1e9

internal class TwinRenderer(
    private val motion: MotionTimeline,
    private val requestFrame: () -> Unit,
    private val clock: () -> Double = ::nowSeconds,
) : GLSurfaceView.Renderer {
    @Volatile
    var scene = Scene()
    val camera = OrbitCamera()

    /** What the panel covers of the surface, in pixels. Resizing the surface instead would stutter. */
    @Volatile
    var covered = IntOffset.Zero

    private lateinit var beads: GlProgram
    private lateinit var solid: GlProgram
    private lateinit var bed: GlProgram
    private lateinit var background: GlProgram
    private lateinit var glow: GlProgram
    private var beadArray = 0
    private var beadBuffer = 0
    private var detailBuffer = 0

    /** Points in [detailBuffer]. */
    private var detail = IntRange.EMPTY
    private var emptyArray = 0
    private lateinit var box: Mesh
    private lateinit var cone: Mesh
    private lateinit var cylinder: Mesh
    private lateinit var plate: Mesh

    private var uploaded: Toolpath? = null

    /** Excluded pieces, and the moves that will never be printed because of it. */
    private val removed = mutableSetOf<String>()
    private val skipped = BitSet()
    private var column: Mesh? = null
    private var columnFor: Any? = null
    private var width = 1
    private var height = 1
    private var lastFrame = 0.0
    private val pose = NozzlePose()
    private val nozzle = FloatArray(3)
    private var heat = 0f
    private val toolColors = FloatArray(32 * 3)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        beads = GlProgram(Shaders.BEAD_VERTEX, Shaders.BEAD_FRAGMENT)
        solid = GlProgram(Shaders.SOLID_VERTEX, Shaders.SOLID_FRAGMENT)
        bed = GlProgram(Shaders.SOLID_VERTEX, Shaders.BED_FRAGMENT)
        background = GlProgram(Shaders.BACKGROUND_VERTEX, Shaders.BACKGROUND_FRAGMENT)
        glow = GlProgram(Shaders.GLOW_VERTEX, Shaders.GLOW_FRAGMENT)
        box = Mesh(boxVertices())
        cone = Mesh(roundVertices(topRadius = 1f, bottomRadius = .16f))
        cylinder = Mesh(roundVertices(topRadius = 1f, bottomRadius = 1f))
        plate = Mesh(floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 1f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 1f, 1f, 0f, 0f, 0f, 1f, 0f, 1f, 0f, 0f, 0f, 1f))

        val ids = IntArray(3)
        glGenVertexArrays(2, ids, 0)
        beadArray = ids[0]
        emptyArray = ids[1]
        glGenBuffers(3, ids, 0)
        beadBuffer = ids[0]
        detailBuffer = ids[2]
        glBindVertexArray(beadArray)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ids[1])
        val indices = beadIndices()
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices.size, ByteBuffer.allocateDirect(indices.size).put(indices).flip(), GL_STATIC_DRAW)
        glBindVertexArray(0)
        // A new context has lost every buffer.
        uploaded = null
        column = null
        columnFor = null
        glEnable(GL_DEPTH_TEST)
        glEnable(GL_CULL_FACE)
        // Bottom of the background: it shows for a frame between the view and the sliding panel.
        glClearColor(.030f, .028f, .045f, 1f)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
    }

    override fun onDrawFrame(gl: GL10?) {
        val scene = scene
        val path = scene.toolpath
        val now = clock()
        val elapsed = (now - lastFrame).coerceIn(0.0, .05).toFloat()
        lastFrame = now
        if (path !== uploaded) upload(path)

        motion.read(now, path, pose)
        val live = scene.layer == null
        var move = 0
        var fraction = 1f
        var head = pose.head
        if (live || path == null) {
            move = pose.point
            fraction = pose.fraction
            nozzle[0] = pose.x
            nozzle[1] = pose.y
            nozzle[2] = pose.z
            // Finished: the whole piece is there, whatever the last sample said.
            if (path != null && scene.printer?.status == PrintStatus.COMPLETE) {
                move = path.size - 1
                fraction = 1f
            }
        } else {
            move = path.layerEnd(scene.layer)
            nozzle[0] = path.x(move)
            nozzle[1] = path.y(move)
            nozzle[2] = path.z(move)
            head = scene.printer?.headFor(MoveInfo.tool(path.info[move])) ?: -1
        }
        if (path != null) removeExcluded(path, scene.printer?.excludedObjects.orEmpty(), pose.point)
        val temperature = scene.printer?.heads?.getOrNull(head)?.heater?.temperature ?: 0f
        heat = if (live) ((temperature - 60) / 170).coerceIn(0f, 1.2f) else 0f

        val covered = covered
        val visibleWidth = (width - covered.x).coerceAtLeast(1)
        val visibleHeight = (height - covered.y).coerceAtLeast(1)
        glViewport(0, height - visibleHeight, visibleWidth, visibleHeight)
        val cameraMoving = camera.update(elapsed, visibleWidth.toFloat() / visibleHeight, nozzle, scene.printer != null)

        glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        drawBackground()
        drawBed()
        if (path != null && move > 0) drawBeads(scene, path, move, fraction, live)
        drawDock(scene, head, live)
        // See-through and leaving no depth: whatever is solid goes before, or it would cover them from behind.
        if (path != null && move > 0 && scene.ghost) drawGhost(path, move)
        drawSelected(scene)
        drawCarried(scene, head)
        if (heat > 0 && head >= 0) drawGlow()

        val printing = live && scene.printer?.status == PrintStatus.PRINTING
        if (printing || cameraMoving) requestFrame()
    }

    private fun upload(path: Toolpath?) {
        uploaded = path
        detail = IntRange.EMPTY
        removed.clear()
        skipped.clear()
        if (path == null) return
        uploadKeys(path)
        camera.frame(path.bounds)
    }

    private fun uploadKeys(path: Toolpath) {
        val data = moves(path.keyPoints.size)
        for (point in path.keyPoints) data.putMove(path, point, MoveInfo.seen(path.info[point]))
        fill(beadBuffer, data)
    }

    private fun fill(buffer: Int, data: ByteBuffer) {
        data.flip()
        glBindBuffer(GL_ARRAY_BUFFER, buffer)
        glBufferData(GL_ARRAY_BUFFER, data.limit(), data, GL_STATIC_DRAW)
    }

    private fun moves(count: Int): ByteBuffer = ByteBuffer.allocateDirect(count * STRIDE).order(ByteOrder.nativeOrder())

    private fun ByteBuffer.putMove(path: Toolpath, point: Int, seen: Boolean = true) {
        val info = path.info[point]
        putFloat(path.x(point)).putFloat(path.y(point)).putFloat(path.z(point))
        putInt(if (!seen || skipped[point]) MoveInfo.asTravel(info) else info)
    }

    /**
     * The printer skips what is left of an excluded piece, so it must not show up as pending nor get printed.
     * shortcut: the printer does not say when it was excluded; opening the app later draws its past layers whole.
     */
    private fun removeExcluded(path: Toolpath, excluded: Set<String>, printed: Int) {
        if (excluded == removed) return
        if (!excluded.containsAll(removed)) {
            // A new print of the same file brings them back.
            removed.clear()
            skipped.clear()
        }
        val names = excluded - removed
        removed += names
        for (span in path.objectSpans) {
            if (span.name in names && span.last > printed) skipped.set(maxOf(span.first, printed + 1), span.last + 1)
        }
        uploadKeys(path)
        detail = IntRange.EMPTY
    }

    /** A column of light around the picked piece. */
    private fun drawSelected(scene: Scene) {
        val piece = scene.printer?.objects?.firstOrNull { it.name == scene.selectedObject && it.outline.size >= 6 } ?: return
        if (piece != columnFor) {
            column?.release()
            column = Mesh(wallVertices(piece.outline))
            columnFor = piece
        }
        light(solid)
        glDisable(GL_CULL_FACE)
        glDepthMask(false)
        glEnable(GL_BLEND)
        glBlendFunc(GL_SRC_ALPHA, GL_ONE)
        glUniform3f(solid["uEmission"], .05f, .12f, .5f)
        drawSolid(column!!, 0f, 0f, 0f, 1f, 1f, (scene.toolpath?.bounds?.maxZ ?: 10f) + 2, SELECTION, .16f)
        glUniform3f(solid["uEmission"], 0f, 0f, 0f)
        glDisable(GL_BLEND)
        glDepthMask(true)
        glEnable(GL_CULL_FACE)
    }

    private fun drawBackground() {
        glDisable(GL_DEPTH_TEST)
        background.use()
        glBindVertexArray(emptyArray)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        glEnable(GL_DEPTH_TEST)
    }

    private fun drawBed() {
        light(solid)
        drawSolid(box, 0.5f, 1f, -4f, 270f, 270f, 3.9f, GRAPHITE)
        light(bed)
        glUniform3f(bed["uOffset"], .5f, 1f, 0f)
        glUniform3f(bed["uScale"], 270f, 270f, 1f)
        // Visible from below too, as a floor to look through would confuse.
        glDisable(GL_CULL_FACE)
        plate.draw()
        glEnable(GL_CULL_FACE)
    }

    private fun drawBeads(scene: Scene, path: Toolpath, move: Int, fraction: Float, live: Boolean) {
        light(beads)
        fillToolColors(scene.printer)
        glUniform3fv(beads["uToolColors"], 32, toolColors, 0)
        glUniform3fv(beads["uFeatureColors"], 16, FEATURE_COLORS, 0)
        glUniform1i(beads["uColorMode"], scene.colorMode.ordinal)
        glUniform1ui(beads["uHidden"], scene.hiddenFeatures)
        glUniform1f(beads["uMaxZ"], path.bounds.maxZ.coerceAtLeast(1f))
        glUniform1i(beads["uGhost"], 0)
        glUniform1f(beads["uFraction"], 1f)
        glUniform1f(beads["uHeadMove"], -1f)
        val layer = path.layerAt(move)
        // With something hidden, any move can be in sight.
        val key = if (scene.hiddenFeatures != 0) 0 else path.keyAt(path.layerEnd((layer - OPEN_LAYERS).coerceAtLeast(0)))
        drawMoves(beadBuffer, 1, key)

        // The last layers are open to view, glow as they cool down and the nozzle can be halfway through a move.
        val start = path.keyPoints[key]
        val points = start..if (key == 0) path.size - 1 else path.layerEnd(layer)
        if (points != detail) {
            detail = points
            fill(detailBuffer, moves(points.last - start + 1).apply { for (point in points) putMove(path, point) })
        }
        glUniform1f(beads["uHeadMove"], if (live) (move - start).toFloat() else -1f)
        drawMoves(detailBuffer, 1, move - start - 1)
        glUniform1f(beads["uFraction"], fraction)
        drawMoves(detailBuffer, move - start, 1)
    }

    /** What is left to print. Takes the uniforms [drawBeads] has just set. */
    private fun drawGhost(path: Toolpath, move: Int) {
        if (move >= path.size - 1) return
        beads.use()
        glUniform1f(beads["uFraction"], 1f)
        glUniform1i(beads["uGhost"], 1)
        glDepthMask(false)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE)
        // The joined move being printed is left out: it is a few millimetres at most.
        val next = path.keyAt(move) + 2
        drawMoves(beadBuffer, next, path.keyPoints.size - next)
        glDisable(GL_BLEND)
        glDepthMask(true)
    }

    /** Move `i` joins points `i - 1` and `i`, so the same buffer is read twice, one point apart. */
    private fun drawMoves(buffer: Int, first: Int, count: Int) {
        if (count <= 0) return
        glBindVertexArray(beadArray)
        glBindBuffer(GL_ARRAY_BUFFER, buffer)
        val offset = (first - 1) * STRIDE
        glVertexAttribPointer(0, 3, GL_FLOAT, false, STRIDE, offset)
        glVertexAttribPointer(1, 3, GL_FLOAT, false, STRIDE, offset + STRIDE)
        glVertexAttribIPointer(2, 1, GL_UNSIGNED_INT, STRIDE, offset + STRIDE + 12)
        for (attribute in 0..2) {
            glEnableVertexAttribArray(attribute)
            glVertexAttribDivisor(attribute, 1)
        }
        glUniform1i(beads["uFirst"], first)
        glDrawElementsInstanced(GL_TRIANGLES, BEAD_INDEX_COUNT, GL_UNSIGNED_BYTE, 0, count)
    }

    private fun drawDock(scene: Scene, carried: Int, live: Boolean) {
        val printer = scene.printer ?: return
        light(solid)
        val z = nozzle[2]
        // Rear dock rail. The bed of the U1 goes down; here the machine goes up instead.
        drawSolid(box, 0f, DOCK_Y + 22, z + 18, 271f, 8f, 34f, GRAPHITE)
        for (head in printer.heads) {
            val onCarriage = head.index == carried
            if (!onCarriage) {
                val away = live && head.docking != Docking.PARKED && carried == -1
                drawHead(DOCK_X + head.index * DOCK_PITCH, DOCK_Y, z, head.filamentColor, head.heater.temperature, if (away) .6f else 1f)
            }
        }
    }

    /** The one in use is see-through so it never hides the work. */
    private fun drawCarried(scene: Scene, carried: Int) {
        val printer = scene.printer ?: return
        light(solid)
        printer.heads.firstOrNull { it.index == carried }?.let {
            drawHead(nozzle[0], nozzle[1], nozzle[2], it.filamentColor, it.heater.temperature, .32f)
        }
    }

    private fun drawHead(x: Float, y: Float, z: Float, color: Int, temperature: Float, alpha: Float) {
        val hot = ((temperature - 60) / 170).coerceIn(0f, 1.2f)
        glUniform3f(solid["uEmission"], hot * .85f, hot * .26f, hot * .04f)
        drawSolid(cone, x, y, z, 2.6f, 2.6f, 5f, BRASS)
        glUniform3f(solid["uEmission"], 0f, 0f, 0f)
        if (alpha < 1f) {
            glEnable(GL_BLEND)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        }
        drawSolid(box, x - 7, y - 6, z + 5, 14f, 12f, 7f, STEEL, alpha)
        drawSolid(box, x - 15, y - 13, z + 12, 30f, 32f, 42f, GRAPHITE, alpha)
        rgb(color)
        drawSolid(box, x - 12, y - 14.5f, z + 16, 24f, 1.5f, 34f, scratch, alpha)
        drawSolid(cylinder, x, y, z + 54, 4f, 4f, 16f, scratch, alpha)
        glDisable(GL_BLEND)
    }

    private fun drawGlow() {
        glow.use()
        glUniformMatrix4fv(glow["uViewProjection"], 1, false, camera.viewProjection, 0)
        glUniform3fv(glow["uNozzle"], 1, nozzle, 0)
        glUniform1f(glow["uHeat"], heat)
        glUniform2f(glow["uSize"], GLOW_MM * camera.scaleX, GLOW_MM * camera.scaleY)
        glBindVertexArray(emptyArray)
        glDisable(GL_CULL_FACE)
        glDepthMask(false)
        glEnable(GL_BLEND)
        glBlendFunc(GL_ONE, GL_ONE)
        glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
        glDisable(GL_BLEND)
        glDepthMask(true)
        glEnable(GL_CULL_FACE)
    }

    private fun light(program: GlProgram) {
        program.use()
        glUniformMatrix4fv(program["uViewProjection"], 1, false, camera.viewProjection, 0)
        glUniform3fv(program["uEye"], 1, camera.eye, 0)
        glUniform3fv(program["uNozzle"], 1, nozzle, 0)
        glUniform1f(program["uHeat"], heat)
    }

    private fun drawSolid(
        mesh: Mesh,
        x: Float, y: Float, z: Float,
        sx: Float, sy: Float, sz: Float,
        color: FloatArray,
        alpha: Float = 1f,
    ) {
        glUniform3f(solid["uOffset"], x, y, z)
        glUniform3f(solid["uScale"], sx, sy, sz)
        glUniform4f(solid["uColor"], color[0], color[1], color[2], alpha)
        mesh.draw()
    }

    private val scratch = FloatArray(3)

    private fun rgb(color: Int, out: FloatArray = scratch, offset: Int = 0) {
        out[offset] = (color shr 16 and 255) / 255f
        out[offset + 1] = (color shr 8 and 255) / 255f
        out[offset + 2] = (color and 255) / 255f
    }

    private fun fillToolColors(printer: Printer?) {
        for (tool in 0 until 32) {
            val head = printer?.heads?.getOrNull(printer.headFor(tool))
            rgb(head?.filamentColor ?: 0xFF9E9E9E.toInt(), toolColors, tool * 3)
        }
    }

    private companion object {
        const val STRIDE = 16
        const val BEAD_INDEX_COUNT = 24

        /** Layers up to the current one drawn move by move. */
        const val OPEN_LAYERS = 3
        const val GLOW_MM = 14f

        // xy_park_position in the U1 printer.cfg.
        const val DOCK_X = 35f
        const val DOCK_Y = 332.2f
        const val DOCK_PITCH = 67.6f

        val GRAPHITE = floatArrayOf(.13f, .13f, .16f)
        val STEEL = floatArrayOf(.55f, .56f, .60f)
        val BRASS = floatArrayOf(.80f, .58f, .25f)
        val SELECTION = floatArrayOf(.55f, .65f, 1f)

        val FEATURE_COLORS = FEATURE_ARGB.flatMap { color ->
            listOf(color shr 16 and 255, color shr 8 and 255, color and 255).map { it / 255f }
        }.toFloatArray().copyOf(16 * 3)

        /** Left eave, ridge and right eave at each end (0-2, 3-5) and a pointed tip beyond (6, 7). */
        fun beadIndices(): ByteArray = byteArrayOf(
            0, 1, 3, 1, 4, 3, 1, 2, 4, 2, 5, 4,
            6, 1, 0, 6, 2, 1, 7, 3, 4, 7, 4, 5,
        )

        fun boxVertices(): FloatArray {
            val out = ArrayList<Float>()
            for (axis in 0..2) for (side in 0..1) {
                val u = (axis + 1) % 3
                val v = (axis + 2) % 3
                val corners = listOf(0 to 0, 1 to 0, 1 to 1, 0 to 0, 1 to 1, 0 to 1).let { if (side == 1) it else it.reversed() }
                for ((a, b) in corners) {
                    val p = FloatArray(3)
                    p[axis] = side.toFloat()
                    p[u] = a.toFloat()
                    p[v] = b.toFloat()
                    val n = FloatArray(3)
                    n[axis] = side * 2f - 1
                    out += p.toList() + n.toList()
                }
            }
            return out.toFloatArray()
        }

        /** Vertical sides of an outline, from z = 0 to 1. */
        fun wallVertices(outline: List<Float>): FloatArray {
            val sides = outline.size / 2
            return (0 until sides).flatMap { i ->
                val j = (i + 1) % sides
                val (ax, ay) = outline[i * 2] to outline[i * 2 + 1]
                val (bx, by) = outline[j * 2] to outline[j * 2 + 1]
                fun corner(x: Float, y: Float, z: Float) = listOf(x, y, z, by - ay, ax - bx, .001f)
                corner(ax, ay, 0f) + corner(bx, by, 0f) + corner(bx, by, 1f) + corner(ax, ay, 0f) + corner(bx, by, 1f) + corner(ax, ay, 1f)
            }.toFloatArray()
        }

        /** Capped cylinder or cone from z = 0 to 1. */
        fun roundVertices(topRadius: Float, bottomRadius: Float, sides: Int = 24): FloatArray {
            val out = ArrayList<Float>()
            fun ring(i: Int): Pair<Float, Float> {
                val angle = 2 * Math.PI * i / sides
                return cos(angle).toFloat() to sin(angle).toFloat()
            }
            for (i in 0 until sides) {
                val (ax, ay) = ring(i)
                val (bx, by) = ring(i + 1)
                val slope = bottomRadius - topRadius
                fun wall(x: Float, y: Float, top: Boolean) {
                    val r = if (top) topRadius else bottomRadius
                    out += listOf(x * r, y * r, if (top) 1f else 0f, x, y, slope)
                }
                wall(ax, ay, false); wall(bx, by, false); wall(bx, by, true)
                wall(ax, ay, false); wall(bx, by, true); wall(ax, ay, true)
                out += listOf(0f, 0f, 1f, 0f, 0f, 1f, ax * topRadius, ay * topRadius, 1f, 0f, 0f, 1f, bx * topRadius, by * topRadius, 1f, 0f, 0f, 1f)
                out += listOf(0f, 0f, 0f, 0f, 0f, -1f, bx * bottomRadius, by * bottomRadius, 0f, 0f, 0f, -1f, ax * bottomRadius, ay * bottomRadius, 0f, 0f, 0f, -1f)
            }
            return out.toFloatArray()
        }
    }
}

/** One colour per Feature ordinal, shared by the shader and the filter chips. */
internal val FEATURE_ARGB = intArrayOf(
    0xFF9E9E9E.toInt(), // OTHER
    0xFFFF7A45.toInt(), // OUTER_WALL
    0xFFFFC53D.toInt(), // INNER_WALL
    0xFF4169E1.toInt(), // OVERHANG
    0xFFE5484D.toInt(), // SPARSE_INFILL
    0xFFA06CD5.toInt(), // SOLID_INFILL
    0xFFFF5C8A.toInt(), // TOP
    0xFF6C7BFF.toInt(), // BOTTOM
    0xFF38BDF8.toInt(), // BRIDGE
    0xFFF5F5F5.toInt(), // GAP_INFILL
    0xFF3DD68C.toInt(), // SUPPORT
    0xFF12A594.toInt(), // SUPPORT_INTERFACE
    0xFF8D9DB6.toInt(), // PRIME_TOWER
    0xFF56C7B5.toInt(), // SKIRT
    0xFF000000.toInt(), // TRAVEL, never drawn
)

/** Interleaved position and normal, plain triangles. */
private class Mesh(vertices: FloatArray) {
    private val count = vertices.size / 6
    private val array: Int
    private val buffer: Int

    init {
        val ids = IntArray(1)
        glGenVertexArrays(1, ids, 0)
        array = ids[0]
        glBindVertexArray(array)
        glGenBuffers(1, ids, 0)
        buffer = ids[0]
        glBindBuffer(GL_ARRAY_BUFFER, buffer)
        val data = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(vertices).flip()
        glBufferData(GL_ARRAY_BUFFER, vertices.size * 4, data, GL_STATIC_DRAW)
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0)
        glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12)
        glEnableVertexAttribArray(0)
        glEnableVertexAttribArray(1)
        glBindVertexArray(0)
    }

    fun draw() {
        glBindVertexArray(array)
        glDrawArrays(GL_TRIANGLES, 0, count)
    }

    fun release() {
        glDeleteVertexArrays(1, intArrayOf(array), 0)
        glDeleteBuffers(1, intArrayOf(buffer), 0)
    }
}
