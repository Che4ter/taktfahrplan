package app.taktfahrplan.feature.settings

import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Settings
import app.taktfahrplan.core.notifications.NotificationPage
import app.taktfahrplan.core.notifications.NotificationState
import app.taktfahrplan.core.testing.FakeSettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class) // reason: a main dispatcher for the view model
class SettingsViewModelTest {
    private val repository = FakeSettingsRepository()
    private val system = FakeLanguageSettings()
    private val notifications = FakeNotificationAccess()

    @Before
    fun setMainDispatcher() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun resetMainDispatcher() = Dispatchers.resetMain()

    @Test
    fun settingsViewModel_beforeTheFirstData_isLoading() {
        assertEquals(SettingsUiState.Loading, viewModel().uiState.value)
    }

    @Test
    fun settingsViewModel_changeLanguage_isPersisted() = runTest {
        val viewModel = collected()

        viewModel.chooseLanguage(AppLanguage.German)

        assertEquals(listOf(AppLanguage.German), system.chosen)
        assertEquals(AppLanguage.German, viewModel.content.language)
    }

    @Test
    fun settingsViewModel_systemKeepsItsLanguage_showsWhatTheSystemReports() = runTest {
        val refusing = FakeLanguageSettings(AppLanguage.English, refusing = true)
        val viewModel = collected(refusing)

        viewModel.chooseLanguage(AppLanguage.German)

        assertEquals(AppLanguage.English, viewModel.content.language)
    }

    @Test
    fun settingsViewModel_languageChangedOutside_isShownAfterRefresh() = runTest {
        val viewModel = collected()
        assertEquals(AppLanguage.System, viewModel.content.language)

        system.language = AppLanguage.English
        viewModel.refresh()

        assertEquals(AppLanguage.English, viewModel.content.language)
        assertEquals(emptyList<AppLanguage>(), system.chosen)
    }

    @Test
    fun settingsViewModel_changeColorMode_isPersisted() = runTest {
        val viewModel = collected()

        viewModel.setColorMode(ColorMode.Track)

        assertEquals(ColorMode.Track, repository.settings.first().colorMode)
        assertEquals(ColorMode.Track, viewModel.content.colorMode)
    }

    @Test
    fun settingsViewModel_colorModeChangedElsewhere_isShown() = runTest {
        val viewModel = collected()

        repository.update { it.copy(colorMode = ColorMode.Track) }

        assertEquals(ColorMode.Track, viewModel.content.colorMode)
    }

    @Test
    fun settingsViewModel_changeAppearance_isPersisted() = runTest {
        val viewModel = collected()
        assertEquals(Appearance.System, viewModel.content.appearance)

        viewModel.setAppearance(Appearance.Dark)

        assertEquals(Appearance.Dark, repository.settings.first().appearance)
        assertEquals(Appearance.Dark, viewModel.content.appearance)
    }

    @Test
    fun settingsViewModel_appearanceNotSaved_keepsTheOldOneAndSaysSo() = runTest {
        val viewModel = collected()
        repository.failing = true

        viewModel.setAppearance(Appearance.Light)

        assertEquals(Appearance.System, viewModel.content.appearance)
        assertEquals(true, viewModel.content.saveFailed)
    }

    @Test
    fun settingsViewModel_remindersOff_isPersisted() = runTest {
        val viewModel = collected()
        assertEquals(true, viewModel.content.reminders)

        viewModel.setReminders(false)

        assertEquals(Settings(reminders = false), repository.settings.first())
        assertEquals(false, viewModel.content.reminders)
    }

    @Test
    fun settingsViewModel_notificationsForbiddenOutside_isShownAfterRefresh() = runTest {
        val viewModel = collected()
        assertEquals(NotificationState(allowed = true, liveUpdates = true), viewModel.content.notifications)

        notifications.state = NotificationState(allowed = false, liveUpdates = false)
        viewModel.refresh()

        assertEquals(notifications.state, viewModel.content.notifications)
        assertEquals(true, viewModel.content.reminders)
    }

    @Test
    fun settingsViewModel_openNotificationPage_leadsToTheSystem() = runTest {
        collected().openNotificationPage(NotificationPage.Reminders)

        assertEquals(listOf(NotificationPage.Reminders), notifications.opened)
    }

    @Test
    fun settingsViewModel_failedWrite_keepsTheChoiceAndSaysSoOnce() = runTest {
        val viewModel = collected()
        repository.failing = true

        viewModel.setColorMode(ColorMode.Track)

        assertEquals(ColorMode.Kind, viewModel.content.colorMode)
        assertEquals(true, viewModel.content.saveFailed)
        assertEquals(Settings(), repository.settings.first())

        viewModel.onSaveFailedShown()

        assertEquals(false, viewModel.content.saveFailed)
    }

    private fun viewModel(languages: LanguageSettings = system) =
        SettingsViewModel(repository, languages, notifications, FakeEventLinks())

    private fun TestScope.collected(languages: LanguageSettings = system): SettingsViewModel {
        val viewModel = viewModel(languages)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.uiState.collect {} }
        return viewModel
    }

    private val SettingsViewModel.content
        get() = uiState.value as SettingsUiState.Content
}
