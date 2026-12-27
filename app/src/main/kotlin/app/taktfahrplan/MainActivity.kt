package app.taktfahrplan

import android.app.UiModeManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.hubEventSlug
import app.taktfahrplan.core.model.hubEventUrl
import app.taktfahrplan.core.model.searchForPlace
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.ImportKey
import app.taktfahrplan.core.ui.openInBrowser
import app.taktfahrplan.feature.plan.importing.readImportFile
import app.taktfahrplan.navigation.AppNavigation
import app.taktfahrplan.navigation.rememberNavigator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Outlives the activity in a rotation, so that this does not look like a return to the app. */
internal class Visit : ViewModel() {
    var isRotating = false
}

class MainActivity : ComponentActivity() {
    private val shareInbox: ShareInbox by viewModels()
    private val eventInbox: EventInbox by viewModels()
    private val visit: Visit by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val isNew = intent.isNewFor(savedInstanceState)
        val sharedFile = if (isNew) intent.sharedFile() else null
        val sharedText = if (isNew && sharedFile == null) intent.sharedText() else null
        val event = if (isNew) intent.eventToOpen() else null
        val destination = if (isNew) intent.destinationToOpen() else null
        val place = if (isNew) intent.placeToOpen() else null
        val hubEvent = if (isNew) intent.hubEventToOpen() else null
        // Every ViewModel gets the extras of this intent as its first saved state. Any app can start this activity,
        // and the system brings the original intent back each time, so this comes before anything else.
        intent = intent.withoutContent()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (sharedFile != null) receiveFile(sharedFile)
        if (sharedText != null) shareInbox.receive(sharedText)
        if (event != null) eventInbox.receive(event)
        if (destination != null) eventInbox.receive(destination)
        if (place != null) eventInbox.receivePlace(place)
        if (hubEvent != null) eventInbox.receiveHubEvent(hubEvent)
        val container = (application as AppContainerOwner).container
        val uiModeManager = getSystemService(UiModeManager::class.java)
        lifecycleScope.launch { uiModeManager.follow(container.data.settingsRepository.settings) }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { container.data.scheduleSync.keepCurrent() }
                container.data.mediaSync.keepCurrent()
            }
        }
        setContent {
            val navigator = rememberNavigator()
            val shared = shareInbox.shared
            LaunchedEffect(shared) {
                if (shared != null) {
                    navigator.openImport(ImportKey(shared))
                    shareInbox.onOpened()
                }
            }
            val event = eventInbox.event
            LaunchedEffect(event) {
                if (event != null) {
                    navigator.openEvent(EventKey(event))
                    eventInbox.onOpened()
                }
            }
            val destination = eventInbox.destination
            LaunchedEffect(destination) {
                if (destination != null) {
                    navigator.openRoot(destination)
                    eventInbox.onOpened()
                }
            }
            val place = eventInbox.place
            LaunchedEffect(place) {
                if (place != null) {
                    with(container.data.scheduleRepository) {
                        navigator.openSearch(searchForPlace(place, rooms.first().values, sessions.first()))
                    }
                    eventInbox.onOpened()
                }
            }
            val hubEvent = eventInbox.hubEvent
            LaunchedEffect(hubEvent) {
                if (hubEvent != null) {
                    val session = container.data.scheduleRepository.sessions.first().find { hubEventSlug(it.hubUrl) == hubEvent }
                    // The schedule on this phone can be older than the link.
                    if (session != null) navigator.openEvent(EventKey(session.id)) else openInBrowser(hubEventUrl(hubEvent))
                    eventInbox.onOpened()
                }
            }
            TaktfahrplanTheme {
                AppNavigation(container, navigator)
                ReminderPermission(container.notifications)
            }
        }
    }

    override fun onStart() {
        // The lifecycle of the process is no help here, because it also waits with a timer before it stops.
        val container = (application as AppContainerOwner).container
        container.clock.onAppVisible()
        if (!visit.isRotating) {
            container.data.mediaRepository.onAppOpened()
            container.data.scheduleSync.start()
            // Coming from Congress Navi is when it knows best where the visitor is.
            lifecycleScope.launch { container.data.positionRepository.refresh() }
        }
        super.onStart()
    }

    override fun onStop() {
        super.onStop()
        visit.isRotating = isChangingConfigurations
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // The activity keeps its first intent, so nothing else sees the extras of this one.
        val sharedFile = intent.sharedFile()
        if (sharedFile != null) receiveFile(sharedFile) else intent.sharedText()?.let(shareInbox::receive)
        intent.eventToOpen()?.let(eventInbox::receive)
        intent.destinationToOpen()?.let(eventInbox::receive)
        intent.placeToOpen()?.let(eventInbox::receivePlace)
        intent.hubEventToOpen()?.let(eventInbox::receiveHubEvent)
    }

    private fun receiveFile(uri: Uri) {
        // The inbox outlives this activity, so it must not hold on to it.
        val context = applicationContext
        shareInbox.receive { context.readImportFile(uri) }
    }
}
