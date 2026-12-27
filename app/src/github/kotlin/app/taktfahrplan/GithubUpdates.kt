package app.taktfahrplan

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import app.taktfahrplan.core.update.AppUpdates
import app.taktfahrplan.feature.update.UpdateFrame
import app.taktfahrplan.feature.update.UpdateSettings
import app.taktfahrplan.feature.update.UpdateViewModel
import kotlinx.coroutines.CoroutineScope

/** The app updates itself. */
internal fun updatesOf(context: Context, scope: CoroutineScope): Updates = GithubUpdates(AppUpdates(context, scope))

/** Wires [updates] to the screens. */
internal class GithubUpdates(private val updates: AppUpdates) : Updates {
    override val downloadPage: String = updates.downloadPage

    override val settings: @Composable () -> Unit = { UpdateSettings(updateViewModel()) }

    override fun onForeground() = updates.checkIfDue()

    @Composable
    override fun Frame(atStart: Boolean, content: @Composable () -> Unit) =
        UpdateFrame(updateViewModel(), atStart, content = content)

    @Composable
    private fun updateViewModel(): UpdateViewModel = viewModel(factory = UpdateViewModel.factory(updates))
}
