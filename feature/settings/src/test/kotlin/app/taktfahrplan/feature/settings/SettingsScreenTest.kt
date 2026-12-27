package app.taktfahrplan.feature.settings

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onParent
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.notifications.NotificationPage
import app.taktfahrplan.core.notifications.NotificationState
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityCheckOptions
import com.github.takahirom.roborazzi.RoborazziATFAccessibilityChecker.CheckLevel
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.checkRoboAccessibility
import java.net.URI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class SettingsScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private var openedLicenses = 0
    private val about = About("1.2.3", "https://example.org/releases", onOpenLicenses = { openedLicenses++ })
    private val content = SettingsUiState.Content(
        language = AppLanguage.System,
        colorMode = ColorMode.Kind,
        appearance = Appearance.System,
        reminders = true,
        notifications = NotificationState(allowed = true, liveUpdates = true),
        linkOpener = LinkOpener.Other,
    )

    @Test
    fun settingsScreen_light() = capture()

    @Test
    @Config(qualifiers = "+de-night")
    fun settingsScreen_germanDark() = capture()

    @Test
    @Config(qualifiers = "de-w360dp-h2400dp-420dpi", fontScale = 2f)
    fun settingsScreen_germanFontScale200() = capture()

    @Test
    @Config(qualifiers = "w1000dp-h700dp-240dpi")
    fun settingsScreen_expanded() = capture()

    @Test
    fun settingsScreen_notificationsForbidden() =
        capture(content.copy(notifications = NotificationState(allowed = false, liveUpdates = false)))

    @Test
    fun settingsScreen_choices_areRadioButtonsOfAtLeast48dp() {
        show(content.copy(language = AppLanguage.German, colorMode = ColorMode.Track))

        choice("By kind").assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        choice("By track").assertIsSelected().assertHeightIsAtLeast(48.dp)
        openLanguages()
        listOf("English", "Español", "Français", "Italiano", "Nederlands", "Polski").forEach {
            choice(it).performScrollTo().assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        }
        choice("Deutsch", beside = "English").performScrollTo().assertIsSelected().assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun settingsScreen_tap_choosesLanguageAndColors() {
        val languages = mutableListOf<AppLanguage>()
        val colorModes = mutableListOf<ColorMode>()
        show(content, onChooseLanguage = languages::add, onSetColorMode = colorModes::add)

        listOf("Deutsch", "Polski", "System default").forEach {
            openLanguages()
            choice(it, beside = "English").performScrollTo().performClick()
            composeRule.onNode(isDialog()).assertDoesNotExist()
        }
        choice("By track").performScrollTo().performClick()

        assertEquals(listOf(AppLanguage.German, AppLanguage.Polish, AppLanguage.System), languages)
        assertEquals(listOf(ColorMode.Track), colorModes)
    }

    @Test
    fun settingsScreen_appearance_isAGroupOfRadioButtonsWithOneSelected() {
        show(content.copy(appearance = Appearance.Dark))

        composeRule.onNode(hasText("Appearance") and isHeading()).assertIsDisplayed()
        listOf(choice("System default", beside = "Light"), choice("Light")).forEach {
            it.assertIsNotSelected().assertHeightIsAtLeast(48.dp)
        }
        choice("Dark").assertIsSelected().assertHeightIsAtLeast(48.dp)
        // Without the group a screen reader cannot say which of how many it is.
        choice("Dark").onParent().assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
    }

    @Test
    fun settingsScreen_tap_choosesTheAppearance() {
        val chosen = mutableListOf<Appearance>()
        show(content, onSetAppearance = chosen::add)

        listOf("Dark" to "Light", "Light" to "Dark", "System default" to "Dark")
            .forEach { (name, beside) -> choice(name, beside).performScrollTo().performClick() }

        assertEquals(listOf(Appearance.Dark, Appearance.Light, Appearance.System), chosen)
    }

    @Test
    fun settingsScreen_reminders_isASwitchOfAtLeast48dp() {
        val reminders = mutableListOf<Boolean>()
        show(content, onSetReminders = reminders::add)

        composeRule.onNodeWithText("Remind me to leave").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
            .assertIsOn()
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(listOf(false), reminders)
    }

    @Test
    fun settingsScreen_notificationRows_leadToTheSystem() {
        val pages = mutableListOf<NotificationPage>()
        show(content, onOpenNotificationPage = pages::add)

        composeRule.onNodeWithText("Sound and display").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        composeRule.onNodeWithText("Live Updates").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(listOf(NotificationPage.Reminders, NotificationPage.LiveUpdates), pages)
        composeRule.onNodeWithText("Notifications are off").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_notificationsForbidden_saysSoAndLeadsToTheSystem() {
        val pages = mutableListOf<NotificationPage>()
        show(
            content.copy(notifications = NotificationState(allowed = false, liveUpdates = true)),
            onOpenNotificationPage = pages::add,
        )

        composeRule.onNodeWithText("Notifications are off").performScrollTo().performClick()

        assertEquals(listOf(NotificationPage.App), pages)
        composeRule.onNodeWithText("Sound and display").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_androidWithoutLiveUpdates_doesNotMentionThem() {
        show(content.copy(notifications = NotificationState(allowed = true, liveUpdates = null)))

        composeRule.onNodeWithText("Sound and display").assertExists()
        composeRule.onNodeWithText("Live Updates").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "+de")
    fun settingsScreen_onlyRemindersOff_saysSoAndLeadsToThem() {
        val pages = mutableListOf<NotificationPage>()
        show(
            content.copy(notifications = NotificationState(allowed = false, liveUpdates = true, onlyRemindersOff = true)),
            onOpenNotificationPage = pages::add,
        )

        composeRule.onNodeWithText("Erinnerungen sind aus").performScrollTo().performClick()

        assertEquals(listOf(NotificationPage.Reminders), pages)
        composeRule.onNodeWithText("Benachrichtigungen sind aus").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_remindersOff_hidesTheirSettings() {
        show(content.copy(reminders = false, notifications = NotificationState(allowed = false, liveUpdates = true)))

        composeRule.onNodeWithText("Remind me to leave").assertIsOff()
        listOf("Notifications are off", "Sound and display", "Live Updates").forEach {
            composeRule.onNodeWithText(it).assertDoesNotExist()
        }
    }

    @Test
    fun settingsScreen_about_namesVersionAndSaysItIsUnofficial() {
        show(content)

        composeRule.onNodeWithText("Taktfahrplan - 40C3, version 1.2.3").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Unofficial app for 40C3, not made by the CCC.").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsScreen_links_openTheirPages() {
        val opened = mutableListOf<String>()
        show(content, uriHandler = opened::add)

        listOf(
            "Download page and all versions",
            "Schedule from fahrplan.events.ccc.de",
            "Streams and recordings from media.ccc.de",
            "Walking routes and rooms with data from c3nav",
            "Licences of the libraries",
        ).forEach { composeRule.onNodeWithText(it).performScrollTo().assertHeightIsAtLeast(48.dp).performClick() }

        assertEquals("https://example.org/releases", opened.first())
        assertEquals(listOf("fahrplan.events.ccc.de", "media.ccc.de", "40c3.c3nav.de"), opened.drop(1).map { URI(it).host })
        assertEquals(1, openedLicenses)
    }

    @Test
    fun settingsScreen_noBrowser_saysSo() {
        show(content, uriHandler = { throw IllegalArgumentException("No app for $it") })

        composeRule.onNodeWithText("Schedule from fahrplan.events.ccc.de").performScrollTo().performClick()

        composeRule.onNodeWithText("No app can open this link").assertIsDisplayed()
    }

    @Test
    fun settingsScreen_store_namesNoDownloadPageAndNoUpdates() {
        show(content, about = About("1.2.3", downloadPage = null, onOpenLicenses = {}))

        composeRule.onNodeWithText("Download page and all versions").assertDoesNotExist()
        composeRule.onNodeWithText("Updates").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_widget_canBeAdded() {
        var added = 0
        show(content, onAddWidget = { added++ })

        composeRule.onNodeWithText("Add widget").performScrollTo()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        assertEquals(1, added)
    }

    @Test
    fun settingsScreen_eventLinks_sayWhereTheyOpenAndLeadToTheSettings() {
        var opened = 0
        var uiState by mutableStateOf(content.copy(linkOpener = LinkOpener.FahrplanApp))
        composeRule.setContent {
            TaktfahrplanTheme {
                SettingsScreen(uiState, about, {}, {}, {}, {}, {}, onOpenLinkSettings = { opened++ }, onSaveFailedShown = {}, onBack = {}, onImport = {})
            }
        }

        listOf(
            LinkOpener.FahrplanApp to "They open in the Fahrplan app",
            LinkOpener.Other to "They open in the browser",
            LinkOpener.ThisApp to "They open in this app",
        ).forEach { (opener, title) ->
            uiState = content.copy(linkOpener = opener)
            composeRule.onNodeWithText(title).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        }

        assertEquals(3, opened)
    }

    @Test
    fun settingsScreen_launcherWithoutWidgets_doesNotMentionThem() {
        show(content, onAddWidget = null)

        composeRule.onNodeWithText("Add widget").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_saveFailed_saysSoAndReportsBack() {
        var shown = 0
        var uiState by mutableStateOf(content)
        composeRule.setContent {
            TaktfahrplanTheme {
                SettingsScreen(uiState, about, {}, {}, {}, {}, {}, onOpenLinkSettings = {}, onSaveFailedShown = { shown++; uiState = content }, onBack = {}, onImport = {})
            }
        }
        composeRule.onNodeWithText("Could not be saved").assertDoesNotExist()

        uiState = content.copy(saveFailed = true)
        composeRule.onNodeWithText("Could not be saved").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(10_000)

        assertEquals(1, shown)
    }

    @Test
    fun settingsScreen_data_leadsToTheImport() {
        var imports = 0
        show(content, onImport = { imports++ })

        composeRule.onNodeWithText("Import events").performScrollTo().performClick()

        assertEquals(1, imports)
    }

    @Test
    fun settingsScreen_navi_opensTheApp() {
        val application = ApplicationProvider.getApplicationContext<Application>()
        val main = ComponentName("app.congressnavi", "app.congressnavi.MainActivity")
        shadowOf(application.packageManager).run {
            addActivityIfNotPresent(main)
            addIntentFilterForActivity(main, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) })
        }
        show(content)

        composeRule.onNodeWithText("Position from Congress Navi").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()

        assertEquals(main, shadowOf(application).nextStartedActivity.component)
        composeRule.onNodeWithText("Congress Navi is not installed").assertDoesNotExist()
    }

    @Test
    fun settingsScreen_withoutNavi_saysSoAndOffersIt() {
        show(content)

        composeRule.onNodeWithText("Position from Congress Navi").performScrollTo().performClick()

        composeRule.onNodeWithText("Congress Navi is not installed").assertIsDisplayed()
        composeRule.onNodeWithText("Download").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1000dp-h700dp-240dpi")
    fun settingsScreen_wideWindow_keepsLinesReadable() {
        show(content)

        composeRule.onNodeWithText("No account", substring = true).assertWidthIsAtMost(560.dp)
        choice("By kind").assertWidthIsAtMost(560.dp)
    }

    @Test
    fun settingsScreen_back_goesBack() {
        var back = 0
        show(content, onBack = { back++ })

        composeRule.onNodeWithContentDescription("Back").performClick()

        assertEquals(1, back)
    }

    private fun SemanticsNodeInteraction.assertWidthIsAtMost(width: Dp) = apply {
        val bounds = getUnclippedBoundsInRoot()
        assertTrue("Wider than $width: ${bounds.right - bounds.left}", bounds.right - bounds.left <= width)
    }

    /** The language and the appearance both have a system default, which needs the name of a choice [beside] it. */
    private fun openLanguages() {
        composeRule.onNodeWithText("App language").performClick()
    }

    private fun choice(text: String, beside: String? = null): SemanticsNodeInteraction {
        val name = hasText(text)
        return composeRule.onNode(if (beside == null) name else name and hasAnySibling(hasText(beside)))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }

    @OptIn(ExperimentalRoborazziApi::class) // reason: the only API for the accessibility check
    private fun capture(uiState: SettingsUiState = content) {
        show(uiState)
        composeRule.waitForIdle()
        composeRule.onRoot().captureRoboImage()
        composeRule.onRoot().checkRoboAccessibility(
            RoborazziATFAccessibilityCheckOptions(failureLevel = CheckLevel.Warning),
        )
    }

    private fun show(
        uiState: SettingsUiState,
        onChooseLanguage: (AppLanguage) -> Unit = {},
        onSetColorMode: (ColorMode) -> Unit = {},
        onSetAppearance: (Appearance) -> Unit = {},
        onSetReminders: (Boolean) -> Unit = {},
        onOpenNotificationPage: (NotificationPage) -> Unit = {},
        onBack: () -> Unit = {},
        onAddWidget: (() -> Unit)? = {},
        about: About = this.about,
        uriHandler: (String) -> Unit = {},
        onImport: () -> Unit = {},
    ) = composeRule.setContent {
        val handler = object : UriHandler {
            override fun openUri(uri: String) = uriHandler(uri)
        }
        CompositionLocalProvider(LocalUriHandler provides handler) {
            TaktfahrplanTheme {
                SettingsScreen(
                    uiState = uiState,
                    about = about,
                    onChooseLanguage = onChooseLanguage,
                    onSetColorMode = onSetColorMode,
                    onSetAppearance = onSetAppearance,
                    onSetReminders = onSetReminders,
                    onOpenNotificationPage = onOpenNotificationPage,
                    onOpenLinkSettings = {},
                    onSaveFailedShown = {},
                    onBack = onBack,
                    onImport = onImport,
                    onAddWidget = onAddWidget,
                )
            }
        }
    }
}
