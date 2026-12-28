package com.gorebar.u1twin.monitor

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import android.widget.Toast
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import com.gorebar.u1twin.domain.model.CommandRejectedException
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.repository.PrinterRepository
import com.gorebar.u1twin.domain.repository.SettingsRepository
import com.gorebar.u1twin.domain.usecase.ObservePrintUseCase
import com.gorebar.u1twin.domain.watch.PrintSnapshot
import com.gorebar.u1twin.domain.watch.alertBetween
import com.gorebar.u1twin.ui.strings
import com.gorebar.u1twin.widget.PrintWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject
import java.io.IOException

/** Follows one print with the app closed and leaves when it ends. */
class PrintMonitorService : Service() {
    private val settings: SettingsRepository by inject()
    private val observePrint: ObservePrintUseCase by inject()
    private val notifications: PrintNotifications by inject()
    private val store: PrintStatusStore by inject()
    private val printers: PrinterRepository by inject()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var started = false
    private var sending: Job? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            // Also on stop: every startForegroundService() must be answered.
            ServiceCompat.startForeground(
                this,
                PrintNotifications.PROGRESS_ID,
                notifications.progress(store.snapshot.value),
                if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
            )
        } catch (e: IllegalStateException) {
            // The system restarted us at a moment when it does not allow foreground services.
            Log.w(TAG, "Not allowed to run", e)
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_STOP -> scope.launch { settings.setWatchPrints(false) }
            ACTION_PAUSE -> send(PrinterCommand.Pause)
            ACTION_RESUME -> send(PrinterCommand.Resume)
        }
        if (!started) {
            started = true
            scope.launch { watch() }
        }
        return START_STICKY
    }

    /** The notification changes by itself when the printer obeys. */
    private fun send(command: PrinterCommand) {
        if (sending?.isActive == true) return
        sending = scope.launch {
            try {
                settings.source.first()?.let { printers.send(it, command) }
            } catch (e: IOException) {
                Log.w(TAG, "Command", e)
                val strings = strings()
                val text = if (e is CommandRejectedException) "${strings.commandRefused}: ${e.message}" else strings.commandLost
                Toast.makeText(this@PrintMonitorService, text, Toast.LENGTH_LONG).show()
            }
        }
    }

    private suspend fun watch() {
        store.monitored = true
        combine(settings.source, settings.watchPrints) { source, watch -> source.takeIf { watch } }
            .distinctUntilChanged()
            .collectLatest { source ->
                if (source == null) return@collectLatest stopSelf()
                var previous = PrintSnapshot()
                observePrint(source)
                    .onEach { snapshot ->
                        alertBetween(previous, snapshot)?.let { notifications.alert(it, snapshot) }
                        // Resumed, or a new print: the old alert is no longer true.
                        if (snapshot.status == PrintStatus.PRINTING && previous.status != PrintStatus.PRINTING) {
                            notifications.clearAlert()
                        }
                        previous = snapshot
                        store.publish(snapshot)
                    }
                    .collectLatest { snapshot ->
                        if (snapshot.online && !snapshot.busy) {
                            PrintWidget().updateAll(this)
                            return@collectLatest stopSelf()
                        }
                        notifications.update(snapshot)
                        PrintWidget().updateAll(this)
                        if (!snapshot.online) {
                            delay(OFFLINE_LIMIT_MS)
                            stopSelf()
                        }
                    }
            }
    }

    override fun onDestroy() {
        store.monitored = false
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "U1Twin"
        private const val ACTION_STOP = "com.gorebar.u1twin.STOP_WATCHING"
        private const val ACTION_PAUSE = "com.gorebar.u1twin.PAUSE"
        private const val ACTION_RESUME = "com.gorebar.u1twin.RESUME"
        private const val OFFLINE_LIMIT_MS = 30 * 60_000L

        /** Only from the foreground. */
        fun start(context: Context) =
            ContextCompat.startForegroundService(context, Intent(context, PrintMonitorService::class.java))

        fun pauseIntent(context: Context, pause: Boolean): Intent =
            Intent(context, PrintMonitorService::class.java).setAction(if (pause) ACTION_PAUSE else ACTION_RESUME)

        fun stopIntent(context: Context): Intent =
            Intent(context, PrintMonitorService::class.java).setAction(ACTION_STOP)
    }
}
