package app.taktfahrplan.core.designsystem

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneState
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope

private const val SHEET = "app.taktfahrplan.sheet"

/** Metadata of an entry that slides over the screen it was opened from, as long as there is no room for two panes. */
public fun sheet(): Map<String, Any> = mapOf(SHEET to true)

/**
 * Shows entries marked as [sheet] in one sheet over the entry below them. It has to come before the strategies for
 * whole screens, and the display needs [ProvideOpenSheets] around it.
 */
@Composable
public fun <T : Any> rememberSheetStrategy(): SceneStrategy<T> {
    val hasOnePane = paneDirective(currentWindowAdaptiveInfoV2()).maxHorizontalPartitions == 1
    return remember(hasOnePane) { if (hasOnePane) SheetStrategy() else SceneStrategy { null } }
}

/** Tells the sheets which of them [sceneState] has open, and with which entries. */
@Composable
public fun ProvideOpenSheets(sceneState: SceneState<*>, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSceneState provides sceneState, content = content)
}

/**
 * The display keeps the first scene with a key for as long as that key is open. A sheet that goes on to another entry
 * finds its current self here.
 */
private val LocalSceneState = compositionLocalOf<SceneState<*>?>(referentialEqualityPolicy()) { null }

private class SheetStrategy<T : Any> : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val inSheet = entries.takeLastWhile { SHEET in it.metadata }
        val below = entries.dropLast(inSheet.size)
        if (inSheet.isEmpty() || below.isEmpty()) return null
        return SheetScene(
            key = "sheet over ${below.last().contentKey}",
            entries = inSheet,
            previousEntries = entries.dropLast(1),
            overlaidEntries = below,
            onBack = onBack,
        )
    }
}

/** All [entries] share the sheet. The last one is in view, and back returns to the one before. */
private class SheetScene<T : Any>(
    override val key: Any,
    override val entries: List<NavEntry<T>>,
    override val previousEntries: List<NavEntry<T>>,
    override val overlaidEntries: List<NavEntry<T>>,
    private val onBack: () -> Unit,
) : OverlayScene<T> {
    /** Set by the scene on screen, whose [onRemove] is the one that is called. */
    private var sheet: Sheet? = null

    override val content: @Composable () -> Unit = {
        val open = LocalSceneState.current?.overlayScenes?.find { it.key == key } as SheetScene<*>?
        val wasOpen = remember { open != null }
        if (wasOpen) {
            // Not the scene itself, because its equality hides from the lambdas below that the entries have changed.
            val pages = rememberLastKnown(open?.entries) ?: entries
            ModalSheet(
                sheet = rememberSheet().also { sheet = it },
                isOpen = open != null,
                pages = pages.map { it.contentKey },
                onBack = onBack,
                onClose = { repeat(pages.size) { onBack() } },
            ) { page ->
                rememberLastKnown(pages.find { it.contentKey == page })?.Content()
            }
        } else {
            // The gesture back from another destination previews what it leads to. The sheet follows once it is there.
            overlaidEntries.last().Content()
        }
    }

    override suspend fun onRemove() {
        sheet?.slideOut()
    }

    // The sheet stays the same one while its entries change.
    override fun equals(other: Any?): Boolean = other is SheetScene<*> && key == other.key

    override fun hashCode(): Int = key.hashCode()
}

/** Keeps what leaves the back stack until it has left the screen. */
@Composable
private fun <V : Any> rememberLastKnown(value: V?): V? {
    val last = remember { LastKnown(value) }
    if (value != null) last.value = value
    return last.value
}

private class LastKnown<V>(var value: V?)
