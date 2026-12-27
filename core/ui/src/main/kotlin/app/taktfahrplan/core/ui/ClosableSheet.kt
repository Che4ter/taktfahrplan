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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.taktfahrplan.core.designsystem.showsTwoPanes
import app.taktfahrplan.core.model.SessionId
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

/** The event the visitor has in front of them, on top of a screen or beside it. */
public val LocalOpenEvent: ProvidableCompositionLocal<SessionId?> = compositionLocalOf { null }

/**
 * A sheet over the screen, which looks the same everywhere. Starts with a [SheetTitle]. [onClosed] has to remove it.
 * If an event is open on top of the screen when it is restored, the sheet waits until that is closed.
 * It would cover an event that opens beside the screen, for example from a reminder, and so it closes then. With
 * [staysOverEvent] it does not, because somebody is typing.
 */
@OptIn(ExperimentalMaterial3Api::class) // reason: the only modal sheet of Material 3
@Composable
public fun ContentSheet(
    sheet: ClosableSheet,
    onClosed: () -> Unit,
    staysOverEvent: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val event = LocalOpenEvent.current?.value
    val eventBefore = rememberSaveable { mutableStateOf(event) }.value
    val coversEvent = !staysOverEvent && showsTwoPanes() && event != null && event != eventBefore
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    var hasOpened by remember(sheet) { mutableStateOf(false) }
    if (sheet.isGone || coversEvent) {
        LaunchedEffect(sheet) { onClosed() }
    } else if (hasOpened || lifecycle.isAtLeast(Lifecycle.State.RESUMED)) {
        SideEffect { hasOpened = true }
        LocalPickMessages.current?.let { messages ->
            DisposableEffect(messages) {
                messages.openSheets++
                onDispose { messages.openSheets-- }
            }
        }
        ModalBottomSheet(onClosed, sheetState = sheet.state, containerColor = MaterialTheme.colorScheme.surface, content = content)
    }
}

/**
 * Opens a session from within a sheet. It goes on top, so that back returns to the sheet. Beside a list the sheet would
 * cover it, and is closed first with [onClosed].
 */
@Composable
public fun openFromSheet(onClosed: () -> Unit, onOpenSession: (SessionId) -> Unit): (SessionId) -> Unit {
    val coversEvent = showsTwoPanes()
    return { id ->
        if (coversEvent) onClosed()
        onOpenSession(id)
    }
}

/** What a [ContentSheet] is about, above its content and in line with it. */
@Composable
public fun SheetTitle(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}
