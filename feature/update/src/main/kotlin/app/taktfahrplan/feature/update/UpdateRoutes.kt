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
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import app.taktfahrplan.core.update.UpdateSearch
import app.taktfahrplan.core.update.UpdateState
import app.taktfahrplan.core.update.UpdateStep

/**
 * The frame of the app. It shows a new version in a row below the [content] while the visitor is [atStart], and never
 * over it. Elsewhere it stays quiet, even if an installation waits for an answer.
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
    if (atStart) OpenConfirmation(viewModel, step)
    UpdateFrame(updates?.takeIf { atStart }, actionsOf(viewModel, step), viewModel::hide, modifier, content)
}

/** Opens the question of Android once, but only where the visitor sees what it is about. */
@Composable
private fun OpenConfirmation(viewModel: UpdateViewModel, step: UpdateStep?) {
    if (step !is UpdateStep.Confirm || step.isOpened) return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(step.intent) {
        // From the background Android would not show it.
        lifecycle.withResumed { viewModel.onSystemScreenOpened(context.open(step.intent)) }
    }
}

/** Leaves at least half of the height to the rest of the app. */
private fun Modifier.atMostHalf() = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(maxHeight = constraints.maxHeight / 2))
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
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
            Surface(Modifier.atMostHalf(), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                UpdateNotice(
                    offer = offer,
                    step = updates.step,
                    actions = actions,
                    modifier = Modifier
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                    onHide = onHide,
                    isInFrame = true,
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
    OpenConfirmation(viewModel, updates.step)
    UpdateSettings(
        updates = updates,
        onSetEnabled = viewModel::setEnabled,
        onSetTestVersions = viewModel::setTestVersions,
        onSearch = viewModel::searchNow,
        actions = actionsOf(viewModel, updates.step),
        modifier = modifier,
    )
}

@Composable
internal fun UpdateSettings(
    updates: UpdateState,
    onSetEnabled: (Boolean) -> Unit,
    onSetTestVersions: (Boolean) -> Unit,
    onSearch: () -> Unit,
    actions: UpdateActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        SwitchRow(stringResource(R.string.update_search), stringResource(R.string.update_search_hint), updates.enabled, onSetEnabled)
        if (updates.enabled) {
            SwitchRow(
                title = stringResource(R.string.update_tests),
                hint = stringResource(R.string.update_tests_hint),
                checked = updates.testVersions,
                onChange = onSetTestVersions,
            )
        }
        // Another version must not come in between.
        if (updates.enabled && updates.step == UpdateStep.Idle) SearchNow(updates.search, onSearch)
        updates.offer?.let {
            UpdateNotice(it, updates.step, actions, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
}

@Composable
private fun SearchNow(search: UpdateSearch, onSearch: () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        val isSearching = search == UpdateSearch.Searching
        FilledTonalButton(onSearch, enabled = !isSearching, shape = MaterialTheme.shapes.medium) {
            Text(stringResource(if (isSearching) R.string.update_searching else R.string.update_search_now))
        }
        val result = when (search) {
            UpdateSearch.UpToDate -> R.string.update_up_to_date
            UpdateSearch.Failed -> R.string.update_search_failed
            UpdateSearch.TestsFailed -> R.string.update_tests_failed
            UpdateSearch.None, UpdateSearch.Searching -> return@Column
        }
        Text(
            text = stringResource(result),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** The whole row is the target, so the switch itself takes no clicks. */
@Composable
private fun SwitchRow(title: String, hint: String, checked: Boolean, onChange: (Boolean) -> Unit) {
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
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = hint,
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
        onInstall = viewModel::install,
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
