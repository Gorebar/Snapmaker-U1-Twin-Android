package com.gorebar.u1twin.widget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.gorebar.u1twin.MainActivity
import com.gorebar.u1twin.R
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.watch.PrintSnapshot
import com.gorebar.u1twin.monitor.PrintStatusStore
import com.gorebar.u1twin.ui.printName
import com.gorebar.u1twin.ui.strings
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.Date

class PrintWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = PrintWidget()
}

class PrintWidget : GlanceAppWidget(), KoinComponent {
    private val store: PrintStatusStore by inject()

    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        store.refresh()
        provideContent {
            val snapshot by store.snapshot.collectAsState()
            GlanceTheme { Content(snapshot) }
        }
    }
}

class RefreshAction : ActionCallback, KoinComponent {
    private val store: PrintStatusStore by inject()

    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        store.refresh()
        PrintWidget().update(context, glanceId)
    }
}

@Composable
private fun Content(snapshot: PrintSnapshot) {
    val context = LocalContext.current
    val strings = context.strings()
    val size = LocalSize.current
    val primary = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium)
    val secondary = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp)
    Column(
        GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(24.dp)
            .clickable(actionStartActivity<MainActivity>())
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (snapshot.busy) "${snapshot.percent} %" else strings.status(snapshot.status),
                style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 28.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Image(
                ImageProvider(R.drawable.ic_refresh),
                contentDescription = strings.refresh,
                colorFilter = androidx.glance.ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                modifier = GlanceModifier.size(40.dp).padding(8.dp).cornerRadius(20.dp)
                    .clickable(actionRunCallback<RefreshAction>()),
            )
        }
        Text(printName(snapshot.fileName) ?: strings.noPrint, style = primary, maxLines = 1)
        if (snapshot.busy) {
            Spacer(GlanceModifier.height(8.dp))
            LinearProgressIndicator(
                progress = snapshot.percent / 100f,
                modifier = GlanceModifier.fillMaxWidth().height(8.dp),
                color = GlanceTheme.colors.primary,
                backgroundColor = GlanceTheme.colors.secondaryContainer,
            )
        }
        val details = listOfNotNull(
            strings.offline.takeIf { !snapshot.online },
            strings.status(snapshot.status).takeIf { snapshot.status == PrintStatus.PAUSED },
            strings.layer(snapshot.layer, snapshot.totalLayers).takeIf { snapshot.busy && snapshot.totalLayers > 0 },
            snapshot.finishAt?.let { strings.finishesAt(DateFormat.getTimeFormat(context).format(Date(it))) },
        ).joinToString(" · ")
        if (details.isNotEmpty()) {
            Spacer(GlanceModifier.height(6.dp))
            Text(details, style = secondary, maxLines = 1)
        }
        if (size.height >= 150.dp && snapshot.heads.isNotEmpty()) {
            Spacer(GlanceModifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                snapshot.heads.forEachIndexed { i, head -> HeadDot(i + 1, head, strings.head(i + 1)) }
            }
        }
    }
}

/** The one in use is wide. */
@Composable
private fun HeadDot(number: Int, head: PrintSnapshot.Head, description: String) {
    val color = Color(head.color)
    val dark = color.red * .299f + color.green * .587f + color.blue * .114f < .55f
    Box(
        GlanceModifier
            .size(if (head.active) 44.dp else 28.dp, 28.dp)
            .background(ColorProvider(color))
            .cornerRadius(14.dp)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "$number",
            style = TextStyle(
                color = ColorProvider(if (dark) Color.White else Color.Black),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            ),
        )
    }
    Spacer(GlanceModifier.width(8.dp))
}
