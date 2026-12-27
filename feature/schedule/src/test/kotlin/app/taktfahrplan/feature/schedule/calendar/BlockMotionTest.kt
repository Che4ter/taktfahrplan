package app.taktfahrplan.feature.schedule.calendar

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.model.PickState
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private val Pop: AnimationSpec<Float> = spring(dampingRatio = 0.6f, stiffness = 800f)

/** How single blocks move while the calendar rests. */
class BlockMotionTest {
    private val green = lookOf(Color.Green, outlineWidth = 0.dp)
    private val yellow = lookOf(Color.Yellow, outlineWidth = 1.dp)

    private fun lookOf(fill: Color, outlineWidth: Dp) =
        BlockLook(fill, fill, title = Color.Black, text = Color.Black, icon = Color.Black, outline = Color.Black, outlineWidth)

    @Test
    fun pick_new_popsOnceAndChangesColour() {
        val motion = PickMotion(pick = null, green)
        val scales = mutableListOf<Float>()
        val bars = mutableListOf<Color>()

        motion.show(PickState.Going, yellow)
        assertEquals("before the first frame", green, motion.lookNow())
        runBlocking(
            ImmediateFrames {
                scales += motion.scale
                bars += motion.lookNow().bar
            },
        ) { motion.run(Pop, tween(200)) }

        assertTrue("$scales", scales.max() in 1.02f..1.1f)
        assertEquals(1f, scales.last(), 0f)
        assertTrue("$bars", bars.any { it != Color.Green && it != Color.Yellow })
        assertEquals(yellow, motion.lookNow())
    }

    @Test
    fun pick_removed_shrinksForAMoment() {
        val motion = PickMotion(PickState.Going, yellow)
        val scales = mutableListOf<Float>()

        motion.show(newPick = null, green)
        runBlocking(ImmediateFrames { scales += motion.scale }) { motion.run(Pop, tween(200)) }

        assertTrue("$scales", scales.min() in 0.9f..0.98f)
        assertEquals(green, motion.lookNow())
    }

    @Test
    fun look_changesWithoutAPick_isThereAtOnce() {
        val motion = PickMotion(pick = null, green)

        motion.show(newPick = null, yellow)

        assertEquals(yellow, motion.lookNow())
    }

    @Test
    fun fade_blockStartsToFitText_isNoJump() {
        val shares = mutableListOf<Float>()
        val fades = CardFades()
        val fade = CardFade(fades)
        runBlocking {
            assertEquals("a block that comes into view", 0f, fade.shareNow(fits = false), 0f)
            assertEquals("until the first frame", 0f, fade.shareNow(fits = true), 0f)
            val running = launch(ImmediateFrames { shares += fade.shareNow(fits = true) }, CoroutineStart.UNDISPATCHED) { fades.run(tween(150)) }
            repeat(20) { yield() }
            running.cancel()
        }

        assertEquals(shares.sorted(), shares)
        assertTrue("$shares", shares.count { it > 0f && it < 1f } > 5)
        assertEquals(1f, fade.shareNow(fits = true), 0f)
    }

    @Test
    fun fade_zoomShowsBarsOnly_startsAnew() {
        val fade = CardFade(CardFades())

        assertEquals(1f, fade.shareNow(fits = true), 0f)
        assertEquals(0f, fade.shareNow(fits = null), 0f)
        assertEquals(1f, fade.shareNow(fits = true), 0f)
    }

    @Test
    fun fade_zoomEndsItHalfway_blockStaysACard() {
        val fades = CardFades()
        val fade = CardFade(fades)
        val shares = mutableListOf<Float>()
        runBlocking {
            assertEquals(0f, fade.shareNow(fits = false), 0f)
            assertEquals(0f, fade.shareNow(fits = true), 0f)
            // The visitor zooms out to bars in the middle of the fade and in again.
            val frames = ImmediateFrames {
                val isHalfway = shares.lastOrNull().let { it != null && it > 0.3f }
                shares += fade.shareNow(fits = if (isHalfway) null else true)
            }
            val running = launch(frames, CoroutineStart.UNDISPATCHED) { fades.run(tween(150)) }
            while (shares.none { it > 0.3f }) yield()
            running.cancel()
        }

        assertEquals(0f, fade.shareNow(fits = null), 0f)
        assertEquals(1f, fade.shareNow(fits = true), 0f)
        assertEquals("in the next frame", 1f, fade.shareNow(fits = true), 0f)
    }
}
