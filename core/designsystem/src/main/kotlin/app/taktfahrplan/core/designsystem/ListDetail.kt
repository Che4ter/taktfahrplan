package app.taktfahrplan.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.WindowAdaptiveInfo
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffoldRole
import androidx.compose.material3.adaptive.layout.PaneAdaptedValue
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.LocalListDetailSceneScope
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.scene.SceneStrategy
import androidx.window.core.layout.WindowSizeClass.Companion.HEIGHT_DP_MEDIUM_LOWER_BOUND
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND

private val ListWidthOnMedium = 300.dp

/**
 * Shows a [listPane] beside its [detailPane] from medium width, and one of them at a time below that or in a low window.
 * Back removes one entry at every width.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
@Composable
public fun <T : Any> rememberListDetailStrategy(): SceneStrategy<T> {
    val windowInfo = currentWindowAdaptiveInfoV2()
    val directive = remember(windowInfo) { paneDirective(windowInfo) }
    return rememberListDetailSceneStrategy(
        directive = directive,
        backNavigationBehavior = BackNavigationBehavior.PopLatest,
    )
}

/** How many panes fit into the window, and how wide they are. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
internal fun paneDirective(windowInfo: WindowAdaptiveInfo): PaneScaffoldDirective {
    val material = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(windowInfo)
    return material.copy(
        // Beside each other in a low window, neither would show more than a few lines.
        maxHorizontalPartitions = if (windowInfo.isLow) 1 else material.maxHorizontalPartitions,
        // Screens bring their own margins.
        horizontalPartitionSpacerSize = 0.dp,
        defaultPanePreferredWidth =
            if (windowInfo.windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND)) {
                material.defaultPanePreferredWidth
            } else {
                ListWidthOnMedium
            },
    )
}

private val WindowAdaptiveInfo.isLow: Boolean
    get() = !windowSizeClass.isHeightAtLeastBreakpoint(HEIGHT_DP_MEDIUM_LOWER_BOUND)

/** Whether height is what the window lacks, as on a phone on its side. */
@Composable
public fun isLowWindow(): Boolean = currentWindowAdaptiveInfoV2().isLow

/** Whether the window has no room for a [listPane] and a [detailPane] side by side. */
@Composable
public fun hasOnePane(): Boolean = paneDirective(currentWindowAdaptiveInfoV2()).maxHorizontalPartitions == 1

/** Metadata of an entry that lists things. Entries with the same [sceneKey] belong together. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
public fun listPane(sceneKey: Any, detailPlaceholder: @Composable () -> Unit): Map<String, Any> =
    ListDetailSceneStrategy.listPane(sceneKey) { PaneInsets(Pane.Detail, detailPlaceholder) } + (PANE to Pane.List)

/** Metadata of an entry that shows one thing from the [listPane] with the same [sceneKey]. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
public fun detailPane(sceneKey: Any): Map<String, Any> =
    ListDetailSceneStrategy.detailPane(sceneKey) + (PANE to Pane.Detail)

/**
 * Keeps the insets of the window's sides away from the edge where two panes meet.
 * Material leaves all insets to the panes, so without this each pane would also pad its inner edge.
 */
@Composable
public fun <T : Any> rememberPaneInsetsDecorator(): NavEntryDecorator<T> = remember {
    NavEntryDecorator { entry -> PaneInsets(entry.metadata[PANE] as Pane?) { entry.Content() } }
}

private const val PANE = "app.taktfahrplan.pane"

private enum class Pane(val innerSide: WindowInsetsSides) {
    List(WindowInsetsSides.End),
    Detail(WindowInsetsSides.Start),
}

@Composable
private fun PaneInsets(pane: Pane?, content: @Composable () -> Unit) {
    val consumed = if (pane != null && showsTwoPanes()) {
        WindowInsets.safeDrawing.only(pane.innerSide)
    } else {
        WindowInsets()
    }
    // The box is always there, so that the content keeps its state when the window changes its width.
    Box(Modifier.consumeWindowInsets(consumed), propagateMinConstraints = true) { content() }
}

/** Whether a [listPane] and its [detailPane] are both on screen. To be read within one of them. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
@Composable
public fun showsTwoPanes(): Boolean {
    val panes = LocalListDetailSceneScope.current?.scaffoldTransitionScope?.scaffoldStateTransition?.targetState
        ?: return false
    return panes[ListDetailPaneScaffoldRole.List] == PaneAdaptedValue.Expanded &&
        panes[ListDetailPaneScaffoldRole.Detail] == PaneAdaptedValue.Expanded
}
