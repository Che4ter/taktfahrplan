package app.taktfahrplan.core.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Way

/** What decides about the choices for a session. */
public data class PickMenuState(
    /** `null` if the session is not in the plan. */
    val pick: PickState?,
    /** A cancelled session cannot be planned any more. */
    val cancelled: Boolean,
    /** Without a recording there is nothing to watch later. */
    val hasRecording: Boolean,
    /** Whether the visitor turned the session down and it is not in the plan either. */
    val turnedDown: Boolean = false,
)

/** One choice of the menu. [pick] is what it makes of the session, or `null` if it does not plan it. */
private class Choice(
    @StringRes val name: Int,
    @DrawableRes val icon: Int,
    val pick: PickState?,
    val isActive: Boolean,
    val choose: () -> Unit,
)

private fun PickMenuState.choices(onSetPick: (PickState?) -> Unit, onSetTurnedDown: ((Boolean) -> Unit)?): List<Choice> {
    val picks = PickState.entries.filter {
        it == pick || !cancelled && (it != PickState.WatchLater || hasRecording)
    }.map {
        val name = if (it == PickState.WatchLater) R.string.pick_menu_watch_later else pickName(it)
        Choice(name, pickIcon(it), it, isActive = it == pick, choose = { onSetPick(it) })
    }
    val no = onSetTurnedDown?.let {
        Choice(R.string.pick_no, TaktfahrplanIcons.Close, pick = null, isActive = turnedDown, choose = { it(true) })
    }
    return picks + listOfNotNull(no)
}

/** What takes the session out of the state it is in, or `null` if it is in none. */
private fun PickMenuState.wayBack(onSetPick: (PickState?) -> Unit, onSetTurnedDown: ((Boolean) -> Unit)?): Choice? = when {
    pick != null -> Choice(R.string.pick_remove, pickIcon(null), pick = null, isActive = false, choose = { onSetPick(null) })
    turnedDown && onSetTurnedDown != null ->
        Choice(R.string.pick_show_again, TaktfahrplanIcons.Undo, pick = null, isActive = false, choose = { onSetTurnedDown(false) })
    else -> null
}

@Composable
private fun Way.toChoice(): Choice {
    val showWay = LocalShowWay.current
    return Choice(R.string.way_show, TaktfahrplanIcons.Walk, pick = null, isActive = false, choose = { showWay(this) })
}

private fun (() -> Unit).toChoice() = Choice(R.string.share, TaktfahrplanIcons.Share, pick = null, isActive = false, choose = this)

/**
 * Every choice for a session with its name, the active one marked. It opens at the layout it is in.
 * Without [onSetTurnedDown] it does not offer to turn the session down, or to show it again. Without [onShare] it does not
 * offer to share it, and without a [way] it does not offer to show one.
 */
@Composable
public fun PickMenu(
    expanded: Boolean,
    state: PickMenuState,
    onSetPick: (PickState?) -> Unit,
    onSetTurnedDown: ((Boolean) -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onShare: (() -> Unit)? = null,
    way: Way? = null,
) {
    val others = listOfNotNull(way?.toChoice(), onShare?.toChoice(), state.wayBack(onSetPick, onSetTurnedDown))
    val groups = listOf(state.choices(onSetPick, onSetTurnedDown), others).filter { it.isNotEmpty() }
    DropdownMenuPopup(expanded, onDismissRequest = onDismiss, modifier = modifier.verticalScroll(rememberScrollState())) {
        groups.forEachIndexed { index, choices ->
            if (index > 0) Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            ChoiceGroup(choices, isFirst = index == 0, isLast = index == groups.lastIndex, onDismiss)
        }
    }
}

@Composable
private fun ChoiceGroup(choices: List<Choice>, isFirst: Boolean, isLast: Boolean, onDismiss: () -> Unit) {
    val shapes = MaterialTheme.shapes
    DropdownMenuGroup(
        shapes = MenuDefaults.groupShapes(shapes.large.joined(isFirst, isLast), inactiveShape = shapes.small),
        // Else it would look like the row below it.
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        choices.forEachIndexed { index, choice ->
            SelectableDropdownMenuItem(
                selected = choice.isActive,
                onClick = {
                    onDismiss()
                    if (!choice.isActive) choice.choose()
                },
                text = { Text(stringResource(choice.name)) },
                shapes = MenuDefaults.itemShapes(
                    shape = shapes.medium.joined(isFirst = index == 0, isLast = index == choices.lastIndex),
                    selectedShape = shapes.medium,
                ),
                leadingIcon = { ChoiceIcon(choice) },
                selectedLeadingIcon = { ChoiceIcon(choice) },
                colors = choiceColors(choice.pick),
            )
        }
    }
}

@Composable
private fun ChoiceIcon(choice: Choice) = Icon(painterResource(choice.icon), contentDescription = null)

/** Every state of the plan has its colour here, and turning down has none. */
@Composable
private fun choiceColors(pick: PickState?): SelectableMenuItemColors {
    val colors = TaktfahrplanTheme.colors
    val content = if (pick == null) MaterialTheme.colorScheme.inverseOnSurface else colors.onPlan
    return MenuDefaults.selectableItemColors(
        containerColor = Color.Transparent,
        selectedContainerColor = if (pick == null) MaterialTheme.colorScheme.inverseSurface else colors.plan,
        selectedTextColor = content,
        selectedLeadingIconColor = content,
    )
}

/** This shape with small corners where it meets the one above or below it. */
@Composable
private fun CornerBasedShape.joined(isFirst: Boolean, isLast: Boolean): CornerBasedShape {
    val inner = MaterialTheme.shapes.extraSmall
    return copy(
        topStart = if (isFirst) topStart else inner.topStart,
        topEnd = if (isFirst) topEnd else inner.topEnd,
        bottomEnd = if (isLast) bottomEnd else inner.bottomEnd,
        bottomStart = if (isLast) bottomStart else inner.bottomStart,
    )
}

/** The choices of [PickMenu] that change anything, for screen readers and the keyboard. */
@Composable
public fun pickActions(
    state: PickMenuState,
    onSetPick: (PickState?) -> Unit,
    onSetTurnedDown: ((Boolean) -> Unit)?,
    onShare: (() -> Unit)? = null,
    way: Way? = null,
): List<CustomAccessibilityAction> {
    val choices = state.choices(onSetPick, onSetTurnedDown).filter { !it.isActive } +
        listOfNotNull(way?.toChoice(), onShare?.toChoice(), state.wayBack(onSetPick, onSetTurnedDown))
    return choices.map { choice ->
        CustomAccessibilityAction(stringResource(choice.name)) {
            choice.choose()
            true
        }
    }
}
