package app.taktfahrplan.core.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The state of a modal sheet that can be closed from within. */
@OptIn(ExperimentalMaterial3Api::class) // reason: the only modal sheet of Material 3
public class ClosableSheet internal constructor(public val state: SheetState, private val scope: CoroutineScope) {
    private var isClosing = false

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
    return remember(state, scope) { ClosableSheet(state, scope) }
}
