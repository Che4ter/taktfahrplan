package app.taktfahrplan

import android.Manifest.permission.POST_NOTIFICATIONS
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.taktfahrplan.core.notifications.NotificationsContainer
import kotlinx.coroutines.launch

/** Asks once for the permission to show reminders, and says why before the system asks. */
@Composable
internal fun ReminderPermission(notifications: NotificationsContainer) {
    val request = notifications.permissionRequest
    val isDue by request.due.collectAsStateWithLifecycle(initialValue = false)
    val scope = rememberCoroutineScope()
    val launcher = rememberLauncherForActivityResult(RequestPermission()) {
        scope.launch {
            // Both can already have something to say. The reminders come first, because the news depend on them.
            notifications.reminders.reschedule()
            notifications.news.announce()
        }
    }
    if (isDue) {
        ReminderPermissionDialog(
            onAllow = {
                scope.launch { request.onAsked() }
                launcher.launch(POST_NOTIFICATIONS)
            },
            onDecline = { scope.launch { request.onAsked() } },
        )
    }
}

@Composable
internal fun ReminderPermissionDialog(onAllow: () -> Unit, onDecline: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDecline,
        confirmButton = { TextButton(onAllow) { Text(stringResource(R.string.reminder_permission_allow)) } },
        dismissButton = { TextButton(onDecline) { Text(stringResource(R.string.reminder_permission_decline)) } },
        title = { Text(stringResource(R.string.reminder_permission_title)) },
        text = { Text(stringResource(R.string.reminder_permission_reason)) },
        // It is asked only once, so a tap beside it by accident must not be the answer.
        properties = DialogProperties(dismissOnClickOutside = false),
    )
}
