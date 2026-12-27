package app.taktfahrplan.feature.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.compose
import androidx.glance.appwidget.provideContent
import app.taktfahrplan.core.designsystem.TaktfahrplanPalette
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SyncResult
import app.taktfahrplan.core.testing.setPick
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-420dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NextUpWidgetScreenshotTest {
    private val app = RuntimeEnvironment.getApplication() as TestApplication
    private val activity = emptyActivity()

    private val opening = session("opening", "27T14:20", "27T15:00", fork, title = "Opening ceremony")
    private val lockpicking = session(
        "lockpicking", "27T15:15", "27T16:00", access,
        title = "Lockpicking for beginners, and what a lock says about the people who bought it",
    )
    private val soldering = session("soldering", "27T17:30", "27T18:30", access, title = "Soldering workshop")
    private val evening = session("evening", "27T21:00", "27T22:00", fork, title = "Hacker Jeopardy")

    @Test
    fun widget_small_light() = capture(Small)

    @Test
    @Config(qualifiers = "+night")
    fun widget_small_dark() = capture(Small)

    @Test
    @Config(qualifiers = "+de")
    fun widget_small_german() = capture(Small)

    @Test
    fun widget_medium_light() = capture(Medium)

    @Test
    @Config(qualifiers = "+night")
    fun widget_medium_dark() = capture(Medium)

    @Test
    @Config(qualifiers = "+de")
    fun widget_medium_german() = capture(Medium)

    @Test
    fun widget_large_light() = capture(Large)

    @Test
    @Config(qualifiers = "+night")
    fun widget_large_dark() = capture(Large)

    @Test
    @Config(qualifiers = "+de")
    fun widget_large_german() = capture(Large)

    @Test
    @Config(qualifiers = "+pl", fontScale = 1.3f)
    fun widget_large_polishFontScale130() = capture(Large)

    @Test
    @Config(qualifiers = "+es")
    fun widget_wide_justStartedSpanish() {
        app.clock.advanceBy(at("27T14:22") - app.clock.now())
        capture(DpSize(Large.width, Small.height), listOf(opening))
    }

    @Test
    @Config(qualifiers = "+de", fontScale = 2f)
    fun widget_small_germanFontScale200() = capture(Small)

    @Test
    @Config(qualifiers = "+de", fontScale = 2f)
    fun widget_large_germanFontScale200() = capture(Large)

    @Test
    fun widget_small_longTitle() = capture(Small, listOf(opening.copy(title = "What we learned from ".repeat(6).take(120))))

    @Test
    fun widget_medium_longTitle() = capture(Medium, listOf(opening.copy(title = "What we learned from ".repeat(6).take(120)), evening))

    /** A flat and wide one, as the launcher allows it too. */
    @Test
    fun widget_wide() = capture(DpSize(Large.width, Small.height))

    @Test
    fun widget_oneRow() = capture(NextUpWidget.SmallPreview)

    @Test
    @Config(fontScale = 1.15f)
    fun widget_oneRow_fontScale115() = capture(NextUpWidget.SmallPreview)

    @Test
    @Config(fontScale = 1.3f)
    fun widget_oneRow_wideFontScale130() = capture(DpSize(Large.width, OneRow))

    /** Between the heights at which the badge fits and at which the title beside it does. */
    @Test
    @Config(fontScale = 1.3f)
    fun widget_flat_twoLinesFontScale130() = captureTwoLines(DpSize(Large.width, 91.dp))

    @Test
    @Config(fontScale = 1.3f)
    fun widget_oneRow_twoLinesFontScale130() = captureTwoLines(DpSize(Large.width, OneRow))

    private fun captureTwoLines(size: DpSize) = capture(size, listOf(opening.copy(title = "Lockpicking for beginners")))

    @Test
    fun widget_oneRow_nothingLeftToday() = capture(
        size = DpSize(Small.width, OneRow),
        going = listOf(session("tomorrow", "28T11:00", "28T12:00", fork, title = "What we learned from ten years of locks")),
    )

    @Test
    fun widget_oneRow_estimate() = captureEstimate(DpSize(Large.width, OneRow))

    @Test
    @Config(qualifiers = "+de", fontScale = 1.3f)
    fun widget_oneRow_estimateGermanFontScale130() = captureEstimate(DpSize(Large.width, OneRow))

    /** As flat as the launcher allows. */
    @Test
    fun widget_flat_estimate() = captureEstimate(DpSize(Large.width, app.smallestWidget().height))

    @Test
    fun widget_smallest() = capture(app.smallestWidget())

    @Test
    fun widget_smallest_estimate() = captureEstimate(app.smallestWidget())

    @Test
    @Config(qualifiers = "+de", fontScale = 2f)
    fun widget_smallest_germanFontScale200() = capture(app.smallestWidget())

    @Test
    fun widget_emptyPlan_flat() = capture(DpSize(Small.width, app.smallestWidget().height), emptyList())

    @Test
    @Config(qualifiers = "+de", fontScale = 2f)
    fun widget_unreadable_germanFontScale200() {
        app.plan.unreadable = true
        draw(Small)
    }

    @Test
    fun widget_emptyPlan() = capture(Small, emptyList())

    @Test
    @Config(qualifiers = "+de-night")
    fun widget_onlyMaybes_germanDark() = captureMaybes(Small, going = emptyList())

    @Test
    @Config(qualifiers = "+de-night")
    fun widget_large_onlyMaybesGermanDark() = captureMaybes(Large, going = emptyList())

    /** One event is running, and only Maybes are left after it. */
    @Test
    @Config(qualifiers = "+de-night")
    fun widget_large_maybesGermanDark() = captureMaybes(Large, going = listOf(opening))

    @Test
    fun widget_large_maybesLight() = captureMaybes(Large, going = listOf(opening))

    @Test
    fun widget_medium_maybes() = captureMaybes(Medium, going = listOf(opening))

    private fun captureMaybes(size: DpSize, going: List<Session>) {
        val all = listOf(opening, lockpicking, evening)
        serve(all)
        runBlocking {
            all.forEach { app.plan.setPick(it.id, if (it in going) PickState.Going else PickState.Maybe) }
        }
        draw(size)
    }

    /** During the opening ceremony, so that where the visitor is follows from the plan. */
    private fun captureEstimate(size: DpSize) {
        app.clock.advanceBy(at("27T14:40") - app.clock.now())
        capture(size, room = null)
    }

    private fun capture(
        size: DpSize,
        going: List<Session> = listOf(opening, lockpicking, soldering, evening),
        room: Room? = access,
    ) {
        serve(going.ifEmpty { listOf(opening) })
        runBlocking {
            if (room != null) app.position.setRoom(room.id)
            going.forEach { app.plan.setPick(it.id, PickState.Going) }
        }
        draw(size)
    }

    private fun serve(sessions: List<Session>) = runBlocking {
        // The rest of the schedule stays, because one that shrinks this much is taken for a mistake.
        app.schedule.serve(sessions + testSessions)
        check(app.schedule.sync() == SyncResult.Updated)
    }

    private fun draw(size: DpSize) = activity.show(size).captureRoboImage()

    /** The picture for the list of widgets where the system cannot draw the preview itself. It is part of the app. */
    @Test
    @Config(qualifiers = "xxhdpi")
    fun previewImage_light() = capturePreview("drawable-nodpi")

    @Test
    @Config(qualifiers = "night-xxhdpi")
    fun previewImage_dark() = capturePreview("drawable-night-nodpi")

    @Test
    @Config(qualifiers = "de-xxhdpi")
    fun previewImage_german() = capturePreview("drawable-de-nodpi")

    @Test
    @Config(qualifiers = "de-night-xxhdpi")
    fun previewImage_germanDark() = capturePreview("drawable-de-night-nodpi")

    private fun capturePreview(folder: String) {
        val size = NextUpWidget.MediumPreview
        val sample = object : GlanceAppWidget() {
            override val sizeMode = SizeMode.Exact

            override suspend fun provideGlance(context: Context, id: GlanceId) =
                provideContent { WidgetScreen(sampleContent(context), app.widgets.links) }
        }
        val views = runBlocking { sample.compose(app, size = size) }
        activity.show(views, size).withClearCorners().captureRoboImage("src/main/res/$folder/widget_preview.png")
    }

    /** A picture of this view without the window behind its corners. */
    private fun View.withClearCorners(): Bitmap {
        val window = IntArray(2).also(::getLocationInWindow).let { (x, y) -> Rect(x, y, x + width, y + height) }
        val shown = createBitmap(width, height)
        var result = -1
        PixelCopy.request(activity.window, window, shown, { result = it }, Handler(Looper.getMainLooper()))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(PixelCopy.SUCCESS, result)

        val radius = TaktfahrplanPalette.sheetRadius.value * resources.displayMetrics.density
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(shown, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        return createBitmap(width, height).also {
            Canvas(it).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
        }
    }

    private fun createBitmap(width: Int, height: Int) = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
}
