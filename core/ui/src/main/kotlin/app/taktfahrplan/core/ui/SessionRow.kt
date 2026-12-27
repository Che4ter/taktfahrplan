package app.taktfahrplan.core.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track

/** What a [SessionRow] shows. Texts are ready to display. */
public data class SessionRowState(
    val title: String,
    val speakers: String?,
    val timeText: String,
    val placeText: String,
    /** Language codes, such as `de`. Without any, the row says that the language is not known. */
    val languages: List<String>,
    val kind: SessionKind,
    val track: Track?,
    val colorMode: ColorMode,
    /** `null` if the session is not in the plan. */
    val pick: PickState?,
    /** Shown on the main stage only, because nothing else is ever recorded. */
    val notRecorded: Boolean,
    /** When the session runs again. */
    val repeatHint: String?,
    val cancelled: Boolean,
    /** Whether it joined the schedule lately and the visitor has not opened it. */
    val isNew: Boolean = false,
)

/**
 * One session in a list. The row opens it, the button at the end puts it into the plan.
 * With [onSetPick] a long press offers the other states of the plan, and screen readers get them as actions of the row.
 * What matters most right now can stand above the time, as the [lead].
 */
@Composable
public fun SessionRow(
    state: SessionRowState,
    onClick: () -> Unit,
    onPick: () -> Unit,
    modifier: Modifier = Modifier,
    onSetPick: ((PickState?) -> Unit)? = null,
    lead: @Composable (() -> Unit)? = null,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val longPress = if (onSetPick == null) {
        Modifier
    } else {
        Modifier.onLongPress {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            menuOpen = true
        }
    }
    val pickActions = if (onSetPick == null) emptyList() else pickActions(state.pick, onSetPick)
    Surface(
        modifier = modifier.fillMaxWidth().then(longPress),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Row {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        onClickLabel = stringResource(R.string.session_open),
                        role = Role.Button,
                        onClick = onClick,
                    )
                    .semantics { customActions = pickActions }
                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CategoryTile(state)
                SessionTexts(state, lead, Modifier.weight(1f))
            }
            Box(Modifier.padding(top = 10.dp, end = 10.dp)) {
                PickButton(title = state.title, pick = state.pick, onClick = onPick)
                if (onSetPick != null) {
                    PickMenu(menuOpen, state.pick, onSetPick, onDismiss = { menuOpen = false })
                }
            }
        }
    }
}

/** Also reacts to a press on a child that is clickable itself, which then gets no click. */
private fun Modifier.onLongPress(action: () -> Unit): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture
        action()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

/** What a session with this [pick] can change to, with `null` for leaving the plan. */
private fun otherPicks(pick: PickState?): List<PickState?> = PickState.entries.plus(null).filter { it != pick }

@StringRes
private fun pickAction(pick: PickState?) = if (pick == null) R.string.pick_remove else pickName(pick)

/** What screen readers offer to change the [pick] of a session. */
@Composable
public fun pickActions(pick: PickState?, onSetPick: (PickState?) -> Unit): List<CustomAccessibilityAction> =
    otherPicks(pick).map { other ->
        CustomAccessibilityAction(stringResource(pickAction(other))) {
            onSetPick(other)
            true
        }
    }

@Composable
private fun PickMenu(expanded: Boolean, pick: PickState?, onSetPick: (PickState?) -> Unit, onDismiss: () -> Unit) {
    DropdownMenu(expanded, onDismissRequest = onDismiss) {
        otherPicks(pick).forEach { other ->
            DropdownMenuItem(
                text = { Text(stringResource(pickAction(other))) },
                onClick = {
                    onDismiss()
                    onSetPick(other)
                },
                leadingIcon = { Icon(painterResource(pickIcon(other)), contentDescription = null) },
            )
        }
    }
}

@Composable
private fun CategoryTile(state: SessionRowState) {
    val colors = sessionColors(state.kind, state.track, state.colorMode)
    Box(
        modifier = Modifier.size(44.dp).background(colors.container, MaterialTheme.shapes.small),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(sessionIcon(state.kind, state.track, state.colorMode)),
            // The kind and the track are written out in the row.
            contentDescription = null,
            tint = colors.onContainer,
        )
    }
}

@Composable
private fun SessionTexts(state: SessionRowState, lead: @Composable (() -> Unit)?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        // A long title keeps the whole width, and the mark comes below it.
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.title,
                style = MaterialTheme.typography.titleSmall,
                textDecoration = if (state.cancelled) TextDecoration.LineThrough else null,
            )
            if (state.isNew) NewMark()
        }
        if (state.cancelled) {
            Detail(
                text = stringResource(R.string.session_cancelled),
                icon = TaktfahrplanIcons.Cancelled,
                color = MaterialTheme.colorScheme.error,
                weight = FontWeight.SemiBold,
            )
        }
        if (state.speakers != null) {
            Detail(state.speakers, color = MaterialTheme.colorScheme.onSurface, weight = FontWeight.Medium)
        }
        lead?.invoke()
        Detail(withStrongPlace(state.timeText + SEPARATOR + state.placeText, state.placeText))
        CategoryDetail(state)
        if (state.repeatHint != null) Detail(state.repeatHint, icon = TaktfahrplanIcons.Repeat)
    }
}

@Composable
private fun NewMark() {
    Text(
        text = stringResource(R.string.session_new),
        modifier = Modifier
            .background(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.shapes.extraSmall)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        color = MaterialTheme.colorScheme.onSecondaryContainer,
        style = MaterialTheme.typography.labelSmall,
    )
}

@Composable
private fun CategoryDetail(state: SessionRowState) {
    val track = state.track?.takeIf { state.colorMode == ColorMode.Track }
    val languages = state.languages.joinToString { it.uppercase() }.ifEmpty { stringResource(R.string.language_not_set) }
    val notRecorded = state.notRecorded && state.kind == SessionKind.MainStage
    Detail(
        text = listOfNotNull(
            stringResource(kindName(state.kind)),
            track?.let { stringResource(trackName(it)) },
            languages,
        ).joinToString(SEPARATOR),
        icon = TaktfahrplanIcons.NotRecorded.takeIf { notRecorded },
        iconDescription = stringResource(R.string.session_not_recorded),
    )
}

@Composable
private fun Detail(
    text: String,
    @DrawableRes icon: Int? = null,
    iconDescription: String? = null,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    weight: FontWeight? = null,
) = Detail(AnnotatedString(text), icon, iconDescription, color, weight)

@Composable
private fun Detail(
    text: AnnotatedString,
    @DrawableRes icon: Int? = null,
    iconDescription: String? = null,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    weight: FontWeight? = null,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (icon != null) {
            // Grows with the text and sits on its first line.
            val size = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
            Icon(painterResource(icon), iconDescription, Modifier.size(size), tint = color)
        }
        Text(text, color = color, fontWeight = weight, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PickButton(title: String, pick: PickState?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = TaktfahrplanTheme.colors
    val container by animateColorAsState(
        targetValue = when (pick) {
            PickState.Going -> colors.plan
            PickState.Maybe -> MaterialTheme.colorScheme.surfaceContainer
            PickState.WatchLater, null -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "pick",
    )
    val description = stringResource(R.string.session_pick, title)
    val state = stringResource(pickName(pick))
    OutlinedIconButton(
        onClick = onClick,
        shapes = IconButtonShapes(MaterialTheme.shapes.medium, pressedShape = MaterialTheme.shapes.extraSmall),
        modifier = modifier.size(48.dp).semantics {
            contentDescription = description
            stateDescription = state
        },
        colors = IconButtonDefaults.outlinedIconButtonColors(
            containerColor = container,
            contentColor = if (pick == PickState.Going) colors.onPlan else MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(2.dp, colors.planOutline).takeIf { pick == PickState.Maybe },
    ) {
        Icon(painterResource(pickIcon(pick)), contentDescription = null)
    }
}

/** The icon of a [pick], or of a session that is not in the plan. */
@DrawableRes
public fun pickIcon(pick: PickState?): Int = when (pick) {
    PickState.Going -> TaktfahrplanIcons.StarFilled
    PickState.Maybe -> TaktfahrplanIcons.StarHalf
    PickState.WatchLater -> TaktfahrplanIcons.Play
    null -> TaktfahrplanIcons.Star
}

/** The name of a [pick], or that a session is not in the plan. */
@StringRes
public fun pickName(pick: PickState?): Int = when (pick) {
    PickState.Going -> R.string.pick_going
    PickState.Maybe -> R.string.pick_maybe
    PickState.WatchLater -> R.string.pick_watch_later
    null -> R.string.pick_none
}
