package app.taktfahrplan.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.savedstate.serialization.SavedStateConfiguration
import app.taktfahrplan.core.navigation.TaktfahrplanKey
import app.taktfahrplan.core.navigation.navigationSerializersModule

private val savedKeys = SavedStateConfiguration { serializersModule = navigationSerializersModule }

/** Creates the [Navigator], which survives rotation and process death. */
@Composable
internal fun rememberNavigator(): Navigator {
    val selected = rememberSaveable { mutableStateOf(TopLevelDestination.Start) }
    val backStacks = TopLevelDestination.entries.associateWith { rememberNavBackStack(savedKeys, it.key) }
    return remember { Navigator(selected, backStacks) }
}

/** Where the visitor is. Every top level destination has its own back stack and keeps it when another one is shown. */
internal class Navigator(
    selected: MutableState<TopLevelDestination>,
    private val backStacks: Map<TopLevelDestination, NavBackStack<NavKey>>,
) {
    var selected: TopLevelDestination by selected
        private set

    /** What is open in the [selected] destination, starting with its root. */
    val backStack: List<NavKey>
        get() = stackOf(selected)

    /** Shows [destination] as it was left. Selecting the one already shown returns to its root. */
    fun select(destination: TopLevelDestination) {
        if (destination == selected) stackOf(destination).keepFirst(1)
        selected = destination
    }

    /**
     * Opens [to] on top of [from], in place of whatever [from] had opened before.
     * Does nothing if [from] is no longer open, for example after a second tap while the screen is leaving.
     */
    fun navigate(from: TaktfahrplanKey, to: TaktfahrplanKey) {
        val topLevel = TopLevelDestination.entries.firstOrNull { it.key == to }
        if (topLevel != null) {
            selected = topLevel
            return
        }
        val stack = stackOf(selected)
        val source = stack.indexOf(from)
        if (source < 0) return
        val alreadyOpen = stack.indexOf(to)
        if (alreadyOpen in 0..source) {
            stack.keepFirst(alreadyOpen + 1)
        } else {
            stack.keepFirst(source + 1)
            stack.add(to)
        }
    }

    /** Closes the current screen. From the root of a destination it returns to the start. */
    fun goBack() {
        val stack = stackOf(selected)
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else selected = TopLevelDestination.Start
    }

    /**
     * The entries on screen or behind it. Those of the start come first, so that back leaves the app from there.
     * All stacks keep their state, also those that are not in the list.
     */
    @Composable
    fun entries(entryOf: (TopLevelDestination, NavKey) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
        val entries = backStacks.mapValues { (destination, stack) ->
            rememberDecoratedNavEntries(
                backStack = stack,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                ),
                entryProvider = { key -> entryOf(destination, key) },
            )
        }
        return setOf(TopLevelDestination.Start, selected).flatMap(entries::getValue)
    }

    private fun stackOf(destination: TopLevelDestination) = backStacks.getValue(destination)

    private fun NavBackStack<NavKey>.keepFirst(count: Int) {
        while (size > count) removeAt(lastIndex)
    }
}
