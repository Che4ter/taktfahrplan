package app.taktfahrplan.core.ui

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The state of a [ContentSheet] that can be closed from within. */
@OptIn(ExperimentalMaterial3Api::class) // reason: the only modal sheet of Material 3
public class ClosableSheet internal constructor(
    internal val state: SheetState,
    private val scope: CoroutineScope,
    /** Whether it was on its way out before the screen was restored. Material would open it again. */
    internal val isGone: Boolean = false,
) {
    private var isClosing = false

    internal val isLeaving get() = isGone || isClosing || state.targetValue == SheetValue.Hidden

    /**
     * Slides the sheet out and calls [then], which has to remove it. That happens once, also if somebody holds on to the
     * sheet or it is gone before its time, because a choice must not get lost. Everything after the first call is ignored.
     */
    public fun close(then: () -> Unit) {
        if (isClosing) return
        isClosing = true
        scope.launch { state.hide() }.invokeOnCompletion { then() }
    }
}

/** With [stopsHalfway] the sheet opens in part first if it is high. */
@OptIn(ExperimentalMaterial3Api::class) // reason: the only modal sheet of Material 3
@Composable
public fun rememberClosableSheet(stopsHalfway: Boolean = false): ClosableSheet {
    val values = if (stopsHalfway) SheetValue.entries.toSet() else setOf(SheetValue.Hidden, SheetValue.Expanded)
    val state = rememberBottomSheetState(SheetValue.Hidden, enabledValues = values)
    val scope = rememberCoroutineScope()
    val saver = Saver<ClosableSheet, Boolean>({ it.isLeaving }, { ClosableSheet(state, scope, isGone = it) })
    return rememberSaveable(state, scope, saver = saver) { ClosableSheet(state, scope) }
}

/** A sheet over the screen, which looks the same everywhere. Starts with a [SheetTitle]. [onClosed] has to remove it. */
@OptIn(ExperimentalMaterial3Api::class) // reason: the only modal sheet of Material 3
@Composable
public fun ContentSheet(sheet: ClosableSheet, onClosed: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    if (sheet.isGone) {
        LaunchedEffect(sheet) { onClosed() }
    } else {
        ModalBottomSheet(onClosed, sheetState = sheet.state, containerColor = MaterialTheme.colorScheme.surface, content = content)
    }
}

/** What a [ContentSheet] is about, above its content and in line with it. */
@Composable
public fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}
