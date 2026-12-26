package app.taktfahrplan.core.designsystem

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.navigation3.scene.SceneStrategy
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND

private val ListWidthOnMedium = 300.dp

/**
 * Shows a [listPane] beside its [detailPane] from medium width, and one of them at a time below that.
 * Back removes one entry at every width.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
@Composable
public fun <T : Any> rememberListDetailStrategy(): SceneStrategy<T> {
    val windowInfo = currentWindowAdaptiveInfoV2()
    val directive = remember(windowInfo) {
        val material = calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(windowInfo)
        material.copy(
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
    return rememberListDetailSceneStrategy(
        directive = directive,
        backNavigationBehavior = BackNavigationBehavior.PopLatest,
    )
}

/** Metadata of an entry that lists things. Entries with the same [sceneKey] belong together. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
public fun listPane(sceneKey: Any, detailPlaceholder: @Composable () -> Unit): Map<String, Any> =
    ListDetailSceneStrategy.listPane(sceneKey) { detailPlaceholder() }

/** Metadata of an entry that shows one thing from the [listPane] with the same [sceneKey]. */
@OptIn(ExperimentalMaterial3AdaptiveApi::class) // reason: Material has no stable list-detail scene yet
public fun detailPane(sceneKey: Any): Map<String, Any> = ListDetailSceneStrategy.detailPane(sceneKey)
