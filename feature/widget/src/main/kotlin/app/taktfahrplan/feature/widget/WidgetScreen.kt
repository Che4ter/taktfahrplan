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
import app.taktfahrplan.core.ui.R as UiR

/** From these heights on there is room for the next three events, and for the rest of the day. */
private val MediumHeight = 180.dp
private val LargeHeight = 300.dp

/** Below this width nothing stands beside a title. In a larger font it takes more. */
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
            val isWide = size.width >= WideWidth * content.fontScale && content.fontScale <= MAX_FONT_SCALE_BESIDE_TITLE
            when {
                state is NextUpWidgetState.NothingNext ->
                    if (state.hasOnlyMaybes && size.height >= MediumHeight) OnlyMaybes(state, isWide) else Message(state)
                state is NextUpWidgetState.Next && size.height < MediumHeight ->
                    if (isWide && wideEventFits(state)) WideEvent(state) else NarrowEvent(state)
                state is NextUpWidgetState.Next ->
                    Events(state, if (size.height < LargeHeight) state.nextFew() else state.today, isWide)
            }
        }
    }
}

/** Today only events are left that are marked as Maybe. */
private val NextUpWidgetState.NothingNext.hasOnlyMaybes: Boolean
    get() = reason == Reason.NothingLeft && maybes.isNotEmpty()

/**
 * The next event first, also if another one at the same time begins earlier. What is marked as Maybe only gets the room
 * that is left.
 */
private fun NextUpWidgetState.Next.nextFew(): List<WidgetRow> {
    val (next, others) = today.filterIsInstance<WidgetRow.Event>().partition { it.isNext }
    val (maybes, planned) = others.filter { !it.isRunning }.partition { it.isMaybe }
    val shown = (next + planned + maybes).take(EVENTS_IN_MEDIUM).toSet()
    return next + others.filter { it in shown }
}

/** Only the next event, on the whole surface, if [wideEventFits]. */
@Composable
private fun WideEvent(state: NextUpWidgetState.Next) {
    val colors = LocalColors.current
    val height = HeightLeft(LocalContext.current, LocalSize.current.height - SinglePadding * 2)
    val lines = height.takeLines(typography.titleMedium.fontSize, titleLinesBesideBadge(state))
    height.takeLines(typography.bodySmall.fontSize, max = 1)
    val more = height.takeLines(typography.titleMedium.fontSize, max = 1)
    Row(GlanceModifier.singleSurface(state), verticalAlignment = Alignment.CenterVertically) {
        Badge(state.lead)
        Spacer(GlanceModifier.width(BadgeSpace))
        Column(GlanceModifier.defaultWeight()) {
            Text(state.event.title, style = typography.titleMedium.inWidget(colors.onPlan), maxLines = lines + more)
            TimeAndPlace(state.event)
        }
    }
}

/** Only the next event, with the title below the time to leave. In a very large font it can be scrolled. */
@Composable
private fun NarrowEvent(state: NextUpWidgetState.Next) {
    val context = LocalContext.current
    val size = LocalSize.current
    val width = size.width - CardPadding * 2
    val titleSize = typography.titleSmall.fontSize
    val height = HeightLeft(context, size.height - SinglePadding * 2)
    val hasLead = height.takeLines(titleSize, max = 1, padding = ChipPadding * 2) > 0
    val needed = context.linesOf(state.event.title, titleSize, width).coerceAtMost(TITLE_LINES)
    if (!hasLead || height.takeLines(titleSize, needed) < needed) {
        Events(state, state.today.filter { it is WidgetRow.Event && it.isNext }, isWide = false)
        return
    }
    // What is left is for the place first, and then for more of the title.
    val hasPlace = height.takeLines(typography.bodySmall.fontSize, max = 1) > 0
    val more = height.takeLines(titleSize, TITLE_LINES)
    Column(GlanceModifier.singleSurface(state), verticalAlignment = Alignment.CenterVertically) {
        Chip(state.lead, width)
        Text(state.event.title, style = typography.titleSmall.inWidget(LocalColors.current.onPlan), maxLines = needed + more)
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

/** Events below each other. */
@Composable
private fun Events(state: NextUpWidgetState.Next, rows: List<WidgetRow>, isWide: Boolean) = Rows(rows) { row ->
    when (row) {
        is WidgetRow.Free -> Free(row.time, isWide)
        is WidgetRow.Event -> if (row.isNext) NextCard(state, isWide) else EventRow(row.event, row.isMaybe, isWide)
    }
}

/** The events that could still be next, below the words that nothing is firmly planned. */
@Composable
private fun OnlyMaybes(state: NextUpWidgetState.NothingNext, isWide: Boolean) {
    // A list takes every touch, so its texts have to lead somewhere themselves.
    val text = GlanceModifier
        .fillMaxWidth()
        .clickable(actionStartActivity(LocalLinks.current.now()))
        .padding(horizontal = 10.dp, vertical = 6.dp)
    val rows = buildList<@Composable () -> Unit> {
        add { Text(messageText(state), text, typography.titleSmall.inWidget(LocalColors.current.text)) }
        state.maybes.forEach { add { EventRow(it, isMaybe = true, isWide) } }
        state.later?.let { add { Later(it, text, maxLines = 2) } }
    }
    Rows(rows) { it() }
}

/** What does not fit can be scrolled to. */
@Composable
private fun <T> Rows(rows: List<T>, content: @Composable (T) -> Unit) {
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
                        content(row)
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
            Spacer(GlanceModifier.width(BadgeSpace))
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

private val OutlineWidth = 2.dp

/** What [isMaybe] has only an outline, as in the app, and says it in words too. */
@Composable
private fun EventRow(event: WidgetEvent, isMaybe: Boolean, isWide: Boolean) {
    val colors = LocalColors.current
    Row(GlanceModifier.fillMaxWidth().opens(event), verticalAlignment = Alignment.CenterVertically) {
        if (isWide) {
            Column(GlanceModifier.width(TimeWidth), horizontalAlignment = Alignment.End) {
                Text(formatTime(event.start), style = typography.titleSmall.inWidget(colors.text))
                Text(formatTime(event.end), style = typography.bodySmall.inWidget(colors.textVariant))
            }
            Spacer(GlanceModifier.width(8.dp))
        }
        if (isMaybe) {
            // There are no borders here, so a smaller surface lies on a larger one.
            Box(
                GlanceModifier
                    .defaultWeight()
                    .background(colors.planOutline)
                    .cornerRadius(TaktfahrplanPalette.rowRadius)
                    .padding(OutlineWidth),
            ) {
                Column(
                    GlanceModifier
                        .fillMaxWidth()
                        .background(colors.background)
                        .cornerRadius(TaktfahrplanPalette.rowRadius - OutlineWidth)
                        .padding(horizontal = 10.dp - OutlineWidth, vertical = 7.dp - OutlineWidth),
                ) {
                    Text(event.title, style = typography.titleSmall.inWidget(colors.text), maxLines = TITLE_LINES)
                    val place = stringResource(R.string.widget_time_place, stringResource(UiR.string.pick_maybe), placeOf(event))
                    val detail = if (isWide) place else stringResource(R.string.widget_time_place, formatTime(event.start), place)
                    Detail(detail, colors.textVariant)
                }
            }
        } else {
            Column(
                GlanceModifier
                    .defaultWeight()
                    .background(colors.plan)
                    .cornerRadius(TaktfahrplanPalette.rowRadius)
                    .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
                Text(event.title, style = typography.titleSmall.inWidget(colors.onPlan), maxLines = TITLE_LINES)
                if (isWide) Detail(placeOf(event)) else TimeAndPlace(event)
            }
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

private val BadgePadding = 8.dp
private val BadgeSidePadding = 10.dp
private val BadgeSpace = 12.dp

/** Says when to leave beside the title, with the time large. */
@Composable
private fun Badge(lead: Lead) {
    val colors = LocalColors.current
    val spoken = leadText(lead)
    Column(
        modifier = GlanceModifier
            .background(colors.onPlan)
            .cornerRadius(TaktfahrplanPalette.cardRadius)
            .padding(horizontal = BadgeSidePadding, vertical = BadgePadding)
            .semantics { contentDescription = spoken },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(badgeLabel(lead), style = typography.labelSmall.inWidget(colors.plan, TextAlign.Center))
        Text(formatTime(lead.time), style = typography.headlineSmall.inWidget(colors.plan, TextAlign.Center))
    }
}

/** Whether there is room for the whole [Badge], and beside it for the title and the place. */
@Composable
private fun wideEventFits(state: NextUpWidgetState.Next): Boolean {
    val context = LocalContext.current
    val height = LocalSize.current.height - SinglePadding * 2
    val badge = HeightLeft(context, height - BadgePadding * 2)
    val texts = HeightLeft(context, height)
    val labelLines = badgeLabel(state.lead).lines().size
    val titleLines = titleLinesBesideBadge(state)
    return badge.takeLines(typography.headlineSmall.fontSize, max = 1) == 1 &&
        badge.takeLines(typography.labelSmall.fontSize, labelLines) == labelLines &&
        texts.takeLines(typography.titleMedium.fontSize, titleLines) == titleLines &&
        texts.takeLines(typography.bodySmall.fontSize, max = 1) == 1
}

/** How many lines the title takes in a widget that shows only this event. Two of them come before everything else. */
@Composable
private fun titleLinesBesideBadge(state: NextUpWidgetState.Next): Int {
    val context = LocalContext.current
    val badgeText = badgeLabel(state.lead).lines().maxOf { context.widthOf(it, typography.labelSmall.fontSize) }
        .coerceAtLeast(context.widthOf(formatTime(state.lead.time), typography.headlineSmall.fontSize))
    val width = LocalSize.current.width - CardPadding * 2 - badgeText - BadgeSidePadding * 2 - BadgeSpace
    return context.linesOf(state.event.title, typography.titleMedium.fontSize, width).coerceAtMost(TITLE_LINES)
}

@Composable
private fun badgeLabel(lead: Lead): String = stringResource(
    when (lead) {
        is Lead.LeaveAt -> if (lead.isEstimate) R.string.widget_badge_leave_about else R.string.widget_badge_leave
        is Lead.StartsAt -> R.string.widget_badge_starts
        is Lead.RunningSince -> R.string.widget_badge_running
    },
)

private val ChipPadding = 2.dp
private val ChipSidePadding = 8.dp
private val ChipIconSpace = 4.dp

/**
 * Says when to leave above the title, in one line of up to this [width]. A picture stands for words that do not fit, and
 * where there is no room for that either, only the time is left.
 */
@Composable
private fun Chip(lead: Lead, width: Dp) {
    val colors = LocalColors.current
    val context = LocalContext.current
    val style = typography.titleSmall
    val iconSize = context.inDp(style.fontSize)
    val spoken = leadText(lead)
    val time = formatTime(lead.time)
    val marked = if (lead.isEstimate) stringResource(R.string.widget_about, time) else time

    fun fits(text: String, hasIcon: Boolean): Boolean {
        val icon = if (hasIcon) iconSize + ChipIconSpace else 0.dp
        return context.widthOf(text, style.fontSize) + icon + ChipSidePadding * 2 <= width
    }

    val isShort = !fits(spoken, hasIcon = false)
    val hasIcon = isShort && fits(time, hasIcon = true)
    Row(
        modifier = GlanceModifier
            .background(colors.onPlan)
            .cornerRadius(TaktfahrplanPalette.rowRadius)
            .padding(horizontal = ChipSidePadding, vertical = ChipPadding)
            .semantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasIcon) {
            Image(
                provider = ImageProvider(if (lead is Lead.LeaveAt) TaktfahrplanIcons.Walk else TaktfahrplanIcons.Schedule),
                contentDescription = null,
                modifier = GlanceModifier.size(iconSize),
                colorFilter = ColorFilter.tint(colors.plan),
            )
            Spacer(GlanceModifier.width(ChipIconSpace))
        }
        val text = when {
            !isShort -> spoken
            fits(marked, hasIcon) -> marked
            else -> time
        }
        Text(text, style = style.inWidget(colors.plan), maxLines = 1)
    }
}

@Composable
private fun leadText(lead: Lead): String {
    val text = when (lead) {
        is Lead.LeaveAt -> R.string.widget_leave_at
        is Lead.StartsAt -> R.string.widget_starts_at
        is Lead.RunningSince -> R.string.widget_running_since
    }
    val time = formatTime(lead.time)
    return stringResource(text, if (lead.isEstimate) stringResource(UiR.string.about, time) else time)
}

@Composable
private fun TimeAndPlace(event: WidgetEvent) =
    Detail(stringResource(R.string.widget_time_place, formatTime(event.start), placeOf(event)))

@Composable
private fun Detail(text: String, color: ColorProvider = LocalColors.current.onPlanVariant) = Text(
    text = text,
    modifier = GlanceModifier.semantics { contentDescription = spokenPlace(text) },
    style = typography.bodySmall.inWidget(color),
    maxLines = 1,
)

@Composable
private fun placeOf(event: WidgetEvent): String =
    if (event.id == null && event.room == null) stringResource(UiR.string.own_entry) else placeText(event.room, event.locationText)

private val MessagePadding = 12.dp
private val MessageSidePadding = 16.dp
private val MessageSpace = 6.dp
private val ButtonPadding = 6.dp
private val ButtonSpace = 8.dp

/** Says why there is no next event, and what comes instead. A message that is too long for the widget can be scrolled. */
@Composable
private fun Message(state: NextUpWidgetState.NothingNext) {
    val context = LocalContext.current
    val size = LocalSize.current
    val offersSchedule = state.reason == Reason.EmptyPlan
    val text = messageText(state)
    val height = HeightLeft(context, size.height - MessagePadding * 2)
    val lines = context.linesOf(text, typography.titleSmall.fontSize, size.width - MessageSidePadding * 2)
    val hasButton = offersSchedule &&
        height.takeLines(typography.labelLarge.fontSize, max = 1, padding = ButtonPadding * 2 + ButtonSpace) > 0
    val fits = height.takeLines(typography.titleSmall.fontSize, lines) == lines && hasButton == offersSchedule

    val surface = GlanceModifier.widgetSurface(LocalColors.current.background)
    val links = LocalLinks.current
    val tap = GlanceModifier.clickable(actionStartActivity(if (offersSchedule) links.schedule() else links.now()))
    val padding = GlanceModifier.padding(horizontal = MessageSidePadding, vertical = MessagePadding)
    if (fits) {
        // What else there is to say only gets what is left.
        val hasMaybes = state.maybes.isNotEmpty() &&
            height.takeLines(typography.labelMedium.fontSize, max = 1, padding = MessageSpace) > 0
        val laterLines = height.takeLines(typography.bodySmall.fontSize, max = 2, padding = MessageSpace)
        Column(surface.then(tap).then(padding), verticalAlignment = Alignment.CenterVertically) {
            MessageParts(state, text, hasMaybes, laterLines)
        }
    } else {
        Box(surface.then(tap)) {
            LazyColumn(GlanceModifier.fillMaxWidth()) {
                item {
                    Column(GlanceModifier.fillMaxWidth().then(tap).then(padding)) {
                        MessageParts(state, text, hasMaybes = true, laterLines = 2)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageParts(state: NextUpWidgetState.NothingNext, text: String, hasMaybes: Boolean, laterLines: Int) {
    val colors = LocalColors.current
    Text(text, style = typography.titleSmall.inWidget(colors.text))
    if (hasMaybes && state.maybes.isNotEmpty()) {
        Text(
            text = stringResource(R.string.widget_maybe, state.maybes.size, stringResource(UiR.string.pick_maybe)),
            modifier = GlanceModifier.padding(top = MessageSpace),
            style = typography.labelMedium.inWidget(colors.text),
            maxLines = 1,
        )
    }
    if (state.later != null && laterLines > 0) {
        Later(state.later, GlanceModifier.padding(top = MessageSpace), laterLines)
    }
    if (state.reason == Reason.EmptyPlan) {
        Spacer(GlanceModifier.height(ButtonSpace))
        Text(
            text = stringResource(R.string.widget_to_schedule),
            modifier = GlanceModifier
                .background(colors.button)
                .cornerRadius(TaktfahrplanPalette.cardRadius)
                .padding(horizontal = 12.dp, vertical = ButtonPadding),
            style = typography.labelLarge.inWidget(colors.onButton),
            maxLines = 1,
        )
    }
}

/** What is planned next on another day. */
@Composable
private fun Later(event: WidgetEvent, modifier: GlanceModifier, maxLines: Int) = Text(
    text = stringResource(
        R.string.widget_later,
        weekdayText(event.start, LocalConfiguration.current.locales[0]),
        formatTime(event.start),
        event.title,
    ),
    modifier = modifier,
    style = typography.bodySmall.inWidget(LocalColors.current.textVariant),
    maxLines = maxLines,
)

@Composable
private fun messageText(state: NextUpWidgetState.NothingNext): String = when (state.reason) {
    Reason.NothingLeft ->
        stringResource(if (state.hasOnlyMaybes) R.string.widget_only_maybes else R.string.widget_nothing_left)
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
