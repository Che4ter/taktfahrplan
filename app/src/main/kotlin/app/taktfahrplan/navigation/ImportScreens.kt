package app.taktfahrplan.navigation

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.taktfahrplan.AppContainer
import app.taktfahrplan.core.navigation.ImportKey
import app.taktfahrplan.core.navigation.ImportSourceKey
import app.taktfahrplan.feature.plan.importing.ImportRoute
import app.taktfahrplan.feature.plan.importing.ImportSourceRoute
import app.taktfahrplan.feature.plan.importing.ImportSourceViewModel
import app.taktfahrplan.feature.plan.importing.ImportViewModel
import app.taktfahrplan.feature.plan.importing.ImportedPicksRoute
import app.taktfahrplan.feature.plan.importing.ImportedPicksViewModel

/** The screens for sessions from another app. */
internal fun EntryProviderScope<NavKey>.importEntries(container: AppContainer, navigator: Navigator) {
    entry<ImportSourceKey> { key ->
        val context = LocalContext.current
        ImportSourceRoute(
            viewModel = viewModel<ImportSourceViewModel>(factory = ImportSourceViewModel.factory(context)),
            onShared = {
                // What was found takes the place of the page, so going back does not return to it.
                navigator.close(key)
                navigator.openImport(ImportKey(it))
            },
            onBack = navigator::goBack,
        )
    }
    // Saved with everything the entry remembers, and the key itself can be long.
    entry<ImportKey>(clazzContentKey = { "import ${it.hashCode()}" }) { key ->
        ImportRoute(
            viewModel = viewModel<ImportViewModel>(
                factory = ImportViewModel.factory(
                    shared = key.shared,
                    scheduleRepository = container.data.scheduleRepository,
                    planRepository = container.data.planRepository,
                    planImport = container.planImport,
                ),
            ),
            onBack = navigator::goBack,
            onImported = navigator::finishImport,
        )
    }
}

/** Reports the last import on the screen with this [hostState], once that is no longer covered. */
@Composable
internal fun ImportedPicksMessage(container: AppContainer, hostState: SnackbarHostState, isCovered: Boolean) {
    ImportedPicksRoute(
        viewModel = viewModel<ImportedPicksViewModel>(factory = ImportedPicksViewModel.factory(container.planImport)),
        hostState = hostState,
        isCovered = isCovered,
    )
}
