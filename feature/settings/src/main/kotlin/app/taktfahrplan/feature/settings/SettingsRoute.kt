package app.taktfahrplan.feature.settings

import android.content.Context
import android.content.pm.PackageManager.PackageInfoFlags
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun SettingsRoute(viewModel: SettingsViewModel, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) { context.versionName() }
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    SettingsScreen(
        uiState = uiState,
        version = version,
        onChooseLanguage = viewModel::chooseLanguage,
        onSetColorMode = viewModel::setColorMode,
        onSetAppearance = viewModel::setAppearance,
        onSetReminders = viewModel::setReminders,
        onOpenNotificationPage = viewModel::openNotificationPage,
        onSaveFailedShown = viewModel::onSaveFailedShown,
        onBack = onBack,
        modifier = modifier,
    )
}

/** The version the build gave the installed app. */
private fun Context.versionName(): String =
    packageManager.getPackageInfo(packageName, PackageInfoFlags.of(0)).versionName.orEmpty()
