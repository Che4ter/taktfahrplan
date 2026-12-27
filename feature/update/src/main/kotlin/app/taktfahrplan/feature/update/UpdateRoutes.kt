package app.taktfahrplan.feature.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import app.taktfahrplan.core.update.UpdateState
import app.taktfahrplan.core.update.UpdateStep

private const val SHORT_NOTES_LINES = 2

/**
 * The frame of the app. It shows a new version in a row below the [content] while the visitor is [atStart], and never
 * over it. Whatever screen is open, it asks Android's questions during an installation.
 */
@Composable
fun UpdateFrame(
    viewModel: UpdateViewModel,
    atStart: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updates = (uiState as? UpdateUiState.Content)?.updates
    val step = updates?.step
    LifecycleResumeEffect(viewModel) {
        viewModel.onReturnToApp()
        onPauseOrDispose {}
    }
    if (step is UpdateStep.Confirm && !step.isOpened) {
        val context = LocalContext.current
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(step.intent) {
            // From the background Android would not show it.
            lifecycle.withResumed { viewModel.onSystemScreenOpened(context.open(step.intent)) }
        }
    }
    UpdateFrame(updates?.takeIf { atStart }, actionsOf(viewModel, step), viewModel::hide, modifier, content)
}

@OptIn(ExperimentalLayoutApi::class) // reason: the only API that tells whether the keyboard is open
@Composable
internal fun UpdateFrame(
    updates: UpdateState?,
    actions: UpdateActions,
    onHide: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val offer = updates?.offer?.takeIf { !it.isHidden || updates.step != UpdateStep.Idle }
    val isVisible = offer != null && !WindowInsets.isImeVisible
    val bottom = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
    Column(modifier) {
        // The row takes the inset at the bottom while it is there.
        Box(Modifier.weight(1f).consumeWindowInsets(if (isVisible) bottom else WindowInsets()), propagateMinConstraints = true) {
            content()
        }
        if (isVisible) {
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                UpdateNotice(
                    offer = offer,
                    step = updates.step,
                    actions = actions,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                    onHide = onHide,
                    maxNotesLines = SHORT_NOTES_LINES,
                )
            }
        }
    }
}

/** The part of the settings about updates, without its title. */
@Composable
fun UpdateSettings(viewModel: UpdateViewModel, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updates = (uiState as? UpdateUiState.Content)?.updates ?: return
    UpdateSettings(updates, viewModel::setEnabled, actionsOf(viewModel, updates.step), modifier)
}

@Composable
internal fun UpdateSettings(
    updates: UpdateState,
    onSetEnabled: (Boolean) -> Unit,
    actions: UpdateActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SearchSwitch(updates.enabled, onSetEnabled)
        updates.offer?.let {
            UpdateNotice(it, updates.step, actions, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

/** The whole row is the target, so the switch itself takes no clicks. */
@Composable
private fun SearchSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.update_search), style = MaterialTheme.typography.bodyLarge)
            Text(
                text = stringResource(R.string.update_search_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
private fun actionsOf(viewModel: UpdateViewModel, step: UpdateStep?): UpdateActions {
    val context = LocalContext.current
    return UpdateActions(
        onUpdate = viewModel::update,
        onCancel = viewModel::cancel,
        onOpenPermission = {
            // The name of the package leads to the page of this app instead of the list of all.
            val page = Uri.fromParts("package", context.packageName, null)
            viewModel.onSystemScreenOpened(context.open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, page)))
        },
        onOpenConfirmation = {
            if (step is UpdateStep.Confirm) viewModel.onSystemScreenOpened(context.open(step.intent))
        },
    )
}

private fun Context.open(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
}
