package com.gorebar.u1twin

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gorebar.u1twin.presentation.RootViewModel
import com.gorebar.u1twin.ui.ConnectScreen
import com.gorebar.u1twin.ui.TwinScreen
import com.gorebar.u1twin.ui.U1TwinTheme
import org.koin.androidx.compose.koinViewModel

class MainActivity : ComponentActivity() {
    /** Waits here until there is a printer to send it to. */
    private var shared by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) takeShared(intent)
        setContent {
            U1TwinTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    val root by koinViewModel<RootViewModel>().viewState.collectAsStateWithLifecycle()
                    Crossfade(root, label = "root") { state ->
                        when (state) {
                            RootViewModel.ViewState.LOADING -> Unit
                            RootViewModel.ViewState.CONNECT -> ConnectScreen()
                            RootViewModel.ViewState.TWIN -> TwinScreen(shared, onSharedTaken = { shared = null })
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        takeShared(intent)
    }

    private fun takeShared(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SEND -> shared = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            Intent.ACTION_VIEW -> shared = intent.data
        }
    }
}
