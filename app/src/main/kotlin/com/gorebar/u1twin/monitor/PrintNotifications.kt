package com.gorebar.u1twin.monitor

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.text.format.DateUtils
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.gorebar.u1twin.MainActivity
import com.gorebar.u1twin.R
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.watch.PrintAlert
import com.gorebar.u1twin.domain.watch.PrintSnapshot
import com.gorebar.u1twin.ui.printName
import com.gorebar.u1twin.ui.strings

class PrintNotifications(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val strings = context.strings()
        manager.createNotificationChannelsCompat(
            listOf(
                NotificationChannelCompat.Builder(PROGRESS, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                    .setName(strings.progressChannel)
                    // Live Updates need default importance; the sound is what must go.
                    .setSound(null, null)
                    .setVibrationEnabled(false)
                    .setShowBadge(false)
                    .build(),
                NotificationChannelCompat.Builder(ALERTS, NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setName(strings.alertsChannel)
                    .build(),
            ),
        )
    }

    fun progress(snapshot: PrintSnapshot): Notification {
        val strings = context.strings()
        val state = when {
            !snapshot.online -> strings.offline
            snapshot.status == PrintStatus.PRINTING -> null
            else -> strings.status(snapshot.status)
        }
        val details = listOfNotNull(
            state,
            strings.layer(snapshot.layer, snapshot.totalLayers).takeIf { snapshot.totalLayers > 0 },
            snapshot.finishAt?.let { strings.finishesAt(clock(it)) },
        ).joinToString(" · ")
        val builder = NotificationCompat.Builder(context, PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${snapshot.percent} % · ${printName(snapshot.fileName) ?: strings.noPrint}")
            .setContentText(details)
            .setContentIntent(openApp())
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setRequestPromotedOngoing(true)
            .setShortCriticalText("${snapshot.percent} %")
        if (snapshot.online && snapshot.busy) {
            val paused = snapshot.status == PrintStatus.PAUSED
            builder.addAction(
                NotificationCompat.Action.Builder(
                    0, if (paused) strings.resume else strings.pause, service(PrintMonitorService.pauseIntent(context, !paused)),
                ).setAuthenticationRequired(true).build(),
            )
        }
        builder.addAction(0, strings.stopWatching, service(PrintMonitorService.stopIntent(context)))
        snapshot.heads.firstOrNull { it.active }?.let { builder.setColor(visible(it.color)) }
        if (Build.VERSION.SDK_INT >= 36) {
            val style = NotificationCompat.ProgressStyle().setProgress(snapshot.percent)
            for (segment in snapshot.segments) {
                style.addProgressSegment(
                    NotificationCompat.ProgressStyle.Segment(segment.length).setColor(visible(segment.color)),
                )
            }
            builder.setStyle(style)
        } else {
            builder.setProgress(100, snapshot.percent, false)
        }
        return builder.build()
    }

    fun update(snapshot: PrintSnapshot) = post(PROGRESS_ID, progress(snapshot))

    fun clearAlert() = manager.cancel(ALERT_ID)

    fun alert(alert: PrintAlert, snapshot: PrintSnapshot) {
        val strings = context.strings()
        val name = printName(snapshot.fileName).orEmpty()
        val text = when (alert) {
            PrintAlert.FINISHED -> name
            PrintAlert.OUT_OF_FILAMENT -> "$name · ${strings.head(snapshot.emptyHead + 1)}"
            PrintAlert.PAUSED, PrintAlert.ERROR ->
                listOf(name, snapshot.message).filter(String::isNotEmpty).joinToString(" · ")
        }
        post(
            ALERT_ID,
            NotificationCompat.Builder(context, ALERTS)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(strings.alert(alert))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(openApp())
                .setCategory(if (alert == PrintAlert.FINISHED) NotificationCompat.CATEGORY_STATUS else NotificationCompat.CATEGORY_ERROR)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .build(),
        )
    }

    private fun post(id: Int, notification: Notification) {
        val allowed = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(
            context, Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (allowed) manager.notify(id, notification)
    }

    private fun clock(millis: Long): String {
        val today = DateUtils.isToday(millis)
        val day = if (today) 0 else DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
        return DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_TIME or day)
    }

    /** Black filament would vanish on a dark notification. */
    private fun visible(color: Int): Int =
        if (ColorUtils.calculateLuminance(color) < .05) ColorUtils.blendARGB(color, Color.GRAY, .6f) else color

    private fun openApp() = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun service(intent: Intent) = PendingIntent.getService(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)

    companion object {
        const val PROGRESS_ID = 1
        private const val ALERT_ID = 2
        private const val PROGRESS = "progress"
        private const val ALERTS = "alerts"
    }
}
