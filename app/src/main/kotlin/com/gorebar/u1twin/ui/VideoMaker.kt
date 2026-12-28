package com.gorebar.u1twin.ui

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.gorebar.u1twin.twin3d.Scene
import com.gorebar.u1twin.twin3d.recordGrowth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.IOException

/** Saves a video of the print growing in the gallery and offers to share it. */
internal class VideoMaker(private val context: Context, private val scope: CoroutineScope) {
    /** 0..1 while working. */
    var progress by mutableStateOf<Float?>(null)
        private set

    @RequiresApi(29)
    fun make(scene: Scene, name: String) {
        if (progress != null) return
        progress = 0f
        scope.launch {
            try {
                share(save(scene, name))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Encoders fail in as many ways as there are phones.
                Log.w("U1Twin", "Video", e)
                Toast.makeText(context, context.strings().videoFailed, Toast.LENGTH_LONG).show()
            } finally {
                progress = null
            }
        }
    }

    @RequiresApi(29)
    private suspend fun save(scene: Scene, name: String): Uri {
        val gallery = context.contentResolver
        val details = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/U1 Twin")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = gallery.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, details) ?: throw IOException("No gallery")
        try {
            val file = gallery.openFileDescriptor(uri, "rw") ?: throw IOException("No file")
            file.use { recordGrowth(scene, it.fileDescriptor) { done -> progress = done } }
            gallery.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            return uri
        } catch (e: Throwable) {
            gallery.delete(uri, null, null)
            throw e
        }
    }

    private fun share(video: Uri) {
        val send = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, video)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(Intent.createChooser(send, null))
        } catch (e: ActivityNotFoundException) {
            Log.w("U1Twin", "Share", e)
        }
    }
}

@Composable
internal fun rememberVideoMaker(): VideoMaker {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context) { VideoMaker(context, scope) }
}
