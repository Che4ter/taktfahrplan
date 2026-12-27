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
import app.taktfahrplan.core.designsystem.rememberPaneInsetsDecorator
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.ImportKey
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

/**
 * Where the visitor is. Every top level destination has its own back stack. Leaving a destination closes the pages that
 * were opened from it, so that its button always leads to what it says, and back never to something from long ago.
 */
internal class Navigator(
    selected: MutableState<TopLevelDestination>,
    private val backStacks: Map<TopLevelDestination, NavBackStack<NavKey>>,
) {
    var selected: TopLevelDestination by selected
        private set

    /** What is open in the [selected] destination, starting with its root. */
    val backStack: List<NavKey>
        get() = stackOf(selected)

    /** Whether the visitor sees what the app opens with. */
    val isAtStart: Boolean
        get() = selected == TopLevelDestination.Start && backStack.size == 1

    /**
     * Shows [destination]. The events beside the list that is left stay there. Selecting the destination already shown
     * returns to its root.
     */
    fun select(destination: TopLevelDestination) {
        val left = stackOf(selected)
        if (destination == selected || left.drop(1).any { it !is EventKey }) left.keepFirst(1)
        selected = destination
    }

    /**
     * Opens [to], or returns to it if it is already open. An event takes the place of the events that [from] had
     * opened before, everything else goes on top and leaves them open. An event from a list never closes that list,
     * so one that is open below it moves up.
     * Does nothing if [from] is no longer open, for example after a second tap while the screen is leaving.
     */
    fun navigate(from: TaktfahrplanKey, to: TaktfahrplanKey) {
        val topLevel = TopLevelDestination.entries.firstOrNull { it.key == to }
        if (topLevel != null) {
            if (topLevel != selected) select(topLevel)
            return
        }
        val stack = stackOf(selected)
        if (from !in stack) return
        val alreadyOpen = stack.indexOf(to)
        if (alreadyOpen >= 0) {
            val listsBetween = (alreadyOpen + 1..stack.indexOf(from)).any { stack[it] !is EventKey }
            if (!listsBetween) {
                stack.keepFirst(alreadyOpen + 1)
                return
            }
            stack.removeAt(alreadyOpen)
        }
        if (to is EventKey) {
            while (stack.last() != from && stack.last() is EventKey) stack.removeAt(stack.lastIndex)
        }
        stack.add(to)
    }

    /** Opens [key] on top of what is shown, in the place of an earlier import that is still open. */
    fun openImport(key: ImportKey) {
        with(stackOf(selected)) {
            removeAll { it is ImportKey }
            add(key)
        }
    }

    /** Opens [key] on top of what is shown, so that back returns there. One that is open below moves up. */
    fun openEvent(key: EventKey) {
        with(stackOf(selected)) {
            remove(key)
            add(key)
        }
    }

    /** What the schedule is to search for, until it does. */
    var search: String? by mutableStateOf(null)
        private set

    /** Shows the schedule itself with the results for [query]. */
    fun openSearch(query: String) {
        openRoot(TopLevelDestination.Schedule)
        search = query
    }

    fun onSearchShown() {
        search = null
    }

    /** Shows [destination] itself, whatever is open there or where the visitor comes from. */
    fun openRoot(destination: TopLevelDestination) {
        stackOf(selected).keepFirst(1)
        stackOf(destination).keepFirst(1)
        selected = destination
    }

    /** Closes the events in the destinations out of sight. Without a second pane they would cover the list there. */
    fun closeEventsOutOfSight() {
        backStacks.forEach { (destination, stack) -> if (destination != selected) stack.keepFirst(1) }
    }

    /** Closes the current screen. From the root of a destination it returns to the start. */
    fun goBack() {
        val stack = stackOf(selected)
        if (stack.size > 1) stack.removeAt(stack.lastIndex) else selected = TopLevelDestination.Start
    }

    /**
     * Closes the screen of [key] and everything above it, such as the event beside a list.
     * Does nothing if it is no longer open, for example after a second tap while the screen is leaving.
     */
    fun close(key: TaktfahrplanKey) {
        val stack = stackOf(selected)
        val index = stack.indexOf(key)
        if (index > 0) stack.keepFirst(index)
    }

    /**
     * The entries on screen or behind it. Those of the start come first, so that back leaves the app from there.
     * All stacks keep their state, also those that are not in the list. [entryOf] also learns whether the entry lies over
     * a page without a list, such as the settings, and so has nothing to stand beside.
     */
    @Composable
    fun entries(entryOf: (TopLevelDestination, NavKey, isOverPage: Boolean) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
        val entries = backStacks.mapValues { (destination, stack) ->
            rememberDecoratedNavEntries(
                backStack = stack,
                entryDecorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                    rememberPaneInsetsDecorator(),
                ),
                entryProvider = { key -> entryOf(destination, key, stack.isOverPage(key)) },
            )
        }
        return setOf(TopLevelDestination.Start, selected).flatMap(entries::getValue)
    }

    private fun stackOf(destination: TopLevelDestination) = backStacks.getValue(destination)

    private fun List<NavKey>.isOverPage(key: NavKey): Boolean =
        take(indexOf(key).coerceAtLeast(0)).lastOrNull { it !is EventKey }?.let { !(it as TaktfahrplanKey).isList } ?: false

    private fun NavBackStack<NavKey>.keepFirst(count: Int) {
        while (size > count) removeAt(lastIndex)
    }
}
