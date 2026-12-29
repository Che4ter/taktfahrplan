package app.taktfahrplan.feature.update

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.update.Offer
import app.taktfahrplan.core.update.UpdateFailure
import app.taktfahrplan.core.update.UpdateStep

private const val SHORT_NOTES_LINES = 2

/** What the visitor can do about a new version. */
internal class UpdateActions(
    val onUpdate: (allowMetered: Boolean) -> Unit,
    val onInstall: () -> Unit,
    val onCancel: () -> Unit,
    val onOpenPermission: () -> Unit,
    val onOpenConfirmation: () -> Unit,
)

/**
 * A new version and how far its installation is. With [onHide] the visitor can put it off. [isInFrame] keeps the notes
 * short and scrolls the text if there is too little room, but never the buttons.
 */
@Composable
internal fun UpdateNotice(
    offer: Offer,
    step: UpdateStep,
    actions: UpdateActions,
    modifier: Modifier = Modifier,
    onHide: (() -> Unit)? = null,
    isInFrame: Boolean = false,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val textModifier = if (isInFrame) Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()) else Modifier
        Column(textModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) { Texts(offer, step, isInFrame) }
        Buttons(step, actions, onHide)
    }
}

@Composable
private fun Texts(offer: Offer, step: UpdateStep, isShort: Boolean) {
    Text(
        text = stringResource(if (offer.isTest) R.string.update_test_available else R.string.update_available, offer.versionName),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
    )
    if (step == UpdateStep.Idle) {
        Notes(offer, maxLines = if (isShort) SHORT_NOTES_LINES else Int.MAX_VALUE)
    } else {
        Text(
            text = textOf(step, offer),
            // Each percent read aloud would leave no room for anything else.
            modifier = if (step is UpdateStep.Downloading) {
                Modifier
            } else {
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            },
            color = if (step is UpdateStep.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    Progress(step, offer.size)
}

@Composable
private fun Notes(offer: Offer, maxLines: Int) {
    val notes = offer.notes.resolve(LocalConfiguration.current.locales[0].language) ?: return
    Text(
        text = AnnotatedString(notes).inLanguage(if (notes == offer.notes.de) "de" else "en"),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        overflow = TextOverflow.Ellipsis,
        maxLines = maxLines,
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun Progress(step: UpdateStep, size: Long) {
    val modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
    // Visible on each surface that the notice stands on.
    val trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    when (step) {
        is UpdateStep.Downloading ->
            LinearProgressIndicator({ step.received.toFloat() / size }, modifier, trackColor = trackColor)
        UpdateStep.Verifying, UpdateStep.Installing -> LinearProgressIndicator(modifier, trackColor = trackColor)
        else -> Unit
    }
}

@Composable
private fun Buttons(step: UpdateStep, actions: UpdateActions, onHide: (() -> Unit)?) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (step) {
            UpdateStep.Idle -> {
                Main(R.string.update_start) { actions.onUpdate(false) }
                if (onHide != null) Other(R.string.update_later, onHide)
            }
            UpdateStep.NeedsPermission -> {
                Main(R.string.update_open_settings, actions.onOpenPermission)
                Other(R.string.update_cancel, actions.onCancel)
            }
            UpdateStep.NeedsMeteredConsent -> {
                Main(R.string.update_load_anyway) { actions.onUpdate(true) }
                Other(R.string.update_cancel, actions.onCancel)
            }
            UpdateStep.Ready -> {
                Main(R.string.update_install, actions.onInstall)
                Other(R.string.update_cancel, actions.onCancel)
            }
            is UpdateStep.Downloading -> OutlinedButton(actions.onCancel, shape = MaterialTheme.shapes.medium) {
                Text(stringResource(R.string.update_cancel))
            }
            is UpdateStep.Confirm -> {
                Main(R.string.update_continue, actions.onOpenConfirmation)
                Other(R.string.update_cancel, actions.onCancel)
            }
            is UpdateStep.Failed -> {
                Main(R.string.update_retry) { actions.onUpdate(false) }
                Other(R.string.update_close, actions.onCancel)
            }
            // Too short to stop, or no longer possible.
            UpdateStep.Verifying, UpdateStep.Installing -> Unit
        }
    }
}

@Composable
private fun Main(@StringRes text: Int, onClick: () -> Unit) {
    Button(onClick, shape = MaterialTheme.shapes.medium) { Text(stringResource(text)) }
}

@Composable
private fun Other(@StringRes text: Int, onClick: () -> Unit) {
    TextButton(onClick, shape = MaterialTheme.shapes.medium) { Text(stringResource(text)) }
}

@Composable
private fun textOf(step: UpdateStep, offer: Offer): String = when (step) {
    UpdateStep.Idle -> ""
    UpdateStep.NeedsPermission -> stringResource(R.string.update_needs_permission)
    UpdateStep.NeedsMeteredConsent -> stringResource(R.string.update_metered, sizeText(offer.size))
    is UpdateStep.Downloading -> stringResource(R.string.update_downloading, sizeText(step.received), sizeText(offer.size))
    UpdateStep.Verifying -> stringResource(R.string.update_verifying)
    UpdateStep.Ready -> stringResource(R.string.update_ready)
    is UpdateStep.Confirm -> stringResource(R.string.update_confirm)
    UpdateStep.Installing -> stringResource(R.string.update_installing)
    is UpdateStep.Failed -> stringResource(textOf(step.reason))
}

@StringRes
private fun textOf(failure: UpdateFailure): Int = when (failure) {
    UpdateFailure.Offline -> R.string.update_failed_offline
    UpdateFailure.Intercepted -> R.string.update_failed_intercepted
    UpdateFailure.Server -> R.string.update_failed_server
    UpdateFailure.Storage -> R.string.update_failed_storage
    UpdateFailure.Damaged -> R.string.update_failed_damaged
    UpdateFailure.Untrusted -> R.string.update_failed_untrusted
    UpdateFailure.Declined -> R.string.update_failed_declined
    UpdateFailure.Blocked -> R.string.update_failed_blocked
    UpdateFailure.Installation -> R.string.update_failed_installation
}

@Composable
private fun sizeText(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)
