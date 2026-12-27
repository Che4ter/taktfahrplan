package app.taktfahrplan.feature.widget

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.content.Intent
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.glance.appwidget.compose
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

/** Without a title bar, which would cover the widget. */
internal fun emptyActivity(): Activity = Robolectric.buildActivity(Activity::class.java)
    .also { it.get().setTheme(android.R.style.Theme_DeviceDefault_NoActionBar) }
    .setup()
    .get()

/** Draws the widget in this [size] and shows it the way a launcher does, in the middle of this activity. */
internal fun Activity.show(size: DpSize): View {
    val views = runBlocking { NextUpWidget().compose(applicationContext, size = size) }
    return show(views, size)
}

internal fun Activity.show(views: RemoteViews, size: DpSize): View {
    val host = AppWidgetHostView(this)
    val density = resources.displayMetrics.density
    val width = (size.width.value * density).roundToInt()
    val height = (size.height.value * density).roundToInt()
    setContentView(host, ViewGroup.LayoutParams(width, height))
    // Robolectric replaces what the host does by a version that knows no lists.
    host.addView(views.apply(this, host))
    shadowOf(Looper.getMainLooper()).idle()
    host.measure(exactly(width), exactly(height))
    host.layout(0, 0, width, height)
    shadowOf(Looper.getMainLooper()).idle()
    // Without the padding of the platform around it.
    return host.getChildAt(0)
}

private fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)

internal fun View.all(): List<View> =
    listOf(this) + if (this is ViewGroup) (0 until childCount).flatMap { getChildAt(it).all() } else emptyList()

/** Unlike `isShown` also for what is in no window. */
private val View.isVisible: Boolean
    get() = generateSequence(this) { it.parent as? View }.all { it.visibility == View.VISIBLE }

internal fun View.texts(): List<String> =
    all().filterIsInstance<TextView>().filter { it.isVisible && it.text.isNotEmpty() }.map { it.text.toString() }

internal fun View.textView(text: String): TextView =
    checkNotNull(all().filterIsInstance<TextView>().find { it.text.toString() == text }) { "No $text in ${texts()}" }

/** Taps on the text in this [view], and returns what the app gets to open. */
internal fun Activity.tap(view: View, text: String): Intent {
    val target = generateSequence<View>(view.textView(text)) { it.parent as? View }.first { it.hasOnClickListeners() }
    target.performClick()
    // In a list only the second one says what to open. The system adds it, but Robolectric does not.
    val opened = checkNotNull(shadowOf(application).nextStartedActivity) { "Nothing is opened" }
    shadowOf(this).lastIntentSenderRequest?.fillInIntent?.let { opened.fillIn(it, 0) }
    return opened
}

/** Touches this widget in the middle, this far above its lower edge, and returns what the app gets to open if anything. */
internal fun Activity.touch(view: View, aboveBottom: Dp): Intent? {
    val density = resources.displayMetrics.density
    val since = SystemClock.uptimeMillis()
    listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
        val event = MotionEvent.obtain(since, since, action, view.width / 2f, view.height - aboveBottom.value * density, 0)
        view.dispatchTouchEvent(event)
        event.recycle()
    }
    shadowOf(Looper.getMainLooper()).idle()
    return shadowOf(application).nextStartedActivity
}

/** Fails if a part of the text with this [part] in it is cut off, or if it does not fit in one line. */
internal fun View.assertWhole(part: String) {
    val text = checkNotNull(all().filterIsInstance<TextView>().find { part in it.text }) { "No $part in ${texts()}" }
    val visible = Rect()
    assertTrue("$part is not on the screen", text.getLocalVisibleRect(visible))
    assertEquals("What is visible of $part", Rect(0, 0, text.width, text.height), visible)
    assertEquals("Lines of ${text.text}", 1, text.lineCount)
    val needed = text.layout.height + text.compoundPaddingTop + text.compoundPaddingBottom
    assertTrue("$part needs $needed of ${text.height} pixels", needed <= text.height)
    assertEquals("Left out of ${text.text}", 0, text.layout.getEllipsisCount(0))
}

/** Lets everything happen that is about to, until it [isDone] or five seconds are over. */
internal fun waitUntil(isDone: () -> Boolean): Boolean = runBlocking {
    withTimeoutOrNull(5.seconds) {
        while (true) {
            // Also lets the time go by for which Glance waits between two frames.
            shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS)
            if (isDone()) break
            delay(20.milliseconds)
        }
    } != null
}
