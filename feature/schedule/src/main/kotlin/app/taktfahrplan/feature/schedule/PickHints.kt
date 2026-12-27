package app.taktfahrplan.feature.schedule

import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.ui.HINT_SEEN_MILLIS
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Puts [hint] into words and calls [onSeen] after a moment. The message stays longer than that, even if [hint] is gone by
 * then, but gives way as soon as it no longer [canShow].
 */
@Composable
internal fun HintLine(hint: PickHint?, canShow: Boolean, hostState: SnackbarHostState, onSeen: () -> Unit) {
    var shown by remember { mutableStateOf<PickHint?>(null) }
    LaunchedEffect(hint, canShow) {
        if (!canShow) shown = null else if (hint != null) shown = hint
    }
    val text = stringResource(
        when (shown ?: return) {
            PickHint.Swipe -> R.string.hint_swipe
            PickHint.LongPress -> R.string.hint_long_press
        },
    )
    val currentOnSeen by rememberUpdatedState(onSeen)
    LaunchedEffect(text) {
        launch {
            delay(HINT_SEEN_MILLIS)
            currentOnSeen()
        }
        hostState.showSnackbar(text, duration = SnackbarDuration.Long)
        shown = null
    }
}

/** A screen reader has the same choices as named actions, and its gestures are others. */
@Composable
internal fun isScreenReaderOn(): Boolean =
    LocalContext.current.getSystemService(AccessibilityManager::class.java).isTouchExplorationEnabled

/** Whether the visitor has not turned off the animations of the device. */
@Composable
internal fun areAnimationsOn(): Boolean =
    Settings.Global.getFloat(LocalContext.current.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
