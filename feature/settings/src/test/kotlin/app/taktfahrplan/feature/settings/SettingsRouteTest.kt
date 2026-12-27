package app.taktfahrplan.feature.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.testing.FakeSettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SettingsRouteTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val system = FakeLanguageSettings()
    private val links = FakeEventLinks(LinkOpener.FahrplanApp)

    @Test
    fun settingsRoute_tap_asksTheSystemForTheLanguage() {
        showRoute()

        composeRule.onNodeWithText("Deutsch").performClick()

        composeRule.onNodeWithText("Deutsch").assertIsSelected()
        assertEquals(listOf(AppLanguage.German), system.chosen)
    }

    @Test
    fun settingsRoute_returnAfterChangeInSystemSettings_showsTheNewLanguage() {
        showRoute()
        composeRule.onNode(hasText("System default") and hasAnySibling(hasText("English"))).assertIsSelected()

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        system.language = AppLanguage.English
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.onNodeWithText("English").assertIsSelected()
    }

    @Test
    fun settingsRoute_returnFromTheLinksOfTheFahrplanApp_showsTheNextStep() {
        showRoute()
        composeRule.onNodeWithText("They open in the Fahrplan app").performScrollTo().performClick()
        assertEquals(listOf(LinkOpener.FahrplanApp), links.openedSettings)

        composeRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        links.opener = LinkOpener.Other
        composeRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

        composeRule.onNodeWithText("They open in the browser").performScrollTo().assertIsDisplayed().performClick()
        assertEquals(listOf(LinkOpener.FahrplanApp, LinkOpener.Other), links.openedSettings)
    }

    private fun showRoute() {
        val factory = SettingsViewModel.factory(FakeSettingsRepository(), system, FakeNotificationAccess(), links)
        val viewModel = ViewModelProvider.create(ViewModelStore(), factory)[SettingsViewModel::class]
        composeRule.setContent { TaktfahrplanTheme { SettingsRoute(viewModel, onBack = {}, onOpenLicenses = {}, onImport = {}) } }
    }
}
