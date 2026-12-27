package app.taktfahrplan.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.SyncError

/** Says that the schedule is loading, on a screen that has nothing else to show until then. */
@Composable
public fun ScheduleLoading(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.first_start_loading)
    CircularProgressIndicator(modifier.semantics { contentDescription = description })
}

/**
 * Says why there has never been a schedule on this device and offers to try again. The [hint] below the reason tells
 * what the schedule is good for. It does not scroll by itself, because it can be part of a list.
 */
@Composable
public fun FirstStartFailed(
    error: SyncError,
    isRetrying: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String = stringResource(R.string.first_start_hint),
    spacing: Dp = 12.dp,
) {
    Column(
        modifier = modifier.padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(reasonOf(error)), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        Button(onRetry, enabled = !isRetrying, shape = MaterialTheme.shapes.medium) {
            Text(stringResource(if (isRetrying) R.string.first_start_loading else R.string.first_start_retry))
        }
    }
}

@StringRes
private fun reasonOf(error: SyncError): Int = when (error) {
    SyncError.Offline -> R.string.first_start_offline
    SyncError.Server -> R.string.first_start_server
    SyncError.Format -> R.string.first_start_format
    SyncError.Storage -> R.string.first_start_storage
}
