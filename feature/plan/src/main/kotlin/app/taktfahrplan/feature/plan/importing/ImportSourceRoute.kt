package app.taktfahrplan.feature.plan.importing

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.model.SharedSessions

/** JSON and text as file managers know them, and what they call a file they do not know. */
private val FileTypes = arrayOf("application/json", "text/*", "application/octet-stream")

/** Where the visitor hands over favourites. [onShared] is called with the sessions found in them. */
@Composable
fun ImportSourceRoute(
    viewModel: ImportSourceViewModel,
    onShared: (SharedSessions) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val found = uiState.found
    val currentOnShared by rememberUpdatedState(onShared)
    LaunchedEffect(found) {
        if (found != null) {
            viewModel.onOpened()
            currentOnShared(found)
        }
    }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(OpenDocument()) { uri -> uri?.let(viewModel::onFile) }
    ImportSourceScreen(
        problem = uiState.problem,
        onChooseFile = dropUnlessResumed {
            try {
                picker.launch(FileTypes)
            } catch (_: ActivityNotFoundException) {
                viewModel.onNoPicker()
            }
        },
        // The system tells the visitor that the clipboard was read, so only their tap does.
        onPaste = { viewModel.onPasted(context.clipboardText()) },
        onBack = dropUnlessResumed(block = onBack),
        modifier = modifier,
    )
}

/** Only a text that is there as such. A file or an address behind the clipboard stays closed. */
private fun Context.clipboardText(): String? = try {
    getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
} catch (_: RuntimeException) {
    null
}
