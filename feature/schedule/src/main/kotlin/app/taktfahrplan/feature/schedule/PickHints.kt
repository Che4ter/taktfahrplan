package app.taktfahrplan.feature.schedule

import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

/** Puts [hint] into words and calls [onShown] when it was there long enough. */
@Composable
internal fun HintMessage(hint: PickHint, hostState: SnackbarHostState, onShown: (PickHint) -> Unit) {
    val text = stringResource(
        when (hint) {
            PickHint.Swipe -> R.string.hint_swipe
            PickHint.LongPress -> R.string.hint_long_press
        },
    )
    val currentOnShown by rememberUpdatedState(onShown)
    LaunchedEffect(hint) {
        hostState.showSnackbar(text, duration = SnackbarDuration.Long)
        currentOnShown(hint)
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
