package app.taktfahrplan.core.ui.share

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The picture of a session, as another app gets it. */
@RunWith(RobolectricTestRunner::class)
class ShareCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val short = talk.copy(title = "Lego", speakers = null, kind = SessionKind.Community, track = null)
    private val long = talk.copy(
        title = "Von der Donaudampfschifffahrtsgesellschaft zur Datenschutzgrundverordnung und wieder zurück, " +
            "eine sehr lange Geschichte über Bürokratie, Technik und Menschen, die beides einfach nicht mehr aushalten",
        speakers = "Ada Lovelace, Grace Brewster Murray Hopper, Hedwig Eva Maria Kiesler alias Hedy Lamarr",
        track = Track.Society,
        languages = listOf("de"),
    )

    private fun cardOf(session: SessionToShare, colorMode: ColorMode = ColorMode.Kind): ShareCard {
        lateinit var card: ShareCard
        composeRule.setContent { TaktfahrplanTheme { card = shareCard(session, colorMode) } }
        composeRule.waitForIdle()
        return card
    }

    private fun capture(session: SessionToShare, colorMode: ColorMode = ColorMode.Kind) =
        cardOf(session, colorMode).draw().asAndroidBitmap().captureRoboImage()

    @Test
    fun shareCard_light() = capture(talk)

    @Test
    @Config(qualifiers = "de-night")
    fun shareCard_dark() = capture(talk, ColorMode.Track)

    @Test
    @Config(qualifiers = "de")
    fun shareCard_shortTitle_light() = capture(short)

    @Test
    @Config(qualifiers = "night")
    fun shareCard_shortTitle_dark() = capture(short)

    @Test
    @Config(qualifiers = "de")
    fun shareCard_longTitleAndThreeSpeakers_light() = capture(long, ColorMode.Track)

    @Test
    @Config(qualifiers = "de-night")
    fun shareCard_longTitleAndThreeSpeakers_dark() = capture(long, ColorMode.Track)

    @Test
    fun shareCard_cancelled() = capture(talk.copy(cancelled = true))

    /** Neither the phone nor its text size change what others get to see. */
    @Test
    @Config(qualifiers = "w320dp-h480dp-ldpi", fontScale = 2f)
    fun shareCard_smallPhoneWithLargeText_isFourByFive() {
        val image = cardOf(talk).draw()

        assertEquals(1080 to 1350, image.width to image.height)
    }

    @Test
    fun shareCard_description_saysWhatIsInThePicture() {
        assertEquals(
            "Picture of “Celestial navigation with lots of math”, Sunday, December 27, 14:20 to 15:00, fork, B7",
            cardOf(talk).description,
        )
    }
}
