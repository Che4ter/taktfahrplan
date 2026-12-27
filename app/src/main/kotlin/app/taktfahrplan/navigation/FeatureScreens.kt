package app.taktfahrplan.navigation

import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.taktfahrplan.AppContainer
import app.taktfahrplan.core.designsystem.showsTwoPanes
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.ImportSourceKey
import app.taktfahrplan.core.navigation.LicensesKey
import app.taktfahrplan.core.navigation.NowKey
import app.taktfahrplan.core.navigation.PlanKey
import app.taktfahrplan.core.navigation.ScheduleKey
import app.taktfahrplan.core.navigation.SettingsKey
import app.taktfahrplan.core.navigation.ShortlistKey
import app.taktfahrplan.core.navigation.TaktfahrplanKey
import app.taktfahrplan.feature.event.EventRoute
import app.taktfahrplan.feature.event.EventViewModel
import app.taktfahrplan.feature.now.NowRoute
import app.taktfahrplan.feature.now.NowViewModel
import app.taktfahrplan.feature.plan.PlanRoute
import app.taktfahrplan.feature.plan.PlanViewModel
import app.taktfahrplan.feature.plan.shortlist.ShortlistRoute
import app.taktfahrplan.feature.plan.shortlist.ShortlistViewModel
import app.taktfahrplan.feature.schedule.ScheduleRoute
import app.taktfahrplan.feature.schedule.ScheduleViewModel
import app.taktfahrplan.feature.settings.LicensesRoute
import app.taktfahrplan.feature.settings.LicensesViewModel
import app.taktfahrplan.feature.settings.SettingsRoute
import app.taktfahrplan.feature.settings.SettingsViewModel
import app.taktfahrplan.feature.settings.SystemEventLinks
import app.taktfahrplan.feature.settings.SystemLanguageSettings
import app.taktfahrplan.feature.settings.licenses

/** The screens of the features. They take what they need from the [container], and nothing below them knows it. */
internal fun EntryProviderScope<NavKey>.featureEntries(
    container: AppContainer,
    navigator: Navigator,
) {
    val onNavigate = navigator::navigate
    val onClose = navigator::close
    val onBack = navigator::goBack
    val data = container.data
    entry<NowKey> { key ->
        NowRoute(
            viewModel = viewModel<NowViewModel>(
                factory = NowViewModel.factory(
                    scheduleRepository = data.scheduleRepository,
                    planRepository = data.planRepository,
                    positionRepository = data.positionRepository,
                    settingsRepository = data.settingsRepository,
                    mediaRepository = data.mediaRepository,
                    planNews = data.planNews,
                    whatsNext = data.whatsNext,
                    clock = container.clock,
                ),
            ),
            onOpenSession = { onNavigate(key, EventKey(it)) },
            onOpenSettings = { onNavigate(key, SettingsKey) },
            onOpenSchedule = { onNavigate(key, ScheduleKey) },
            onOpenPlan = { onNavigate(key, PlanKey) },
            onOpenShortlist = { onNavigate(key, ShortlistKey(it)) },
        )
    }
    entry<ScheduleKey> { key ->
        ScheduleRoute(
            viewModel = viewModel<ScheduleViewModel>(
                factory = ScheduleViewModel.factory(
                    scheduleRepository = data.scheduleRepository,
                    planRepository = data.planRepository,
                    settingsRepository = data.settingsRepository,
                    planNews = data.planNews,
                    whatsNext = data.whatsNext,
                    clock = container.clock,
                ),
            ),
            onOpenSession = { onNavigate(key, EventKey(it)) },
            search = navigator.search,
            onSearchShown = navigator::onSearchShown,
        )
    }
    entry<PlanKey> { key ->
        PlanRoute(
            viewModel = viewModel<PlanViewModel>(
                factory = PlanViewModel.factory(
                    scheduleRepository = data.scheduleRepository,
                    planRepository = data.planRepository,
                    settingsRepository = data.settingsRepository,
                    mediaRepository = data.mediaRepository,
                    planNews = data.planNews,
                    whatsNext = data.whatsNext,
                    clock = container.clock,
                ),
            ),
            onOpenSession = { onNavigate(key, EventKey(it)) },
            onOpenShortlist = { onNavigate(key, ShortlistKey(it)) },
            onOpenSettings = { onNavigate(key, SettingsKey) },
            onImport = { onNavigate(key, ImportSourceKey) },
            otherMessages = { hostState, isCovered -> ImportedPicksMessage(container, hostState, isCovered) },
        )
    }
    entry<ShortlistKey> { key ->
        ShortlistRoute(
            viewModel = viewModel<ShortlistViewModel>(
                factory = ShortlistViewModel.factory(
                    day = key.day,
                    scheduleRepository = data.scheduleRepository,
                    planRepository = data.planRepository,
                    settingsRepository = data.settingsRepository,
                    clock = container.clock,
                ),
            ),
            onOpenSession = { onNavigate(key, EventKey(it)) },
            // An event can be open beside it, and going back would close only that.
            onBack = { onClose(key) },
            onOpenPlan = { navigator.openRoot(TopLevelDestination.Plan) },
        )
    }
    entry<EventKey> { key ->
        EventRoute(
            viewModel = viewModel<EventViewModel>(
                factory = EventViewModel.factory(
                    sessionId = key.sessionId,
                    scheduleRepository = data.scheduleRepository,
                    planRepository = data.planRepository,
                    settingsRepository = data.settingsRepository,
                    mediaRepository = data.mediaRepository,
                    planNews = data.planNews,
                    clock = container.clock,
                ),
            ),
            onOpenSession = { onNavigate(key, EventKey(it)) },
            // Beside its list there is nothing to go back to.
            onBack = if (showsTwoPanes()) null else onBack,
        )
    }
    entry<SettingsKey> { key ->
        val context = LocalContext.current.applicationContext
        SettingsRoute(
            viewModel = viewModel<SettingsViewModel>(
                factory = SettingsViewModel.factory(
                    settingsRepository = data.settingsRepository,
                    languageSettings = SystemLanguageSettings(context),
                    notificationAccess = container.notifications.access,
                    eventLinks = SystemEventLinks(context),
                ),
            ),
            onBack = onBack,
            onOpenLicenses = { onNavigate(key, LicensesKey) },
            onImport = { onNavigate(key, ImportSourceKey) },
            updates = container.updates.settings,
            downloadPage = container.updates.downloadPage,
            onAddWidget = remember(container) { container.widgets.pinRequest() },
        )
    }
    entry<LicensesKey> {
        val assets = LocalContext.current.applicationContext.assets
        LicensesRoute(viewModel<LicensesViewModel>(factory = LicensesViewModel.factory(assets::licenses)), onBack)
    }
}
