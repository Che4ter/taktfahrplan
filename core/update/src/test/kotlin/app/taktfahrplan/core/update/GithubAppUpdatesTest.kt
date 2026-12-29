package app.taktfahrplan.core.update

import android.content.Intent
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import app.taktfahrplan.core.testing.FakeClock
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The whole updater with a local server, real files and an installer that only pretends. */
@RunWith(RobolectricTestRunner::class)
class GithubAppUpdatesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val client = releaseClient(version = "0.0.5") { it.port == server.port }
    private val clock = FakeClock()
    private val installer = FakeApkInstaller()
    private var verdict: UpdateFailure? = null
    private var metered = false
    private var installedVersion = 5L
    private var process = Job()
    private lateinit var updates: GithubAppUpdates

    private val apkFolder: File by lazy { folder.root.resolve("cache") }
    private val files: List<String>
        get() = apkFolder.list().orEmpty().sorted()

    @Before
    fun start() {
        server.start()
        startProcess()
    }

    @After
    fun stop() {
        runBlocking { process.cancelAndJoin() }
        server.close()
        client.dispatcher.executorService.shutdown()
        client.connectionPool.evictAll()
    }

    /** Everything in memory is new, everything on the disk stays. */
    private fun startProcess() {
        runBlocking { process.cancelAndJoin() }
        process = Job()
        val scope = CoroutineScope(Dispatchers.Default + process)
        updates = GithubAppUpdates(
            releases = GithubReleases({ client }, server.url("/releases"), server.url("/api"), Dispatchers.IO),
            store = UpdateStore(PreferenceDataStoreFactory.create(scope = scope) { folder.root.resolve("update.preferences_pb") }),
            files = ApkFiles(apkFolder, Dispatchers.IO),
            verify = { _, _ -> verdict },
            installer = installer,
            isMetered = { metered },
            installedVersionCode = installedVersion,
            sdk = 37,
            scope = scope,
            clock = clock,
            downloadPage = "https://example.org/releases",
        )
    }

    private fun stateWhen(condition: (UpdateState) -> Boolean): UpdateState =
        runBlocking { withTimeout(10_000) { updates.state.first(condition) } }

    private inline fun <reified T : UpdateStep> stepWhen(): T = stateWhen { it.step is T }.step as T

    private fun check() {
        updates.checkIfDue()
        runBlocking { updates.awaitIdle() }
    }

    private fun offered(manifest: String = manifest()): Offer {
        server.enqueue(MockResponse(body = manifest))
        check()
        return checkNotNull(stateWhen { it.offer != null }.offer)
    }

    /** What two taps of the visitor do. */
    private fun updateAndInstall() {
        updates.update()
        stepWhen<UpdateStep.Ready>()
        updates.install()
    }

    private fun enqueueApk(bytes: ByteArray = apkBytes) =
        server.enqueue(MockResponse.Builder().body(Buffer().write(bytes)).build())

    @Test
    fun check_newVersion_isOffered() {
        val offer = offered()

        assertEquals("0.0.6", offer.versionName)
        assertEquals(apkBytes.size.toLong(), offer.size)
        assertEquals("Schneller", offer.notes.resolve("de"))
        assertFalse(offer.isHidden)
        assertEquals(UpdateStep.Idle, stateWhen { true }.step)
    }

    @Test
    fun check_sameOldOrTooNewForTheDevice_isNotOffered() {
        listOf(manifest("5", "0.0.5"), manifest("4", "0.0.4"), manifest(minSdk = "38")).forEach {
            server.enqueue(MockResponse(body = it))
            check()
            assertNull(stateWhen { true }.offer)
            clock.advanceBy(61.minutes)
        }
        assertEquals(3, server.requestCount)
    }

    @Test
    fun check_withinFifteenMinutes_asksOnlyOnceAndKeepsTheOffer() {
        offered()

        clock.advanceBy(14.minutes)
        startProcess()
        check()

        assertEquals(1, server.requestCount)
        assertNotNull(stateWhen { true }.offer)

        clock.advanceBy(2.minutes)
        server.enqueue(MockResponse(body = manifest("7", "0.0.7")))
        check()
        assertEquals("0.0.7", stateWhen { true }.offer?.versionName)
    }

    @Test
    fun check_clockSetBack_asksAgain() {
        offered()
        clock.advanceBy((-1).hours)

        server.enqueue(MockResponse(404))
        check()

        assertEquals(2, server.requestCount)
    }

    @Test
    fun check_noRepository_staysSilentForFifteenMinutes() {
        server.enqueue(MockResponse(404))
        check()
        check()

        assertEquals(UpdateState(enabled = true, offer = null), stateWhen { true })
        assertEquals(1, server.requestCount)
    }

    @Test
    fun check_noUsableAnswer_staysSilentAndPausesForFifteenMinutes() {
        val answers = listOf(MockResponse(302, headersOf("Location", "https://login.example.org/")), MockResponse(429), MockResponse(503))
        answers.forEachIndexed { index, answer ->
            server.enqueue(answer)
            check()
            clock.advanceBy(14.minutes)
            check()
            assertEquals(UpdateState(enabled = true, offer = null), stateWhen { true })
            assertEquals(index + 1, server.requestCount)
            clock.advanceBy(2.minutes)
        }

        offered()
    }

    @Test
    fun searchNow_rightAfterACheck_findsTheNextVersion() {
        offered()
        server.enqueue(MockResponse(body = manifest("7", "0.0.7")))

        updates.searchNow()
        runBlocking { updates.awaitIdle() }

        val state = stateWhen { it.offer?.versionName == "0.0.7" }
        assertEquals(UpdateSearch.None, state.search)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun searchNow_nothingNewOrNoAnswer_saysSo() {
        updates.searchNow()
        assertEquals(UpdateSearch.Searching, stateWhen { true }.search)
        // Only now, else the search can be over before anybody looks.
        server.enqueue(MockResponse(body = manifest("5", "0.0.5")))
        runBlocking { updates.awaitIdle() }
        assertEquals(UpdateSearch.UpToDate, stateWhen { true }.search)

        server.enqueue(MockResponse(503))
        updates.searchNow()
        runBlocking { updates.awaitIdle() }
        assertEquals(UpdateSearch.Failed, stateWhen { true }.search)
    }

    @Test
    fun checkIfDue_afterASearchWithoutResult_noLongerSaysSo() {
        server.enqueue(MockResponse(body = manifest("5", "0.0.5")))
        updates.searchNow()
        runBlocking { updates.awaitIdle() }
        assertEquals(UpdateSearch.UpToDate, stateWhen { true }.search)

        clock.advanceBy(1.hours)
        server.enqueue(MockResponse(body = manifest("7", "0.0.7")))
        updates.checkIfDue()

        assertEquals(UpdateSearch.None, stateWhen { it.offer?.versionName == "0.0.7" }.search)
    }

    @Test
    fun searchNow_turnedOff_contactsNobody() {
        updates.setEnabled(false)
        stateWhen { !it.enabled }

        updates.searchNow()
        runBlocking { updates.awaitIdle() }

        assertEquals(0, server.requestCount)
        assertEquals(UpdateSearch.None, stateWhen { true }.search)
    }

    @Test
    fun setEnabled_off_contactsNobodyAndOffersNothing() {
        offered()
        updates.setEnabled(false)
        assertEquals(UpdateState(enabled = false, offer = null), stateWhen { !it.enabled })

        clock.advanceBy(61.minutes)
        check()
        updates.update()

        assertEquals(1, server.requestCount)
    }

    @Test
    fun setEnabled_onAgain_looksForUpdates() {
        updates.setEnabled(false)
        stateWhen { !it.enabled }
        server.enqueue(MockResponse(body = manifest()))

        updates.setEnabled(true)

        assertNotNull(stateWhen { it.offer != null }.offer)
    }

    private fun setTestVersions(wanted: Boolean) {
        updates.setTestVersions(wanted)
        runBlocking { updates.awaitIdle() }
    }

    private fun enqueueTest(versionCode: String, versionName: String) {
        server.enqueue(MockResponse(body = releaseList("v$versionName")))
        server.enqueue(MockResponse(body = manifest(versionCode, versionName)))
    }

    @Test
    fun check_testVersionsNotWanted_asksOnlyForTheFinishedOne() {
        val offer = offered()

        assertFalse(offer.isTest)
        assertFalse(stateWhen { true }.testVersions)
        assertEquals(1, server.requestCount)
    }

    @Test
    fun setTestVersions_on_offersTheTestVersionAtOnce() {
        offered()
        server.enqueue(MockResponse(body = manifest()))
        enqueueTest("7", "0.0.7-beta.1")

        setTestVersions(true)

        val state = stateWhen { it.offer?.isTest == true }
        assertEquals("0.0.7-beta.1", state.offer?.versionName)
        assertTrue(state.testVersions)
    }

    @Test
    fun setTestVersions_on_aHigherFinishedVersionWins() {
        server.enqueue(MockResponse(body = manifest("8", "0.0.7")))
        enqueueTest("7", "0.0.7-beta.1")

        setTestVersions(true)

        val offer = checkNotNull(stateWhen { it.offer != null }.offer)
        assertEquals("0.0.7" to false, offer.versionName to offer.isTest)
    }

    @Test
    fun setTestVersions_offAgain_offersTheFinishedVersion() {
        server.enqueue(MockResponse(body = manifest()))
        enqueueTest("7", "0.0.7-beta.1")
        setTestVersions(true)
        startProcess()
        assertEquals("0.0.7-beta.1", stateWhen { it.offer != null }.offer?.versionName)

        server.enqueue(MockResponse(body = manifest()))
        setTestVersions(false)

        val state = stateWhen { !it.testVersions }
        assertEquals("0.0.6", state.offer?.versionName)
        assertEquals(4, server.requestCount)
    }

    @Test
    fun setTestVersions_offWithoutConnection_noLongerOffersTheTestVersion() {
        server.enqueue(MockResponse(body = manifest()))
        enqueueTest("7", "0.0.7-beta.1")
        setTestVersions(true)

        server.enqueue(MockResponse(503))
        setTestVersions(false)

        assertNull(stateWhen { !it.testVersions }.offer)
    }

    @Test
    fun searchNow_noAnswerAboutTestVersions_offersTheFinishedOneAndSaysSo() {
        repeat(2) {
            server.enqueue(MockResponse(body = manifest()))
            server.enqueue(MockResponse(403))
        }
        setTestVersions(true)

        updates.searchNow()
        runBlocking { updates.awaitIdle() }

        val state = stateWhen { true }
        assertEquals("0.0.6", state.offer?.versionName)
        assertEquals(UpdateSearch.TestsFailed, state.search)
    }

    @Test
    fun searchNow_noAnswerAboutTestVersions_keepsTheOneFoundEarlier() {
        server.enqueue(MockResponse(body = manifest()))
        enqueueTest("7", "0.0.7-beta.1")
        setTestVersions(true)

        server.enqueue(MockResponse(body = manifest()))
        server.enqueue(MockResponse(403))
        updates.searchNow()
        runBlocking { updates.awaitIdle() }

        val state = stateWhen { true }
        assertEquals("0.0.7-beta.1", state.offer?.versionName)
        assertEquals(UpdateSearch.TestsFailed, state.search)
    }

    @Test
    fun searchNow_answerOnlyAboutTestVersions_offersThatAndSaysSo() {
        server.enqueue(MockResponse(503))
        enqueueTest("7", "0.0.7-beta.1")

        setTestVersions(true)

        val state = stateWhen { true }
        assertEquals("0.0.7-beta.1", state.offer?.versionName)
        assertEquals(UpdateSearch.Failed, state.search)
    }

    @Test
    fun setTestVersions_onWithNothingNew_saysSo() {
        server.enqueue(MockResponse(body = manifest("5", "0.0.5")))
        server.enqueue(MockResponse(body = releaseList()))

        setTestVersions(true)

        assertEquals(UpdateSearch.UpToDate, stateWhen { true }.search)
    }

    @Test
    fun check_testVersionWithoutItsMark_keepsTheOffer() {
        offered()
        clock.advanceBy(16.minutes)
        server.enqueue(MockResponse(body = manifest("7", "0.0.7-beta.1")))
        check()

        assertEquals("0.0.6", stateWhen { true }.offer?.versionName)
    }

    @Test
    fun setTestVersions_testVersionTooNewForTheDevice_offersTheFinishedOne() {
        server.enqueue(MockResponse(body = manifest()))
        server.enqueue(MockResponse(body = releaseList("v0.0.7-beta.1")))
        server.enqueue(MockResponse(body = manifest("7", "0.0.7-beta.1", minSdk = "38")))

        setTestVersions(true)

        assertEquals("0.0.6", stateWhen { true }.offer?.versionName)
    }

    @Test
    fun setTestVersions_searchRightAfterwards_losesNoChange() {
        repeat(20) { round ->
            val wanted = round % 2 == 0
            server.enqueue(MockResponse(404))
            if (wanted) server.enqueue(MockResponse(body = releaseList()))

            updates.setEnabled(false)
            updates.setTestVersions(wanted)
            updates.setEnabled(true)
            updates.searchNow()
            runBlocking { updates.awaitIdle() }

            val state = stateWhen { true }
            assertEquals(true to wanted, state.enabled to state.testVersions)
        }
    }

    @Test
    fun setTestVersions_whileLoading_stopsWithoutAFile() {
        offered()
        server.enqueue(MockResponse.Builder().body(Buffer().write(apkBytes)).throttleBody(100_000, 1, TimeUnit.HOURS).build())
        updates.update()
        stateWhen { (it.step as? UpdateStep.Downloading)?.let { step -> step.received > 0 } == true }

        server.enqueue(MockResponse(404))
        server.enqueue(MockResponse(body = releaseList()))
        setTestVersions(true)

        assertEquals(UpdateStep.Idle, stateWhen { true }.step)
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun setTestVersions_searchTurnedOff_contactsNobody() {
        updates.setEnabled(false)
        stateWhen { !it.enabled }

        setTestVersions(true)

        assertTrue(stateWhen { true }.testVersions)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun hideOffer_staysHiddenUntilTheNextVersion() {
        offered()
        updates.hideOffer()
        assertTrue(checkNotNull(stateWhen { it.offer?.isHidden == true }.offer).isHidden)

        startProcess()
        assertTrue(checkNotNull(stateWhen { it.offer != null }.offer).isHidden)

        clock.advanceBy(61.minutes)
        server.enqueue(MockResponse(body = manifest("7", "0.0.7")))
        check()
        assertFalse(checkNotNull(stateWhen { it.offer?.versionName == "0.0.7" }.offer).isHidden)
    }

    @Test
    fun update_everythingRight_installsTheCheckedFile() {
        offered()
        enqueueApk()

        updateAndInstall()

        assertEquals(UpdateStep.Installing, stepWhen<UpdateStep.Installing>())
        assertArrayEquals(apkBytes, installer.received())
        installer.finish(null)
        stateWhen { it.step == UpdateStep.Idle }
        runBlocking { updates.awaitIdle() }
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun update_afterTheInstallation_offerAndFilesAreGone() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()

        // Android ends the process while it installs.
        installedVersion = 6
        startProcess()
        check()

        assertNull(stateWhen { true }.offer)
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun update_mayNotInstall_asksBeforeLoadingAnything() {
        offered()
        installer.isAllowed = false

        updates.update()
        stepWhen<UpdateStep.NeedsPermission>()
        assertEquals(1, server.requestCount)

        updates.onReturnToApp()
        runBlocking { updates.awaitIdle() }
        assertEquals(UpdateStep.NeedsPermission, stateWhen { true }.step)

        installer.isAllowed = true
        enqueueApk()
        updates.onReturnToApp()
        stepWhen<UpdateStep.Ready>()
        assertEquals(0, installer.installs)
    }

    @Test
    fun onReturnToApp_nothingAsked_startsNothing() {
        offered()

        updates.onReturnToApp()

        runBlocking { updates.awaitIdle() }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun update_meteredNetwork_asksFirst() {
        offered()
        metered = true

        updates.update()
        stepWhen<UpdateStep.NeedsMeteredConsent>()
        assertEquals(1, server.requestCount)

        enqueueApk()
        updates.update(allowMetered = true)
        stepWhen<UpdateStep.Ready>()
    }

    @Test
    fun update_androidAsks_handsTheQuestionOnAndWaits() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()

        val question = Intent("confirm")
        installer.confirm(question)
        assertEquals(UpdateStep.Confirm(question), stepWhen<UpdateStep.Confirm>())

        updates.onSystemScreenOpened(true)
        assertEquals(UpdateStep.Confirm(question, isOpened = true), stateWhen { (it.step as? UpdateStep.Confirm)?.isOpened == true }.step)
    }

    @Test
    fun update_confirmationCannotOpen_isBlocked() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()
        installer.confirm(Intent("confirm"))
        stepWhen<UpdateStep.Confirm>()

        updates.onSystemScreenOpened(false)

        assertEquals(UpdateFailure.Blocked, stepWhen<UpdateStep.Failed>().reason)
        runBlocking { updates.awaitIdle() }
        assertTrue(installer.wasCancelled)
    }

    @Test
    fun update_visitorDeclines_canTryAgainWithoutAnotherDownload() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()
        installer.finish(UpdateFailure.Declined)
        assertEquals(UpdateFailure.Declined, stepWhen<UpdateStep.Failed>().reason)
        assertEquals(listOf("6.apk"), files)

        updateAndInstall()
        assertArrayEquals(apkBytes, installer.received())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun update_keptFileChanged_isLoadedAgain() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()
        installer.finish(UpdateFailure.Declined)
        stepWhen<UpdateStep.Failed>()
        apkFolder.resolve("6.apk").writeBytes(apkBytes.copyOf().also { it[5]++ })

        enqueueApk()
        updateAndInstall()

        assertArrayEquals(apkBytes, installer.received())
        assertEquals(3, server.requestCount)
    }

    @Test
    fun update_fileIsReady_waitsForTheVisitor() {
        offered()
        enqueueApk()

        updates.update()

        stepWhen<UpdateStep.Ready>()
        runBlocking { updates.awaitIdle() }
        updates.onReturnToApp()
        updates.checkIfDue()
        runBlocking { updates.awaitIdle() }
        assertEquals(UpdateStep.Ready, stateWhen { true }.step)
        assertEquals(0, installer.installs)
        assertEquals(listOf("6.apk"), files)
    }

    @Test
    fun install_newerReleaseMeanwhile_loadsThatFirst() {
        offered()
        enqueueApk()
        updates.update()
        stepWhen<UpdateStep.Ready>()
        clock.advanceBy(61.minutes)
        server.enqueue(MockResponse(body = manifest("7", "0.0.7")))
        check()
        stateWhen { it.offer?.versionName == "0.0.7" }

        enqueueApk()
        updates.install()

        runBlocking { updates.awaitIdle() }
        assertEquals(UpdateStep.Ready, stateWhen { true }.step)
        assertEquals(0, installer.installs)
        assertTrue("7.apk" in files)
    }

    @Test
    fun install_androidRefusesTheFile_deletesIt() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()

        installer.finish(UpdateFailure.Untrusted)

        assertEquals(UpdateFailure.Untrusted, stepWhen<UpdateStep.Failed>().reason)
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun install_untrustedSinceTheDownload_isNotInstalled() {
        offered()
        enqueueApk()
        updates.update()
        stepWhen<UpdateStep.Ready>()
        verdict = UpdateFailure.Untrusted

        updates.install()

        assertEquals(UpdateFailure.Untrusted, stepWhen<UpdateStep.Failed>().reason)
        assertEquals(0, installer.installs)
    }

    /** The first attempt ends only after the second one has begun. */
    @Test
    fun update_afterCancel_ignoresWhatTheFirstAttemptStillSays() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()
        val late = installer.onConfirm
        updates.cancel()
        assertEquals(UpdateStep.Idle, stateWhen { true }.step)

        late(Intent("too late"))
        assertEquals(UpdateStep.Idle, stateWhen { true }.step)

        updates.update()
        stepWhen<UpdateStep.Ready>()
        late(Intent("too late"))
        assertEquals(UpdateStep.Ready, stateWhen { true }.step)
    }

    @Test
    fun update_untrustedFile_isDeletedAndNeverInstalled() {
        offered()
        verdict = UpdateFailure.Untrusted
        enqueueApk()

        updates.update()

        assertEquals(UpdateFailure.Untrusted, stepWhen<UpdateStep.Failed>().reason)
        assertEquals(0, installer.installs)
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun update_wrongHash_isNeverInstalledAndTheManifestIsReadAgain() {
        offered()
        enqueueApk(apkBytes.copyOf().also { it[5]++ })

        updates.update()

        assertEquals(UpdateFailure.Damaged, stepWhen<UpdateStep.Failed>().reason)
        assertEquals(0, installer.installs)
        assertEquals(emptyList<String>(), files)
        // The release can have been replaced.
        clock.advanceBy(16.minutes)
        server.enqueue(MockResponse(body = manifest("7", "0.0.7")))
        check()
        assertEquals("0.0.7", stateWhen { true }.offer?.versionName)
    }

    @Test
    fun cancel_whileLoading_returnsToTheOfferWithoutAFile() {
        offered()
        server.enqueue(MockResponse.Builder().body(Buffer().write(apkBytes)).throttleBody(100_000, 1, TimeUnit.HOURS).build())
        updates.update()
        stateWhen { (it.step as? UpdateStep.Downloading)?.let { step -> step.received > 0 } == true }

        updates.cancel()

        runBlocking { updates.awaitIdle() }
        val state = stateWhen { it.step == UpdateStep.Idle }
        assertNotNull(state.offer)
        assertEquals(emptyList<String>(), files)
    }

    @Test
    fun cancel_whileAndroidAsks_endsTheSession() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()
        installer.confirm(Intent("confirm"))
        stepWhen<UpdateStep.Confirm>()

        updates.cancel()

        runBlocking { updates.awaitIdle() }
        stateWhen { it.step == UpdateStep.Idle }
        assertTrue(installer.wasCancelled)
    }

    @Test
    fun cancel_afterAFailure_returnsToTheOffer() {
        offered()
        server.enqueue(MockResponse(404))
        updates.update()
        assertEquals(UpdateFailure.Server, stepWhen<UpdateStep.Failed>().reason)

        updates.cancel()

        assertEquals(UpdateStep.Idle, stateWhen { true }.step)
    }

    @Test
    fun check_afterTheProcessDied_deletesHalfFilesAndSessions() {
        offered()
        apkFolder.mkdirs()
        apkFolder.resolve("6.apk.part").writeText("half")
        apkFolder.resolve("5.apk").writeText("old")
        apkFolder.resolve("6.apk").writeText("kept until it is checked")

        startProcess()
        check()

        assertEquals(listOf("6.apk"), files)
        assertTrue(installer.abandoned > 0)
    }

    @Test
    fun check_whileAnUpdateRuns_leavesItAlone() {
        offered()
        enqueueApk()
        updateAndInstall()
        installer.received()
        val abandoned = installer.abandoned

        updates.checkIfDue()

        assertEquals(listOf("6.apk"), files)
        assertEquals(abandoned, installer.abandoned)
        stepWhen<UpdateStep.Installing>()
    }
}

/** Takes a file and answers only when the test says so. */
internal class FakeApkInstaller : ApkInstaller {
    override var isAllowed: Boolean = true

    var installs = 0
        private set
    var abandoned = 0
        private set
    var wasCancelled = false
        private set

    private var file = CompletableDeferred<ByteArray>()
    private var result = CompletableDeferred<UpdateFailure?>()
    lateinit var onConfirm: (Intent) -> Unit
        private set

    override suspend fun install(apk: File, onConfirm: (Intent) -> Unit): UpdateFailure? {
        installs++
        this.onConfirm = onConfirm
        val result = CompletableDeferred<UpdateFailure?>().also { result = it }
        file.complete(apk.readBytes())
        var isAnswered = false
        try {
            return result.await().also { isAnswered = true }
        } finally {
            wasCancelled = !isAnswered
        }
    }

    override suspend fun abandonIncomplete() {
        abandoned++
    }

    /** Waits for the next installation to start. */
    fun received(): ByteArray = runBlocking { withTimeout(10_000) { file.await() } }.also { file = CompletableDeferred() }

    fun confirm(intent: Intent) = onConfirm(intent)

    fun finish(failure: UpdateFailure?) {
        result.complete(failure)
    }
}
