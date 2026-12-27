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

/**
 * Without [updates], which is a section of its own, and [downloadPage] something else updates the app.
 * Without [onAddWidget] the launcher takes no widget from an app.
 */
@Composable
fun SettingsRoute(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenLicenses: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    updates: (@Composable () -> Unit)? = null,
    downloadPage: String? = null,
    onAddWidget: (() -> Unit)? = null,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val version = remember(context) { context.versionName() }
    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose {}
    }
    SettingsScreen(
        uiState = uiState,
        about = About(version, downloadPage, onOpenLicenses),
        onChooseLanguage = viewModel::chooseLanguage,
        onSetColorMode = viewModel::setColorMode,
        onSetAppearance = viewModel::setAppearance,
        onSetReminders = viewModel::setReminders,
        onOpenNotificationPage = viewModel::openNotificationPage,
        onOpenLinkSettings = viewModel::openLinkSettings,
        onSaveFailedShown = viewModel::onSaveFailedShown,
        onBack = onBack,
        onImport = onImport,
        modifier = modifier,
        updates = updates,
        onAddWidget = onAddWidget,
    )
}

/** The version the build gave the installed app. */
private fun Context.versionName(): String =
    packageManager.getPackageInfo(packageName, PackageInfoFlags.of(0)).versionName.orEmpty()
