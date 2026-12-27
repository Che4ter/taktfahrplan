package app.taktfahrplan.core.update

import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private val checkEvery = 15.minutes

/** Updates from the [releases] of a GitHub repository. Lives as long as the process, like its [scope]. */
internal class GithubAppUpdates(
    private val releases: GithubReleases,
    private val store: UpdateStore,
    private val files: ApkFiles,
    private val verify: suspend (apk: File, release: Release) -> UpdateFailure?,
    private val installer: ApkInstaller,
    private val isMetered: () -> Boolean,
    private val installedVersionCode: Long,
    private val sdk: Int,
    private val scope: CoroutineScope,
    private val clock: Clock,
    override val downloadPage: String,
) : AppUpdates {
    private val progress = MutableStateFlow(Progress(attempt = null, UpdateStep.Idle))
    private val search = MutableStateFlow(UpdateSearch.None)

    /** Held while files and sessions are used or deleted. */
    private val working = Mutex()

    // Both only change on the main thread.
    private var checking: Job? = null
    private var updating: Job? = null

    override val state: Flow<UpdateState> = combine(store.updates, progress, search) { stored, progress, search ->
        UpdateState(
            enabled = stored.enabled,
            offer = stored.offered?.let {
                Offer(it.versionName, it.size, it.notes, isHidden = it.versionCode == stored.hiddenVersion)
            },
            step = progress.step,
            search = search,
        )
    }

    private val StoredUpdates.offered: Release?
        get() = release?.takeIf { enabled && it.isUpdateFor(installedVersionCode, sdk) }

    override fun checkIfDue() {
        if (checking?.isActive == true) return
        checking = scope.launch {
            deleteLeftovers()
            check()
        }
    }

    private suspend fun deleteLeftovers() {
        // An update that is running takes care of its own files.
        if (!working.tryLock()) return
        try {
            files.keepOnly(store.updates.first().offered)
            installer.abandonIncomplete()
        } finally {
            working.unlock()
        }
    }

    private suspend fun check() {
        val stored = store.updates.first()
        if (!stored.enabled || isRecent(stored.lastCheck) || isRecent(stored.lastFailure)) return
        // What the visitor searched for earlier may not be true any more.
        search.value = UpdateSearch.None
        ask()
    }

    /** Returns whether there was an answer. */
    private suspend fun ask(): Boolean {
        when (val result = releases.latest()) {
            is LatestResult.Found -> store.setChecked(clock.now(), result.manifest)
            LatestResult.Nothing -> store.setChecked(clock.now(), manifest = null)
            LatestResult.Unreachable -> {
                store.setFailed(clock.now())
                return false
            }
        }
        return true
    }

    /** An age below zero means that the clock was set back, and then [time] says nothing. */
    private fun isRecent(time: Instant?): Boolean = time != null && clock.now() - time in Duration.ZERO..checkEvery

    override fun searchNow() {
        if (search.value == UpdateSearch.Searching) return
        checking?.cancel()
        search.value = UpdateSearch.Searching
        checking = scope.launch {
            search.value = when {
                !store.updates.first().enabled -> UpdateSearch.None
                !ask() -> UpdateSearch.Failed
                store.updates.first().offered == null -> UpdateSearch.UpToDate
                else -> UpdateSearch.None
            }
        }
    }

    override fun setEnabled(enabled: Boolean) {
        if (!enabled) cancel()
        // A search that is under way would answer the setting from before.
        checking?.cancel()
        search.value = UpdateSearch.None
        checking = scope.launch {
            store.setEnabled(enabled)
            if (enabled) check()
        }
    }

    override fun hideOffer() {
        scope.launch { store.updates.first().offered?.let { store.hide(it.versionCode) } }
    }

    override fun update(allowMetered: Boolean) = attempt { release -> load(release, allowMetered) }

    override fun install() = attempt { release -> install(release) }

    /** Runs [action] on the version on offer, unless another one is at work. */
    private fun attempt(action: suspend Attempt.(Release) -> Unit) {
        // Asks the step and not the job, which can live a moment longer than the step that the visitor answers.
        if (progress.value.step.isWork) return
        updating?.cancel()
        val attempt = Attempt()
        progress.update { Progress(attempt, it.step) }
        updating = scope.launch {
            working.withLock { store.updates.first().offered?.let { attempt.action(it) } }
        }
    }

    private suspend fun Attempt.load(release: Release, allowMetered: Boolean) {
        // Before the download, because Android can end the app when the visitor changes this.
        if (!installer.isAllowed) return show(UpdateStep.NeedsPermission)
        show(UpdateStep.Verifying)
        val apk = files.find(release) ?: when {
            !allowMetered && isMetered() -> return show(UpdateStep.NeedsMeteredConsent)
            else -> download(release) ?: return
        }
        show(UpdateStep.Verifying)
        val failure = verify(apk, release)
        if (failure == null) show(UpdateStep.Ready) else fail(failure)
    }

    private suspend fun Attempt.install(release: Release) {
        if (!installer.isAllowed) return show(UpdateStep.NeedsPermission)
        show(UpdateStep.Verifying)
        // The file can have waited for a long time, so everything is checked again. There can be a newer release by now.
        val apk = files.find(release) ?: return load(release, allowMetered = false)
        verify(apk, release)?.let { return fail(it) }
        show(UpdateStep.Installing)
        val failure = installer.install(apk, onConfirm = { show(UpdateStep.Confirm(it)) })
        if (failure != null) return fail(failure)
        files.keepOnly(null)
        show(UpdateStep.Idle)
    }

    private suspend fun Attempt.download(release: Release): File? {
        show(UpdateStep.Downloading(received = 0))
        val result = files.save(release) { target ->
            releases.download(release, target) { show(UpdateStep.Downloading(it)) }
        }
        return when (result) {
            is SaveResult.Saved -> result.apk
            is SaveResult.Failed -> {
                fail(result.reason)
                null
            }
        }
    }

    private suspend fun Attempt.fail(reason: UpdateFailure) {
        if (reason == UpdateFailure.Damaged || reason == UpdateFailure.Untrusted) files.keepOnly(null)
        // The release does not match its description, so that may have been replaced.
        if (reason in setOf(UpdateFailure.Server, UpdateFailure.Damaged, UpdateFailure.Untrusted)) store.setFailed(clock.now())
        show(UpdateStep.Failed(reason))
    }

    override fun cancel() = giveUp(UpdateStep.Idle)

    /** Stops what is running and shows [step], whatever the stopped attempt still has to say. */
    private fun giveUp(step: UpdateStep) {
        progress.value = Progress(attempt = null, step)
        updating?.cancel()
    }

    override fun onReturnToApp() {
        if (progress.value.step == UpdateStep.NeedsPermission && installer.isAllowed) update()
    }

    override fun onSystemScreenOpened(opened: Boolean) {
        if (!opened) return giveUp(UpdateStep.Failed(UpdateFailure.Blocked))
        progress.update {
            if (it.step is UpdateStep.Confirm) Progress(it.attempt, it.step.copy(isOpened = true)) else it
        }
    }

    /** One tap of the visitor and what follows from it. */
    private inner class Attempt {
        /** Changes nothing if this attempt was given up, because another one can be running by now. */
        fun show(step: UpdateStep) = progress.update { if (it.attempt === this) Progress(this, step) else it }
    }

    private val UpdateStep.isWork: Boolean
        get() = when (this) {
            is UpdateStep.Downloading, UpdateStep.Verifying, UpdateStep.Installing, is UpdateStep.Confirm -> true
            UpdateStep.Idle, UpdateStep.NeedsPermission, UpdateStep.NeedsMeteredConsent, UpdateStep.Ready -> false
            is UpdateStep.Failed -> false
        }

    private class Progress(val attempt: Attempt?, val step: UpdateStep)

    /** Waits until nothing goes on any more. */
    internal suspend fun awaitIdle() = listOfNotNull(checking, updating).joinAll()
}
