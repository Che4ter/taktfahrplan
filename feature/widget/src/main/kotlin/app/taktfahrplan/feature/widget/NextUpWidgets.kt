package app.taktfahrplan.feature.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.LocaleList
import androidx.glance.appwidget.GlanceAppWidgetManager
import app.taktfahrplan.core.data.Moment
import app.taktfahrplan.core.data.Outlook
import app.taktfahrplan.core.data.SettingsRepository
import app.taktfahrplan.core.data.WhatsNext
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.SessionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Below the ten seconds after which the system may end a receiver. */
private val readingLimit = 5.seconds
private val timeUntilNextTry = 10.minutes

/** Explicit intents for the screens of the app. */
class WidgetLinks(
    val event: (SessionId) -> Intent,
    val plan: () -> Intent,
    val now: () -> Intent,
    val schedule: () -> Intent,
)

/** The application, as seen by the widget and its receivers, which the system creates itself. */
interface WidgetsOwner {
    val widgets: NextUpWidgets
}

internal val Context.widgets: NextUpWidgets
    get() = (applicationContext as WidgetsOwner).widgets

/** What a widget is drawn from. Whatever changes in here has to be drawn again. */
internal data class WidgetContent(
    val state: NextUpWidgetState,
    val appearance: Appearance,
    val locales: LocaleList,
    val fontScale: Float,
)

/**
 * Keeps the widgets on the home screen up to date. The app holds one instance. As long as there is no widget, it reads
 * nothing, sets no alarm and hears no broadcast.
 *
 * @param remindersWorkedOut whenever the reminders were, such as by one of their alarms. The widget often changes at the
 * same moments, and so it needs no exact alarms of its own.
 * @param scope has to live as long as the process
 */
class NextUpWidgets(
    context: Context,
    private val whatsNext: WhatsNext,
    private val settingsRepository: SettingsRepository,
    private val remindersWorkedOut: Flow<Unit>,
    private val clock: Clock,
    private val scope: CoroutineScope,
    internal val links: WidgetLinks,
) {
    private val context = context.applicationContext
    private val manager = AppWidgetManager.getInstance(this.context)
    private val provider = ComponentName(this.context, NextUpWidgetReceiver::class.java)
    private val redraws = Redraws(this.context)
    private val widget = NextUpWidget()

    private val _content = MutableStateFlow<WidgetContent?>(null)

    /** What a widget that is being drawn shows, `null` before the first [load]. */
    internal val content: StateFlow<WidgetContent?> = _content.asStateFlow()

    private val oneAtATime = Mutex()

    /** What this process has handed over to all widgets last. */
    private var drawn: WidgetContent? = null

    private val sources: Flow<Sources> = combine(
        whatsNext.outlook,
        settingsRepository.settings.map { it.appearance }.distinctUntilChanged(),
        ::Sources,
    )

    private var following: Job? = null
    private val configurationChanges = object : ComponentCallbacks {
        override fun onConfigurationChanged(newConfig: Configuration) {
            val _ = launchRefresh()
        }

        @Deprecated("Deprecated in Java")
        override fun onLowMemory() = Unit
    }

    /** Follows every change of the data as long as the process lives, if there is a widget. */
    fun start() {
        scope.launch {
            if (isPlaced()) follow()
            publishPreview(context)
        }
    }

    /**
     * Draws the widgets again if they would look different by now, and sets the alarm for the next time. Afterwards the
     * process can end. While the plan cannot be read, everything stays as it was, and another try follows.
     */
    suspend fun refresh() {
        if (!isPlaced()) return
        oneAtATime.withLock {
            val sources = completeSources()
            if (sources != null) draw(sources) else redraws.at(clock.now() + timeUntilNextTry)
        }
    }

    /** What asks the launcher for a widget on the home screen, or `null` if it does not take one from an app. */
    fun pinRequest(): (() -> Unit)? =
        if (manager.isRequestPinAppWidgetSupported) ({ manager.requestPinAppWidget(provider, null, null) }) else null

    internal fun launchRefresh(): Job = scope.launch { refresh() }

    /** Reads what a widget is about to show, also if that is only that the plan cannot be read. */
    internal suspend fun load() = oneAtATime.withLock {
        val sources = completeSources()
        when {
            sources != null -> _content.value = contentOf(sources, clock.now())
            _content.value == null -> _content.value = unreadable()
        }
    }

    @Synchronized
    internal fun follow() {
        if (following?.isActive == true) return
        redraws.enable()
        context.registerComponentCallbacks(configurationChanges)
        following = scope.launch {
            launch { remindersWorkedOut.conflate().collect { refresh() } }
            sources.conflate().collect { sources ->
                if (sources.outlook.isComplete) oneAtATime.withLock { draw(sources) }
            }
        }
    }

    @Synchronized
    internal fun stop() {
        following?.cancel()
        following = null
        context.unregisterComponentCallbacks(configurationChanges)
        redraws.disable()
    }

    /** Read anew, because timers stand still while the phone sleeps, also the one that ends a position. */
    private suspend fun completeSources(): Sources? =
        withTimeoutOrNull(readingLimit) { sources.first { it.outlook.isComplete } }

    private suspend fun draw(sources: Sources) {
        val now = clock.now()
        val content = contentOf(sources, now)
        redraws.at(sources.outlook.nextChangeAfter(now))
        _content.value = content
        if (content == drawn) return
        val glance = GlanceAppWidgetManager(context)
        manager.getAppWidgetIds(provider).forEach { id ->
            // The visitor may have removed it since.
            if (manager.getAppWidgetInfo(id) != null) widget.update(context, glance.getGlanceIdBy(id))
        }
        drawn = content
    }

    private fun contentOf(sources: Sources, now: Instant): WidgetContent =
        contentOf(nextUpWidgetState(Moment(now, sources.outlook)), sources.appearance)

    private fun unreadable(): WidgetContent = contentOf(
        NextUpWidgetState.NothingNext(NextUpWidgetState.Reason.Unreadable),
        settingsRepository.knownSettings.appearance,
    )

    private fun contentOf(state: NextUpWidgetState, appearance: Appearance): WidgetContent {
        val configuration = context.resources.configuration
        return WidgetContent(state, appearance, configuration.locales, configuration.fontScale)
    }

    private fun isPlaced(): Boolean = manager.getAppWidgetIds(provider).isNotEmpty()

    private class Sources(val outlook: Outlook, val appearance: Appearance)
}
