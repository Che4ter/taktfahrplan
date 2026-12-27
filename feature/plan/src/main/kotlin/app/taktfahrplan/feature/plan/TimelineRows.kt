package app.taktfahrplan.feature.plan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.CategoryColors
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.PlanSuggestion
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.canOnlyBeSeenLive
import app.taktfahrplan.core.model.end
import app.taktfahrplan.core.model.isMainStage
import app.taktfahrplan.core.model.start
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.ui.changeText
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.hallName
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.withStrongPlace
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import app.taktfahrplan.core.ui.R as UiR

private val CardPadding = 12.dp
private val ColumnGap = 10.dp
private val RowGap = 3.dp

/** One row of the timeline: the time at the start, what happens beside it. */
@Composable
internal fun TimelineRow(
    row: PlanRow,
    colorMode: ColorMode,
    onOpenSession: (SessionId) -> Unit,
    onOpenOwn: (Long) -> Unit,
    onOpenGap: (PlanRow.Gap) -> Unit,
    onRemovePick: (SessionId) -> Unit,
    onApply: (PlanSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    val card = @Composable { entry: PlanEntry, isInConflict: Boolean, cardModifier: Modifier ->
        EntryCard(entry, colorMode, isInConflict, onOpenSession, onOpenOwn, onRemovePick, cardModifier)
    }
    Row(modifier.fillMaxWidth().padding(vertical = RowGap / 2), Arrangement.spacedBy(ColumnGap)) {
        val timeWidth = widthOf(listOf(WIDEST_TIME), MaterialTheme.typography.labelMedium)
        val timeModifier = Modifier.width(timeWidth)
        when (row) {
            is PlanRow.Entry -> {
                TimeColumn(row.entry.item.start, row.entry.item.end, row.entry.isOver, timeModifier)
                card(row.entry, false, Modifier.weight(1f))
            }
            is PlanRow.Conflict -> {
                TimeColumn(row.entries.first().item.start, row.entries.maxOf { it.item.end }, row.entries.all { it.isOver }, timeModifier)
                Conflict(row, card, onApply, Modifier.weight(1f))
            }
            is PlanRow.Walk -> {
                Box(timeModifier)
                Walk(row, Modifier.weight(1f))
            }
            is PlanRow.Gap -> {
                Box(timeModifier)
                Gap(row, onClick = { onOpenGap(row) }, Modifier.weight(1f))
            }
            is PlanRow.Now -> NowLine(row.time, timeWidth)
        }
    }
}

private const val WIDEST_TIME = "00:00"

/** The screen reader gets the times with the card instead. */
@Composable
private fun TimeColumn(start: Instant, end: Instant, isOver: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.padding(top = CardPadding).clearAndSetSemantics {}, horizontalAlignment = Alignment.End) {
        Text(
            text = formatTime(start),
            color = if (isOver) scheme.onSurfaceVariant else scheme.onSurface,
            maxLines = 1,
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = formatTime(end),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun NowLine(now: Instant, timeWidth: Dp) {
    val time = formatTime(now)
    val description = stringResource(R.string.plan_now, time)
    val color = TaktfahrplanTheme.colors.now
    Row(
        modifier = Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(ColumnGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(time, Modifier.width(timeWidth), color, textAlign = TextAlign.End, maxLines = 1, style = MaterialTheme.typography.labelMedium)
        HorizontalDivider(thickness = 2.dp, color = color)
    }
}

/** Filled if the visitor attends it, with an outline if that is not sure yet, and quiet once it is over. */
@Composable
private fun EntryCard(
    entry: PlanEntry,
    colorMode: ColorMode,
    isInConflict: Boolean,
    onOpenSession: (SessionId) -> Unit,
    onOpenOwn: (Long) -> Unit,
    onRemovePick: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val session = (entry.item as? PlanItem.Picked)?.session
    val isMaybe = (entry.item as? PlanItem.Picked)?.state == PickState.Maybe
    val isCancelled = session?.cancelled == true
    val colors = entryColors(entry, colorMode)
    val time = timeRangeText(entry.item.start, entry.item.end)
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = colors.container,
        contentColor = colors.onContainer,
        border = BorderStroke(2.dp, TaktfahrplanTheme.colors.planOutline).takeIf { isMaybe && !entry.isOver },
    ) {
        Column {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        onClickLabel = stringResource(if (session == null) R.string.own_edit else UiR.string.session_open),
                        role = Role.Button,
                        onClick = when (val item = entry.item) {
                            is PlanItem.Picked -> dropUnlessResumed { onOpenSession(item.session.id) }
                            is PlanItem.Own -> {
                                { onOpenOwn(item.id) }
                            }
                        },
                    )
                    .semantics { if (!isInConflict) stateDescription = time }
                    .heightIn(min = 48.dp)
                    .padding(CardPadding),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = entry.item.title,
                    style = MaterialTheme.typography.titleSmall,
                    textDecoration = if (isCancelled) TextDecoration.LineThrough else null,
                )
                if (isCancelled) {
                    Detail(stringResource(UiR.string.session_cancelled), MaterialTheme.colorScheme.error, TaktfahrplanIcons.Cancelled, isBold = true)
                }
                entry.change?.let { changeText(it) }?.let {
                    Detail(AnnotatedString(it), colors.onContainer, TaktfahrplanIcons.Schedule, Modifier.speaksPlace(it), isBold = true)
                }
                if (!session?.speakers.isNullOrEmpty()) Detail(session.speakers.joinToString(), colors.onContainer)
                // Entries that overlap have times of their own.
                if (isInConflict) Detail(time, colors.onContainerVariant)
                if (session == null) {
                    val place = entry.room?.let { placeText(it, locationText = null) }
                    val text = place ?: stringResource(UiR.string.own_entry)
                    Detail(AnnotatedString(text), colors.onContainerVariant, TaktfahrplanIcons.Person, Modifier.speaksPlace(text))
                } else {
                    val icon = sessionIcon(session.kind, session.track, colorMode)
                    val place = placeText(entry.room, session.locationText)
                    Detail(withStrongPlace(place, place), colors.onContainerVariant, icon, Modifier.speaksPlace(place))
                    if (session.canOnlyBeSeenLive) {
                        Detail(stringResource(UiR.string.session_not_recorded), colors.onContainerVariant, TaktfahrplanIcons.NotRecorded)
                    }
                }
                if (isMaybe) Detail(stringResource(UiR.string.pick_maybe), colors.onContainerVariant, TaktfahrplanIcons.StarHalf)
            }
            if (isCancelled) {
                TextButton(
                    onClick = { onRemovePick(session.id) },
                    modifier = Modifier.heightIn(min = 48.dp),
                    shape = MaterialTheme.shapes.medium,
                ) { Text(stringResource(UiR.string.pick_remove), color = MaterialTheme.colorScheme.onSurface) }
            }
        }
    }
}

@Composable
private fun entryColors(entry: PlanEntry, colorMode: ColorMode): CategoryColors {
    val plan = TaktfahrplanTheme.colors
    val scheme = MaterialTheme.colorScheme
    val item = entry.item
    return when {
        entry.isOver || item is PlanItem.Picked && item.session.cancelled ->
            CategoryColors(scheme.onSurfaceVariant, scheme.surfaceContainer, scheme.onSurfaceVariant, scheme.onSurfaceVariant)
        entry.isNext -> CategoryColors(plan.planOutline, plan.plan, plan.onPlan, plan.onPlanVariant)
        item is PlanItem.Picked -> sessionColors(item.session, colorMode)
        else -> plan.categories.neutral
    }
}

@Composable
private fun Detail(text: String, color: Color, @DrawableRes icon: Int? = null, isBold: Boolean = false) =
    Detail(AnnotatedString(text), color, icon, isBold = isBold)

@Composable
private fun Detail(
    text: AnnotatedString,
    color: Color,
    @DrawableRes icon: Int?,
    modifier: Modifier = Modifier,
    isBold: Boolean = false,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (icon != null) DetailIcon(icon, color)
        Text(text, color = color, fontWeight = FontWeight.SemiBold.takeIf { isBold }, style = MaterialTheme.typography.bodySmall)
    }
}

/** Grows with the text beside it and sits on its first line. */
@Composable
private fun DetailIcon(@DrawableRes icon: Int, color: Color) {
    val size = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
    Icon(painterResource(icon), contentDescription = null, Modifier.size(size), tint = color)
}

/** Two entries beside each other if they fit, else all below each other, and what to do about them. */
@Composable
private fun Conflict(
    conflict: PlanRow.Conflict,
    card: @Composable (PlanEntry, Boolean, Modifier) -> Unit,
    onApply: (PlanSuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(RowGap)) {
        BoxWithConstraints {
            // About ten characters of a title. Measured with a small size, because large ones grow less with the setting.
            val narrowest = with(LocalDensity.current) { 13.sp.toDp() } * 11
            if (conflict.entries.size == 2 && (maxWidth - RowGap) / 2 >= narrowest) {
                Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(RowGap)) {
                    conflict.entries.forEach { card(it, true, Modifier.weight(1f).fillMaxHeight()) }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                    conflict.entries.forEach { card(it, true, Modifier.fillMaxWidth()) }
                }
            }
        }
        conflict.resolution?.let { ResolutionBox(it, onApply) }
    }
}

@Composable
private fun ResolutionBox(resolution: Resolution, onApply: (PlanSuggestion) -> Unit) {
    Surface(Modifier.fillMaxWidth(), MaterialTheme.shapes.medium, MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(CardPadding), Arrangement.spacedBy(8.dp)) {
            when (resolution) {
                Resolution.MoveOwn -> Text(stringResource(R.string.plan_move_own), style = MaterialTheme.typography.bodyMedium)
                is Resolution.Suggested -> {
                    Text(stringResource(R.string.plan_overlap), style = MaterialTheme.typography.titleSmall)
                    Text(textOf(resolution), style = MaterialTheme.typography.bodyMedium)
                    // A day can have several of these buttons, so each says what it does.
                    val description = stringResource(R.string.plan_apply_this, textOf(resolution))
                    Button(
                        onClick = { onApply(resolution.suggestion) },
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = description },
                        shape = MaterialTheme.shapes.medium,
                    ) { Text(stringResource(R.string.plan_apply)) }
                }
            }
        }
    }
}

@Composable
private fun textOf(resolution: Resolution.Suggested): String {
    val sentences = listOf(
        R.plurals.plan_keep to resolution.keep,
        R.plurals.plan_to_watch_later to resolution.watchLater,
        R.plurals.plan_drop to resolution.drop,
    ).filter { (_, titles) -> titles.isNotEmpty() }
        .map { (text, titles) -> pluralStringResource(text, titles.size, quotedTitles(titles)) }
    val repeats = resolution.repeats.map {
        val title = stringResource(R.string.plan_quoted, it.title)
        stringResource(R.string.plan_runs_again, title, weekdayText(it.start), formatTime(it.start))
    }
    return (sentences + repeats).joinToString(" ")
}

@Composable
private fun Walk(walk: PlanRow.Walk, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val isWarning = walk.available != null && !walk.isOver
    val target = walk.to?.let { room ->
        if (room.isMainStage) placeText(room, locationText = null) else hallName(room.hall)?.let { stringResource(it) }
    }
    val exact = durationText(walk.minutes.minutes)
    val time = if (walk.isEstimate) stringResource(UiR.string.about, exact) else exact
    val text = when {
        walk.available != null -> stringResource(R.string.plan_walk_short, time, walk.available)
        target != null -> stringResource(R.string.plan_walk_to, time, target)
        else -> stringResource(R.string.plan_walk, time)
    }
    Box(modifier.padding(horizontal = CardPadding, vertical = 6.dp).speaksPlace(text)) {
        Detail(text, if (isWarning) scheme.error else scheme.onSurfaceVariant, TaktfahrplanIcons.Walk, isBold = isWarning)
    }
}

/** Opens what fits. Without anything that fits it is only a remark. */
@Composable
private fun Gap(gap: PlanRow.Gap, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val content = @Composable {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(CardPadding),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (gap.events.isNotEmpty()) Icon(painterResource(TaktfahrplanIcons.AddCircle), contentDescription = null)
            Column {
                Text(stringResource(R.string.plan_free, durationText(gap.until - gap.from)), style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (gap.events.isEmpty()) {
                        stringResource(R.string.plan_fitting_none)
                    } else {
                        pluralStringResource(R.plurals.plan_fitting, gap.events.size, gap.events.size)
                    },
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
    val color = MaterialTheme.colorScheme.surfaceContainer
    if (gap.events.isEmpty()) {
        Surface(modifier, MaterialTheme.shapes.medium, color, content = content)
    } else {
        Surface(onClick, modifier.semantics { role = Role.Button }, shape = MaterialTheme.shapes.medium, color = color, content = content)
    }
}
