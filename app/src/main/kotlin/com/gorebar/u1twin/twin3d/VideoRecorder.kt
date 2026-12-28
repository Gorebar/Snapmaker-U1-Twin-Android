package com.gorebar.u1twin.twin3d

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.view.Surface
import com.gorebar.u1twin.domain.motion.MotionTimeline
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileDescriptor
import java.util.concurrent.Executors

private const val WIDTH = 1080

/** 4:5, as nearly every bed is wider than its prints are tall; encoders like multiples of 16. */
private const val HEIGHT = 1344
private const val FPS = 30
private const val GROW_FRAMES = 8 * FPS
private const val HOLD_FRAMES = 2 * FPS

/** Records [scene] from the first layer to the last while the camera goes round it, as an MP4 in [file]. */
internal suspend fun recordGrowth(scene: Scene, file: FileDescriptor, onProgress: (Float) -> Unit) {
    val layers = requireNotNull(scene.toolpath).layerCount
    // OpenGL belongs to a thread.
    Executors.newSingleThreadExecutor().asCoroutineDispatcher().use { thread ->
        withContext(thread) {
            val context = currentCoroutineContext()
            var frame = 0
            VideoSink(file).use { sink ->
                val renderer = TwinRenderer(MotionTimeline(), {}, clock = { frame / FPS.toDouble() })
                renderer.camera.setMode(CameraMode.CINEMA)
                fun draw(layer: Int) {
                    renderer.scene = scene.copy(layer = layer, selectedObject = null)
                    renderer.onDrawFrame(null)
                }
                renderer.onSurfaceCreated(null, null)
                renderer.onSurfaceChanged(null, WIDTH, HEIGHT)
                // The first one, not recorded, finds out where the camera must be.
                draw(1)
                renderer.camera.settle()
                val total = GROW_FRAMES + HOLD_FRAMES
                while (frame < total) {
                    context.ensureActive()
                    val grown = (frame + 1f) / GROW_FRAMES
                    draw((layers * grown).toInt().coerceIn(1, layers))
                    sink.put(frame * 1_000_000_000L / FPS)
                    frame++
                    onProgress(frame / total.toFloat())
                }
                sink.finish()
            }
        }
    }
}

/** An OpenGL surface whose frames end up in an MP4. */
private class VideoSink(file: FileDescriptor) : AutoCloseable {
    private val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
    private val muxer = MediaMuxer(file, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
    private val info = MediaCodec.BufferInfo()
    private var track = -1
    private var input: Surface? = null
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context = EGL14.EGL_NO_CONTEXT
    private var surface = EGL14.EGL_NO_SURFACE

    init {
        try {
            open()
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    private fun open() {
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 12_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        input = codec.createInputSurface()
        codec.start()

        check(EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)) { "No EGL" }
        val config = config(samples = 4) ?: config(samples = 0) ?: error("No EGL config to record")
        val version = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, version, 0)
        surface = EGL14.eglCreateWindowSurface(display, config, input, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, surface, surface, context)) { "EGL error ${EGL14.eglGetError()}" }
    }

    private fun config(samples: Int): EGLConfig? {
        val attributes = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 24,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGLExt.EGL_RECORDABLE_ANDROID, 1,
            EGL14.EGL_SAMPLE_BUFFERS, if (samples > 0) 1 else 0,
            EGL14.EGL_SAMPLES, samples,
            EGL14.EGL_NONE,
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val found = EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0
        return if (found) configs[0] else null
    }

    /** Adds what has been drawn. */
    fun put(nanoseconds: Long) {
        EGLExt.eglPresentationTimeANDROID(display, surface, nanoseconds)
        check(EGL14.eglSwapBuffers(display, surface)) { "EGL error ${EGL14.eglGetError()}" }
        drain(untilEnd = false)
    }

    fun finish() {
        codec.signalEndOfInputStream()
        drain(untilEnd = true)
        muxer.stop()
    }

    private fun drain(untilEnd: Boolean) {
        while (true) {
            val index = codec.dequeueOutputBuffer(info, if (untilEnd) 10_000 else 0)
            when {
                index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEnd) return
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    track = muxer.addTrack(codec.outputFormat)
                    muxer.start()
                }
                index >= 0 -> {
                    // The header already travels in the format.
                    val header = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
                    if (!header && info.size > 0) muxer.writeSampleData(track, codec.getOutputBuffer(index)!!, info)
                    codec.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
            }
        }
    }

    override fun close() {
        // The display is shared with the screen: only what is ours goes away.
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
        if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        codec.release()
        input?.release()
        muxer.release()
    }
}
