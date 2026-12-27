package app.taktfahrplan.core.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicatorDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.MorphingShapes
import app.taktfahrplan.core.model.SyncError
import kotlinx.coroutines.delay

/** Most openings are ready before that, and an indicator that is gone at once would only flicker. */
private const val LOADING_DELAY_MILLIS = 200L

/**
 * Says that the schedule is loading, on a screen that has nothing else to show until then. It appears after a moment,
 * but has its size from the start.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // reason: the loading indicator has no stable API yet
@Composable
public fun ScheduleLoading(modifier: Modifier = Modifier) {
    var isVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MILLIS)
        isVisible = true
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (isVisible) {
            ScheduleRefreshing()
        } else {
            Spacer(Modifier.size(LoadingIndicatorDefaults.ContainerWidth, LoadingIndicatorDefaults.ContainerHeight))
        }
        Text(
            text = stringResource(R.string.first_start_loading),
            // The indicator says the same to a screen reader.
            modifier = Modifier.alpha(if (isVisible) 1f else 0f).clearAndSetSemantics {},
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** Says at once that the schedule is loading. It stands still if the system has its animations turned off. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // reason: the loading indicator has no stable API yet
@Composable
public fun ScheduleRefreshing(modifier: Modifier = Modifier) {
    val description = stringResource(R.string.first_start_loading)
    val described = modifier.clearAndSetSemantics { contentDescription = description }
    if (rememberCoroutineScope().coroutineContext[MotionDurationScale]?.scaleFactor == 0f) {
        ContainedLoadingIndicator(progress = { 0f }, described)
    } else {
        ContainedLoadingIndicator(described)
    }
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

/** Says the same as [FirstStartFailed] in one line, above what a screen has to show even without a schedule. */
@Composable
public fun FirstStartFailedLine(error: SyncError, isRetrying: Boolean, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    // The button moves below the reason if both are too long for one line.
    FlowRow(modifier.fillMaxWidth(), Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(reasonOf(error)),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onRetry, MorphingShapes.button(), enabled = !isRetrying) {
            Text(stringResource(if (isRetrying) R.string.first_start_loading else R.string.first_start_retry))
        }
    }
}

@StringRes
private fun reasonOf(error: SyncError): Int = when (error) {
    SyncError.Offline -> R.string.first_start_offline
    SyncError.Slow -> R.string.first_start_slow
    SyncError.Server -> R.string.first_start_server
    SyncError.Format -> R.string.first_start_format
    SyncError.Storage -> R.string.first_start_storage
}
