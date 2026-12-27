package app.taktfahrplan.feature.widget

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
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
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.unit.ColorProvider
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanPalette
import app.taktfahrplan.core.model.CongressDay
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.spokenPlace
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.feature.widget.NextUpWidgetState.Reason
import kotlin.time.Duration
import androidx.compose.ui.platform.LocalContext as LocalUiContext

/** From these heights on there is room for the next three events, and for the rest of the day. */
private val MediumHeight = 180.dp
private val LargeHeight = 300.dp

/** Below this width nothing stands beside a title. */
private val WideWidth = 200.dp
private const val MAX_FONT_SCALE_BESIDE_TITLE = 1.3f

private const val EVENTS_IN_MEDIUM = 3
private const val TITLE_LINES = 2

private val typography = TaktfahrplanPalette.typography

private val LocalColors = staticCompositionLocalOf<WidgetColors> { error("No colours") }
private val LocalLinks = staticCompositionLocalOf<WidgetLinks> { error("No links") }

/** The whole widget in the size that the launcher asks for. */
@Composable
internal fun WidgetScreen(content: WidgetContent, links: WidgetLinks) {
    val context = LocalContext.current
    // All texts are read anew in another language.
    key(content.locales, content.fontScale) {
        CompositionLocalProvider(
            // Functions of the app that resolve texts look for them here.
            LocalUiContext provides context,
            LocalConfiguration provides remember { Configuration(context.resources.configuration) },
            LocalColors provides remember(content.appearance) { WidgetColors(content.appearance) },
            LocalLinks provides links,
        ) {
            val state = content.state
            val size = LocalSize.current
            val isWide = size.width >= WideWidth && content.fontScale <= MAX_FONT_SCALE_BESIDE_TITLE
            when {
                state is NextUpWidgetState.NothingNext -> Message(state)
                state is NextUpWidgetState.Next && size.height < MediumHeight ->
                    if (isWide) WideEvent(state) else NarrowEvent(state)
                state is NextUpWidgetState.Next ->
                    Events(state, if (size.height < LargeHeight) state.nextFew() else state.today, isWide)
            }
        }
    }
}

/** The next event first, also if another one at the same time begins earlier. */
private fun NextUpWidgetState.Next.nextFew(): List<WidgetRow> {
    val (next, others) = today.filterIsInstance<WidgetRow.Event>().partition { it.isNext }
    return (next + others.filter { !it.isRunning }).take(EVENTS_IN_MEDIUM)
}

/** Only the next event, on the whole surface. */
@Composable
private fun WideEvent(state: NextUpWidgetState.Next) {
    val colors = LocalColors.current
    val height = HeightLeft(LocalContext.current, LocalSize.current.height - SinglePadding * 2)
    val lines = height.takeLines(typography.titleMedium.fontSize, max = 3)
    val hasPlace = height.takeLines(typography.bodySmall.fontSize, max = 1) > 0
    Row(GlanceModifier.singleSurface(state), verticalAlignment = Alignment.CenterVertically) {
        Badge(state.lead)
        Spacer(GlanceModifier.width(12.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(state.event.title, style = typography.titleMedium.inWidget(colors.onPlan), maxLines = lines.coerceAtLeast(1))
            if (hasPlace) TimeAndPlace(state.event)
        }
    }
}

/** Only the next event, with the title below the time to leave. In a very large font it can be scrolled. */
@Composable
private fun NarrowEvent(state: NextUpWidgetState.Next) {
    val height = HeightLeft(LocalContext.current, LocalSize.current.height - SinglePadding * 2)
    val hasLead = height.takeLines(typography.titleSmall.fontSize, max = 1, padding = ChipPadding * 2) > 0
    val lines = height.takeLines(typography.titleSmall.fontSize, TITLE_LINES)
    if (!hasLead || lines < TITLE_LINES) {
        Events(state, state.today.filter { it is WidgetRow.Event && it.isNext }, isWide = false)
        return
    }
    // What is left is for the place first, and then for more of the title.
    val hasPlace = height.takeLines(typography.bodySmall.fontSize, max = 1) > 0
    val more = height.takeLines(typography.titleSmall.fontSize, TITLE_LINES)
    Column(GlanceModifier.singleSurface(state), verticalAlignment = Alignment.CenterVertically) {
        Chip(state.lead, LocalSize.current.width - CardPadding * 2)
        Text(state.event.title, style = typography.titleSmall.inWidget(LocalColors.current.onPlan), maxLines = lines + more)
        if (hasPlace) TimeAndPlace(state.event)
    }
}

private val SinglePadding = 8.dp
private val CardPadding = 12.dp

@Composable
private fun GlanceModifier.singleSurface(state: NextUpWidgetState.Next): GlanceModifier = this
    .widgetSurface(LocalColors.current.plan)
    .opens(state.event)
    .padding(horizontal = CardPadding, vertical = SinglePadding)

private val EventsPadding = 8.dp

/** Events below each other. What does not fit can be scrolled to. */
@Composable
private fun Events(state: NextUpWidgetState.Next, rows: List<WidgetRow>, isWide: Boolean) {
    val colors = LocalColors.current
    val links = LocalLinks.current
    Box(GlanceModifier.widgetSurface(colors.background).clickable(actionStartActivity(links.now())).padding(horizontal = EventsPadding)) {
        // Only as high as its rows, because a list takes every touch, also where it has none.
        LazyColumn(GlanceModifier.fillMaxWidth()) {
            item { Spacer(GlanceModifier.height(8.dp)) }
            rows.forEach { row ->
                item {
                    // An item has no space around it, so this belongs to its inside.
                    Box(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        when (row) {
                            is WidgetRow.Free -> Free(row.time, isWide)
                            is WidgetRow.Event -> if (row.isNext) NextCard(state, isWide) else EventRow(row.event, isWide)
                        }
                    }
                }
            }
            item { Spacer(GlanceModifier.height(4.dp)) }
        }
    }
}

@Composable
private fun NextCard(state: NextUpWidgetState.Next, isWide: Boolean) {
    val colors = LocalColors.current
    val modifier = GlanceModifier
        .fillMaxWidth()
        .background(colors.plan)
        .cornerRadius(TaktfahrplanPalette.cardRadius)
        .opens(state.event)
        .padding(horizontal = CardPadding, vertical = 10.dp)
    if (isWide) {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            Badge(state.lead)
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text(state.event.title, style = typography.titleMedium.inWidget(colors.onPlan), maxLines = TITLE_LINES)
                TimeAndPlace(state.event)
            }
        }
    } else {
        Column(modifier) {
            Chip(state.lead, LocalSize.current.width - (EventsPadding + CardPadding) * 2)
            Text(state.event.title, style = typography.titleMedium.inWidget(colors.onPlan), maxLines = TITLE_LINES)
            TimeAndPlace(state.event)
        }
    }
}

@Composable
private fun EventRow(event: WidgetEvent, isWide: Boolean) {
    val colors = LocalColors.current
    Row(GlanceModifier.fillMaxWidth().opens(event), verticalAlignment = Alignment.CenterVertically) {
        if (isWide) {
            Column(GlanceModifier.width(TimeWidth), horizontalAlignment = Alignment.End) {
                Text(formatTime(event.start), style = typography.titleSmall.inWidget(colors.text))
                Text(formatTime(event.end), style = typography.bodySmall.inWidget(colors.textVariant))
            }
            Spacer(GlanceModifier.width(8.dp))
        }
        Column(
            GlanceModifier
                .defaultWeight()
                .background(colors.plan)
                .cornerRadius(TaktfahrplanPalette.rowRadius)
                .padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Text(event.title, style = typography.titleSmall.inWidget(colors.onPlan), maxLines = TITLE_LINES)
            if (isWide) Place(event) else TimeAndPlace(event)
        }
    }
}

private val TimeWidth = 44.dp

@Composable
private fun Free(time: Duration, isWide: Boolean) {
    Text(
        text = stringResource(R.string.widget_free, durationText(time)),
        modifier = GlanceModifier
            .fillMaxWidth()
            .clickable(actionStartActivity(LocalLinks.current.now()))
            .padding(start = if (isWide) TimeWidth + 18.dp else 10.dp, top = 8.dp, bottom = 8.dp),
        style = typography.titleSmall.inWidget(LocalColors.current.textVariant),
    )
}

/** Says when to leave beside the title, with the time large. */
@Composable
private fun Badge(lead: Lead) {
    val colors = LocalColors.current
    val spoken = leadText(lead)
    Column(
        modifier = GlanceModifier
            .background(colors.onPlan)
            .cornerRadius(TaktfahrplanPalette.cardRadius)
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .semantics { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val label = when (lead) {
            is Lead.LeaveAt -> if (lead.isEstimate) R.string.widget_badge_leave_about else R.string.widget_badge_leave
            is Lead.StartsAt -> R.string.widget_badge_starts
            is Lead.RunningSince -> R.string.widget_badge_running
        }
        Text(stringResource(label), style = typography.labelSmall.inWidget(colors.plan, TextAlign.Center))
        Text(formatTime(lead.time), style = typography.headlineSmall.inWidget(colors.plan, TextAlign.Center))
    }
}

private val ChipPadding = 2.dp
private val ChipSidePadding = 8.dp

/** Says when to leave above the title, in one line of up to this [width]. A picture stands for words that do not fit. */
@Composable
private fun Chip(lead: Lead, width: Dp) {
    val colors = LocalColors.current
    val context = LocalContext.current
    val style = typography.titleSmall
    val text = leadText(lead)
    val isShort = context.widthOf(text, style.fontSize) + ChipSidePadding * 2 > width
    Row(
        modifier = GlanceModifier
            .background(colors.onPlan)
            .cornerRadius(TaktfahrplanPalette.rowRadius)
            .padding(horizontal = ChipSidePadding, vertical = ChipPadding)
            .semantics { contentDescription = text },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isShort) {
            Image(
                provider = ImageProvider(if (lead is Lead.LeaveAt) TaktfahrplanIcons.Walk else TaktfahrplanIcons.Schedule),
                contentDescription = null,
                modifier = GlanceModifier.size(context.inDp(style.fontSize)),
                colorFilter = ColorFilter.tint(colors.plan),
            )
            Spacer(GlanceModifier.width(4.dp))
        }
        Text(if (isShort) formatTime(lead.time) else text, style = style.inWidget(colors.plan), maxLines = 1)
    }
}

@Composable
private fun leadText(lead: Lead): String {
    val text = when (lead) {
        is Lead.LeaveAt -> if (lead.isEstimate) R.string.widget_leave_at_about else R.string.widget_leave_at
        is Lead.StartsAt -> R.string.widget_starts_at
        is Lead.RunningSince -> R.string.widget_running_since
    }
    return stringResource(text, formatTime(lead.time))
}

@Composable
private fun TimeAndPlace(event: WidgetEvent) =
    Detail(stringResource(R.string.widget_time_place, formatTime(event.start), placeOf(event)))

@Composable
private fun Place(event: WidgetEvent) = Detail(placeOf(event))

@Composable
private fun Detail(text: String) = Text(
    text = text,
    modifier = GlanceModifier.semantics { contentDescription = spokenPlace(text) },
    style = typography.bodySmall.inWidget(LocalColors.current.onPlanVariant),
    maxLines = 1,
)

@Composable
private fun placeOf(event: WidgetEvent): String =
    if (event.id == null && event.room == null) stringResource(R.string.widget_own_entry) else placeText(event.room, event.locationText)

/** Says why there is no next event, and what comes instead. */
@Composable
private fun Message(state: NextUpWidgetState.NothingNext) {
    val colors = LocalColors.current
    val links = LocalLinks.current
    val padding = 12.dp
    val height = HeightLeft(LocalContext.current, LocalSize.current.height - padding * 2)
    val offersSchedule = state.reason == Reason.EmptyPlan
    val lines = height.takeLines(typography.titleSmall.fontSize, max = 3)
    val hasMaybes = state.maybes > 0 && height.takeLines(typography.labelMedium.fontSize, max = 1, padding = 6.dp) > 0
    val laterLines = if (state.later == null) 0 else height.takeLines(typography.bodySmall.fontSize, max = 2, padding = 6.dp)
    Column(
        modifier = GlanceModifier
            .widgetSurface(colors.background)
            .clickable(actionStartActivity(if (offersSchedule) links.schedule() else links.now()))
            .padding(horizontal = 16.dp, vertical = padding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(messageText(state.reason), style = typography.titleSmall.inWidget(colors.text), maxLines = lines.coerceAtLeast(1))
        if (hasMaybes) {
            Text(
                text = stringResource(R.string.widget_maybe, state.maybes),
                modifier = GlanceModifier.padding(top = 6.dp),
                style = typography.labelMedium.inWidget(colors.text),
                maxLines = 1,
            )
        }
        if (state.later != null && laterLines > 0) {
            val event = state.later
            val locale = LocalConfiguration.current.locales[0]
            Text(
                text = stringResource(R.string.widget_later, weekdayText(event.start, locale), formatTime(event.start), event.title),
                modifier = GlanceModifier.padding(top = 6.dp),
                style = typography.bodySmall.inWidget(colors.textVariant),
                maxLines = laterLines,
            )
        }
        if (offersSchedule) {
            Spacer(GlanceModifier.height(8.dp))
            Text(
                text = stringResource(R.string.widget_to_schedule),
                modifier = GlanceModifier
                    .background(colors.button)
                    .cornerRadius(TaktfahrplanPalette.cardRadius)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                style = typography.labelLarge.inWidget(colors.onButton),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun messageText(reason: Reason): String = when (reason) {
    Reason.NothingLeft -> stringResource(R.string.widget_nothing_left)
    Reason.EmptyPlan -> stringResource(R.string.widget_plan_empty)
    Reason.BeforeCongress -> stringResource(
        R.string.widget_congress_before,
        dayText(CongressDay.Day1.start, LocalConfiguration.current.locales[0]),
    )
    Reason.AfterCongress -> stringResource(R.string.widget_congress_after)
    Reason.NoSchedule -> stringResource(R.string.widget_no_schedule)
    Reason.Unreadable -> stringResource(R.string.widget_plan_unreadable)
}

@Composable
private fun durationText(duration: Duration): String = duration.toComponents { hours, minutes, _, _ ->
    when {
        hours == 0L -> stringResource(R.string.widget_minutes, minutes)
        minutes == 0 -> stringResource(R.string.widget_hours, hours)
        else -> stringResource(R.string.widget_hours_minutes, hours, minutes)
    }
}

/** The surface of the whole widget. With its own corners the launcher does not cut larger ones. */
private fun GlanceModifier.widgetSurface(color: ColorProvider): GlanceModifier =
    fillMaxSize().appWidgetBackground().background(color).cornerRadius(TaktfahrplanPalette.sheetRadius)

/** An own entry has no screen, so it leads to the plan. */
@Composable
private fun GlanceModifier.opens(event: WidgetEvent): GlanceModifier {
    val links = LocalLinks.current
    return clickable(actionStartActivity(event.id?.let(links.event) ?: links.plan()))
}
