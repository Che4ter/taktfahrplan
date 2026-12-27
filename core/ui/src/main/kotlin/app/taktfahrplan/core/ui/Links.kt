package app.taktfahrplan.core.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.stringResource

/** Opens links as usual, and says so in [snackbars] if the device has no app for them. */
@Composable
public fun rememberReportingUriHandler(snackbars: SnackbarHostState): UriHandler {
    val original = LocalUriHandler.current
    val message = stringResource(R.string.no_app_for_link)
    var isFailed by remember { mutableStateOf(false) }
    if (isFailed) {
        LaunchedEffect(snackbars, message) {
            snackbars.showSnackbar(message)
            isFailed = false
        }
    }
    return remember(original) {
        object : UriHandler {
            override fun openUri(uri: String) = try {
                original.openUri(uri)
            } catch (_: IllegalArgumentException) {
                isFailed = true
            }
        }
    }
}
