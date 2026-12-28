package app.taktfahrplan.core.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconButtonShapes
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.designsystem.dashedOutline
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import app.taktfahrplan.core.model.UnseenChange
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.model.canOnlyBeSeenLive

/** What a [SessionRow] shows. Texts are ready to display. */
public data class SessionRowState(
    val title: String,
    val speakers: String?,
    val timeText: String,
    /** The time for a screen reader, which goes from row to row and leaves out what stands above them. */
    val spokenTimeText: String = timeText,
    val placeText: String,
    /** Language codes, such as `de`. Without any, the row says that the language is not known. */
    val languages: List<String>,
    val kind: SessionKind,
    val track: Track?,
    val colorMode: ColorMode,
    /** `null` if the session is not in the plan. */
    val pick: PickState?,
    val recordingPlanned: Boolean,
    /** When the session runs again. */
    val repeatHint: String?,
    val cancelled: Boolean,
    /** Whether it joined the schedule lately and the visitor has not opened it. */
    val isNew: Boolean = false,
    /** Whether the visitor turned the session down and it is not in the plan either, but the list shows it all the same. */
    val turnedDown: Boolean = false,
    /** What the visitor does not know yet about their plan. */
    val change: UnseenChange? = null,
    /** Whether the row steps back behind the others, because the visitor is done with the session. */
    val isDone: Boolean = false,
)

private fun SessionRowState.toMenuState() =
    PickMenuState(pick, cancelled, hasRecording = recordingPlanned, turnedDown)

/**
 * One session in a list. The row opens it, the star at the end puts it into the plan.
 *
 * [onSetPick] is for all the other choices, each of them with its name: a menu after a long press or a tap on a star that
 * is set, and the actions of screen readers. A swipe to the right plans the session and one to the left marks it as a
 * maybe. Without [onSetTurnedDown] the menu does not offer to turn it down, or to show it again, and without
 * [onShare] it does not offer to share it. The [way] is in there too if there is one.
 *
 * With [nudge] the row moves aside by itself once to show what a swipe does. [onGestureKnown] is called when the visitor
 * has seen that, and with every swipe or long press.
 *
 * What matters most right now can stand above the time, as the [lead]. Buttons of their own go [below] the texts.
 *
 * A yellow outline tells what the visitor has picked from everything else. Without [outlinesPick] there is none, for a
 * list in which everything is picked.
 */
@Composable
public fun SessionRow(
    state: SessionRowState,
    onClick: () -> Unit,
    onPick: () -> Unit,
    onSetPick: (PickState?) -> Unit,
    modifier: Modifier = Modifier,
    onSetTurnedDown: ((Boolean) -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    way: Way? = null,
    nudge: Boolean = false,
    onGestureKnown: () -> Unit = {},
    outlinesPick: Boolean = true,
    lead: @Composable (() -> Unit)? = null,
    below: @Composable (() -> Unit)? = null,
) {
    val menuState = state.toMenuState()
    var menuOpen by remember { mutableStateOf(false) }
    // A pick is not lost by accident, and a cancelled session cannot be planned.
    val opensMenu = state.pick != null || state.cancelled
    val onLongPress = {
        menuOpen = true
        onGestureKnown()
    }
    SwipeToPick(state.pick, enabled = !state.cancelled, onSetPick, nudge, onGestureKnown, modifier) {
        RowSurface(
            state = state,
            onClick = onClick,
            starAction = stringResource(if (opensMenu) R.string.pick_action_choose else R.string.pick_action_plan),
            onStar = { if (opensMenu) menuOpen = true else onPick() },
            onLongPress = onLongPress,
            actions = pickActions(menuState, onSetPick, onSetTurnedDown, onShare, way),
            // A cancelled session is no longer in the plan of the day.
            outlined = state.pick.takeIf { outlinesPick && !state.cancelled },
            lead = lead,
            below = below,
        ) { PickMenu(menuOpen, menuState, onSetPick, onSetTurnedDown, onDismiss = { menuOpen = false }, onShare = onShare, way = way) }
    }
}

@Composable
private fun RowSurface(
    state: SessionRowState,
    onClick: () -> Unit,
    starAction: String,
    onStar: () -> Unit,
    onLongPress: () -> Unit,
    actions: List<CustomAccessibilityAction>,
    outlined: PickState?,
    lead: @Composable (() -> Unit)?,
    below: @Composable (() -> Unit)?,
    menu: @Composable () -> Unit,
) {
    val shape = MaterialTheme.shapes.small
    val yellow = TaktfahrplanTheme.colors.planOutline
    val dashes = if (outlined == PickState.WatchLater) Modifier.dashedOutline(yellow, shape) else Modifier
    Surface(
        modifier = Modifier.fillMaxWidth().then(dashes),
        shape = shape,
        color = MaterialTheme.colorScheme.run { if (state.isDone) surface else surfaceContainer },
        contentColor = MaterialTheme.colorScheme.run { if (state.isDone) onSurfaceVariant else onSurface },
        border = BorderStroke(2.dp, yellow).takeIf { outlined == PickState.Going || outlined == PickState.Maybe },
    ) {
        Column {
            Row {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .combinedClickable(
                            onClickLabel = stringResource(R.string.session_open),
                            role = Role.Button,
                            onLongClickLabel = stringResource(R.string.pick_action_choose),
                            onLongClick = onLongPress,
                            onClick = onClick,
                        )
                        .semantics { customActions = actions }
                        .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CategoryTile(state)
                    SessionTexts(state, lead, Modifier.weight(1f))
                }
                Box(Modifier.padding(top = 10.dp, end = 10.dp).onLongPressOfChild(onLongPress)) {
                    PickButton(title = state.title, pick = state.pick, action = starAction, onClick = onStar)
                    menu()
                }
            }
            if (below != null) {
                // In line with the texts.
                Box(Modifier.padding(start = 68.dp, end = 12.dp, bottom = 12.dp)) { below() }
            }
        }
    }
}

/** For a press on a child that is clickable itself, which then gets no click. */
@Composable
private fun Modifier.onLongPressOfChild(action: () -> Unit): Modifier {
    val currentAction by rememberUpdatedState(action)
    val haptics = LocalHapticFeedback.current
    return pointerInput(haptics) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (awaitLongPressOrCancellation(down.id) == null) return@awaitEachGesture
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            currentAction()
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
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
            // The row reads out the kind and writes out the track.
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
                text = titleText(state.title, state.languages),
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
        if (state.turnedDown) {
            Detail(
                text = stringResource(R.string.session_dismissed),
                icon = TaktfahrplanIcons.Close,
                color = MaterialTheme.colorScheme.onSurface,
                weight = FontWeight.SemiBold,
            )
        }
        if (state.speakers != null) {
            Detail(state.speakers, color = LocalContentColor.current, weight = FontWeight.Medium)
        }
        lead?.invoke()
        TimeAndPlace(state)
        state.change?.let { changeText(it) }?.let {
            Detail(
                text = AnnotatedString(it),
                modifier = Modifier.speaksPlace(it),
                icon = TaktfahrplanIcons.Schedule,
                color = MaterialTheme.colorScheme.onSurface,
                weight = FontWeight.SemiBold,
            )
        }
        state.track?.takeIf { state.colorMode == ColorMode.Track }?.let { Detail(stringResource(trackName(it))) }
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

/** A dot that keeps a short text after it from standing alone on the next line. */
private const val STICKY_SEPARATOR = "\u00A0·\u00A0"

/**
 * Also with the languages, which stay together on a line. The tile shows the kind and the icon that there is no recording,
 * so both are only read out.
 */
@Composable
private fun TimeAndPlace(state: SessionRowState) {
    val timeAndPlace = state.timeText + SEPARATOR + state.placeText
    val languages = state.languages.joinToString { it.uppercase() }.ifEmpty { stringResource(R.string.language_not_set) }
    val isNotRecorded = canOnlyBeSeenLive(state.kind, state.recordingPlanned)
    val spoken = listOfNotNull(
        state.spokenTimeText,
        state.placeText,
        languages,
        stringResource(kindName(state.kind)),
        stringResource(R.string.session_not_recorded).takeIf { isNotRecorded },
    )
    Detail(
        text = withStrongPlace(timeAndPlace, state.placeText) + AnnotatedString(STICKY_SEPARATOR + languages.replace(", ", ",\u00A0")),
        modifier = Modifier.speaksPlace(spoken.joinToString(SEPARATOR)),
        icon = TaktfahrplanIcons.NotRecorded.takeIf { isNotRecorded },
    )
}

@Composable
private fun Detail(
    text: String,
    @DrawableRes icon: Int? = null,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    weight: FontWeight? = null,
) = Detail(AnnotatedString(text), Modifier, icon, color, weight)

/** A line whose [icon] says nothing by itself. */
@Composable
private fun Detail(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    weight: FontWeight? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (icon != null) {
            // Grows with the text and sits on its first line.
            val size = with(LocalDensity.current) { MaterialTheme.typography.bodySmall.lineHeight.toDp() }
            Icon(painterResource(icon), contentDescription = null, Modifier.size(size), tint = color)
        }
        Text(text, color = color, fontWeight = weight, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PickButton(
    title: String,
    pick: PickState?,
    action: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = TaktfahrplanTheme.colors
    val container by animateColorAsState(
        targetValue = when (pick) {
            PickState.Going -> colors.plan
            PickState.Maybe, PickState.WatchLater -> MaterialTheme.colorScheme.surfaceContainer
            null -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        animationSpec = MaterialTheme.motionScheme.defaultEffectsSpec(),
        label = "pick",
    )
    val roundness by animateFloatAsState(
        targetValue = if (pick == null) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "roundness",
    )
    val description = stringResource(R.string.session_pick, title)
    val state = stringResource(pickName(pick))
    val shapes = MaterialTheme.shapes
    val outline = if (pick == PickState.WatchLater) Modifier.dashedOutline(colors.planOutline, shapes.large) else Modifier
    OutlinedIconButton(
        onClick = onClick,
        shapes = IconButtonShapes(between(shapes.medium, shapes.large, roundness), pressedShape = shapes.extraSmall),
        modifier = modifier.size(48.dp).then(outline).semantics {
            contentDescription = description
            stateDescription = state
            if (action != null) onClick(label = action, action = null)
        },
        colors = IconButtonDefaults.outlinedIconButtonColors(
            containerColor = container,
            contentColor = if (pick == PickState.Going) colors.onPlan else MaterialTheme.colorScheme.onSurface,
        ),
        border = BorderStroke(2.dp, colors.planOutline).takeIf { pick == PickState.Maybe },
    ) {
        Icon(painterResource(pickIcon(pick)), contentDescription = null, Modifier.popWith(pick))
    }
}

private fun between(start: CornerBasedShape, end: CornerBasedShape, fraction: Float): Shape =
    start.lerp(end, fraction) as? Shape ?: end

/** Grows for a moment whenever the session gets another [pick], but not when the row appears. */
@Composable
private fun Modifier.popWith(pick: PickState?): Modifier {
    val scale = remember { Animatable(1f) }
    val before = remember { arrayOf(pick) }
    val motion = MaterialTheme.motionScheme
    LaunchedEffect(pick) {
        val changed = pick != before[0]
        before[0] = pick
        if (changed && pick != null) {
            scale.animateTo(POP_SCALE, motion.fastEffectsSpec())
            scale.animateTo(1f, motion.fastSpatialSpec())
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}

private const val POP_SCALE = 1.35f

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
