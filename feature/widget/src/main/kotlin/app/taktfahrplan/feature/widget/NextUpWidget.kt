package app.taktfahrplan.feature.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.PreviewSizeMode
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.state.GlanceStateDefinition

/** Shows where the visitor goes next. What it shows comes from [NextUpWidgets]. */
internal class NextUpWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override val previewSizeMode: PreviewSizeMode = SizeMode.Responsive(setOf(SmallPreview, MediumPreview))

    /** Nothing belongs to a single widget. */
    override val stateDefinition: GlanceStateDefinition<*>? = null

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val widgets = context.widgets
        widgets.load()
        provideContent {
            // Goes on for a while after it was drawn, and updates in that time only reach what is observed here.
            val content by widgets.content.collectAsState()
            content?.let { WidgetScreen(it, widgets.links) }
        }
    }

    override suspend fun providePreview(context: Context, widgetCategory: Int) {
        val content = sampleContent(context)
        val links = context.widgets.links
        provideContent { WidgetScreen(content, links) }
    }

    internal companion object {
        val SmallPreview = DpSize(203.dp, 102.dp)
        val MediumPreview = DpSize(276.dp, 220.dp)
    }
}

/** Hears from the system about widgets that come and go. It also asks here to draw all of them after a restart. */
class NextUpWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NextUpWidget()

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        context.widgets.follow()
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        context.widgets.stop()
    }
}
