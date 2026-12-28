package com.gorebar.u1twin.twin3d

import android.opengl.Matrix
import com.gorebar.u1twin.domain.gcode.Bounds
import com.gorebar.u1twin.domain.model.Vec3
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

enum class CameraMode { FREE, FOLLOW, TOP, CINEMA }

/** Orbit camera, Z up, millimetres. Every change eases towards its goal. */
internal class OrbitCamera {
    private class Eased(var value: Float) {
        var goal = value

        /** True while still moving. */
        fun step(k: Float, epsilon: Float): Boolean {
            value += (goal - value) * k
            if (kotlin.math.abs(goal - value) > epsilon) return true
            value = goal
            return false
        }
    }

    private val yaw = Eased(-1.15f)
    private val pitch = Eased(.55f)
    private val distance = Eased(420f)
    private val targetX = Eased(135f)
    private val targetY = Eased(135f)
    private val targetZ = Eased(20f)
    private val eased = listOf(yaw, pitch, distance, targetX, targetY, targetZ)
    private var home = Bounds(85f, 85f, 185f, 185f, 50f)

    var mode = CameraMode.FREE
        private set
    val eye = FloatArray(3)
    val viewProjection = FloatArray(16)
    private val view = FloatArray(16)
    private val projection = FloatArray(16)

    /** Clip-space units per millimetre facing the camera. */
    val scaleX: Float get() = projection[0]
    val scaleY: Float get() = projection[5]

    @Synchronized
    fun frame(bounds: Bounds) {
        home = bounds
        reset()
    }

    @Synchronized
    fun reset() {
        targetX.goal = (home.minX + home.maxX) / 2
        targetY.goal = (home.minY + home.maxY) / 2
        targetZ.goal = home.maxZ * .42f
        distance.goal = (max(max(home.maxX - home.minX, home.maxY - home.minY), home.maxZ) * 2.7f).coerceIn(90f, 900f)
        pitch.goal = .55f
    }

    /** Goes straight to where it was heading. */
    @Synchronized
    fun settle() = eased.forEach { it.value = it.goal }

    /** A swing closer when the view takes the whole screen, undone when it gives it back. */
    @Synchronized
    fun swing(closer: Boolean) {
        if (mode != CameraMode.FREE) return
        yaw.goal += if (closer) .7f else -.7f
        zoom(if (closer) 1.2f else 1 / 1.2f)
    }

    @Synchronized
    fun setMode(value: CameraMode) {
        if (mode == value) return
        mode = value
        when (value) {
            CameraMode.FREE -> Unit
            CameraMode.FOLLOW -> distance.goal = 95f
            CameraMode.TOP -> {
                reset()
                pitch.goal = MAX_PITCH
                yaw.goal = nearestTurn(yaw.value, HALF_PI * -1)
            }
            CameraMode.CINEMA -> reset()
        }
    }

    /** Drag in fractions of the viewport height. */
    @Synchronized
    fun orbit(dx: Float, dy: Float) {
        yaw.goal -= dx * 3.6f
        pitch.goal = (pitch.goal + dy * 3f).coerceIn(-.15f, MAX_PITCH)
    }

    @Synchronized
    fun pan(dx: Float, dy: Float) {
        val scale = distance.value * 2 / scaleY
        val right = -dx * scale
        val up = dy * scale
        targetX.goal += -sin(yaw.value) * right - cos(yaw.value) * sin(pitch.value) * up
        targetY.goal += cos(yaw.value) * right - sin(yaw.value) * sin(pitch.value) * up
        targetZ.goal = (targetZ.goal + cos(pitch.value) * up).coerceIn(-20f, 300f)
        targetX.goal = targetX.goal.coerceIn(-50f, 320f)
        targetY.goal = targetY.goal.coerceIn(-50f, 380f)
    }

    @Synchronized
    fun zoom(factor: Float) {
        distance.goal = (distance.goal / factor).coerceIn(12f, 1200f)
    }

    /** Advances the easing; returns true if another frame is needed. */
    @Synchronized
    fun update(seconds: Float, aspect: Float, nozzle: FloatArray, followable: Boolean): Boolean {
        if (mode == CameraMode.CINEMA) yaw.goal += seconds * .16f
        if (mode == CameraMode.FOLLOW && followable) {
            targetX.goal = nozzle[0]
            targetY.goal = nozzle[1]
            targetZ.goal = nozzle[2]
        }
        val k = 1 - exp(-seconds * 9f)
        var moving = mode == CameraMode.CINEMA
        for (value in eased) moving = value.step(k, .0005f) or moving

        val flat = cos(pitch.value) * distance.value
        eye[0] = targetX.value + cos(yaw.value) * flat
        eye[1] = targetY.value + sin(yaw.value) * flat
        eye[2] = targetZ.value + sin(pitch.value) * distance.value
        Matrix.setLookAtM(view, 0, eye[0], eye[1], eye[2], targetX.value, targetY.value, targetZ.value, 0f, 0f, 1f)
        // Portrait: keep the horizontal field instead of the vertical one, or the model would be cropped.
        val near = (distance.value * .05f).coerceIn(1f, 20f)
        val halfHeight = near * VIEW_HEIGHT / 2 / aspect.coerceAtMost(1f)
        Matrix.frustumM(projection, 0, -halfHeight * aspect, halfHeight * aspect, -halfHeight, halfHeight, near, 2500f)
        Matrix.multiplyMM(viewProjection, 0, projection, 0, view, 0)
        return moving
    }

    /** Direction from [eye] through a point of the screen, in clip coordinates (-1..1, Y up). */
    @Synchronized
    fun ray(x: Float, y: Float): Vec3 {
        val inverse = FloatArray(16)
        Matrix.invertM(inverse, 0, viewProjection, 0)
        val far = FloatArray(4)
        Matrix.multiplyMV(far, 0, inverse, 0, floatArrayOf(x, y, 1f, 1f), 0)
        return Vec3(far[0] / far[3] - eye[0], far[1] / far[3] - eye[1], far[2] / far[3] - eye[2])
    }

    private fun nearestTurn(from: Float, angle: Float): Float {
        val turn = (2 * Math.PI).toFloat()
        return angle + Math.round((from - angle) / turn) * turn
    }

    private companion object {
        const val HALF_PI = 1.5707964f

        /** Just short of vertical, where the up vector degenerates. */
        const val MAX_PITCH = 1.565f

        /** Visible height at distance 1: a 38 degree lens. */
        const val VIEW_HEIGHT = .69f
    }
}
