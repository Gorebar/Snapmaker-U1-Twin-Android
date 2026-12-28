package com.gorebar.u1twin.twin3d

import android.opengl.GLSurfaceView
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.gorebar.u1twin.domain.model.Vec3
import com.gorebar.u1twin.domain.motion.MotionTimeline
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/**
 * One finger orbits, two pan and zoom, double tap reframes. [covered] is what is hidden on the right and at the bottom,
 * and [immersive] swings the camera as it changes. [onTap] gets the ray under the finger: origin and direction.
 */
@Composable
fun TwinView(
    scene: Scene,
    cameraMode: CameraMode,
    motion: MotionTimeline,
    description: String,
    covered: () -> IntOffset,
    immersive: Boolean,
    onTap: (Vec3, Vec3) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view = remember { TwinSurface(context, motion) }
    val currentOnTap by rememberUpdatedState(onTap)
    LifecycleResumeEffect(view) {
        view.onResume()
        onPauseOrDispose { view.onPause() }
    }
    LaunchedEffect(view) { snapshotFlow(covered).collect(view::cover) }
    LaunchedEffect(immersive) { view.swing(immersive) }
    AndroidView(
        factory = { view },
        modifier = modifier
            .semantics { contentDescription = description }
            .pointerInput(view) {
                detectTapGestures(
                    onDoubleTap = { view.moveCamera { reset() } },
                    onTap = {
                        val hidden = covered()
                        view.ray(it.x / (size.width - hidden.x) * 2 - 1, 1 - it.y / (size.height - hidden.y) * 2, currentOnTap)
                    },
                )
            }
            .pointerInput(view) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val fingers = event.changes.count { it.pressed && it.previousPressed }
                        val pan = event.calculatePan() / (size.height - covered().y).toFloat()
                        if (fingers == 1) {
                            view.moveCamera { orbit(pan.x, pan.y) }
                        } else if (fingers > 1) {
                            val zoom = if (event.calculateCentroidSize() > 0) event.calculateZoom() else 1f
                            view.moveCamera {
                                pan(pan.x, pan.y)
                                zoom(zoom)
                            }
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (event.changes.any { it.pressed })
                }
            },
        update = { it.show(scene, cameraMode) },
    )
}

private class TwinSurface(context: android.content.Context, motion: MotionTimeline) : GLSurfaceView(context) {
    private val renderer = TwinRenderer(motion, ::requestRender)

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(MultisampleConfig)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun show(scene: Scene, cameraMode: CameraMode) {
        renderer.scene = scene
        renderer.camera.setMode(cameraMode)
        requestRender()
    }

    fun cover(pixels: IntOffset) {
        renderer.covered = pixels
        requestRender()
    }

    private var immersive = false

    fun swing(immersive: Boolean) {
        if (immersive == this.immersive) return
        this.immersive = immersive
        moveCamera { swing(closer = immersive) }
    }

    fun ray(x: Float, y: Float, use: (Vec3, Vec3) -> Unit) {
        val eye = renderer.camera.eye
        use(Vec3(eye[0], eye[1], eye[2]), renderer.camera.ray(x, y))
    }

    fun moveCamera(action: OrbitCamera.() -> Unit) {
        renderer.camera.action()
        requestRender()
    }
}

/** 4x MSAA, or plain if the GPU has none. */
private object MultisampleConfig : GLSurfaceView.EGLConfigChooser {
    private const val EGL_OPENGL_ES3_BIT = 0x40

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig {
        for (samples in listOf(4, 0)) {
            val attributes = intArrayOf(
                EGL10.EGL_RED_SIZE, 8, EGL10.EGL_GREEN_SIZE, 8, EGL10.EGL_BLUE_SIZE, 8,
                EGL10.EGL_DEPTH_SIZE, 24,
                EGL10.EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
                EGL10.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0,
                EGL10.EGL_SAMPLES, samples,
                EGL10.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (egl.eglChooseConfig(display, attributes, configs, 1, count) && count[0] > 0) return configs[0]!!
        }
        error("OpenGL ES 3 is not available")
    }
}
