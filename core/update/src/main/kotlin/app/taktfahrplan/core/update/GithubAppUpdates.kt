package app.taktfahrplan.core.update

import java.io.File
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlinx.coroutines.CancellationException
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

private val checkEvery = 12.hours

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
    private val step = MutableStateFlow<UpdateStep>(UpdateStep.Idle)

    /** Held while files and sessions are used or deleted. */
    private val working = Mutex()

    // Both only change on the main thread.
    private var checking: Job? = null
    private var updating: Job? = null

    override val state: Flow<UpdateState> = combine(store.updates, step) { stored, step ->
        UpdateState(
            enabled = stored.enabled,
            offer = stored.offered?.let {
                Offer(it.versionName, it.size, it.notes, isHidden = it.versionCode == stored.hiddenVersion)
            },
            step = step,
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
        // An age below zero means that the clock was set back.
        val isCurrent = stored.lastCheck != null && clock.now() - stored.lastCheck in Duration.ZERO..checkEvery
        if (!stored.enabled || isCurrent) return
        when (val result = releases.latest()) {
            is LatestResult.Found -> store.setChecked(clock.now(), result.manifest)
            LatestResult.Nothing -> store.setChecked(clock.now(), manifest = null)
            LatestResult.Unreachable -> Unit
        }
    }

    override fun setEnabled(enabled: Boolean) {
        if (!enabled) cancel()
        // A search that is under way would answer the setting from before.
        checking?.cancel()
        checking = scope.launch {
            store.setEnabled(enabled)
            if (enabled) check()
        }
    }

    override fun hideOffer() {
        scope.launch { store.updates.first().offered?.let { store.hide(it.versionCode) } }
    }

    override fun update(allowMetered: Boolean) {
        if (updating?.isActive == true) return
        updating = scope.launch {
            try {
                working.withLock { install(allowMetered) }
            } catch (e: CancellationException) {
                step.value = UpdateStep.Idle
                throw e
            }
        }
    }

    private suspend fun install(allowMetered: Boolean) {
        val release = store.updates.first().offered ?: return
        // Before the download, because Android can end the app when the visitor changes this.
        if (!installer.isAllowed) {
            step.value = UpdateStep.NeedsPermission
            return
        }
        step.value = UpdateStep.Verifying
        val apk = files.find(release) ?: when {
            !allowMetered && isMetered() -> {
                step.value = UpdateStep.NeedsMeteredConsent
                return
            }
            else -> download(release) ?: return
        }
        step.value = UpdateStep.Verifying
        verify(apk, release)?.let {
            files.keepOnly(null)
            fail(it)
            return
        }
        step.value = UpdateStep.Installing
        val failure = installer.install(apk, onConfirm = { step.value = UpdateStep.Confirm(it) })
        if (failure == null) {
            files.keepOnly(null)
            step.value = UpdateStep.Idle
        } else {
            step.value = UpdateStep.Failed(failure)
        }
    }

    private suspend fun download(release: Release): File? {
        step.value = UpdateStep.Downloading(received = 0)
        val result = files.save(release) { target ->
            releases.download(release, target) { step.value = UpdateStep.Downloading(it) }
        }
        return when (result) {
            is SaveResult.Saved -> result.apk
            is SaveResult.Failed -> {
                fail(result.reason)
                null
            }
        }
    }

    private suspend fun fail(reason: UpdateFailure) {
        // The release does not match its description, so that may have been replaced.
        if (reason in setOf(UpdateFailure.Server, UpdateFailure.Damaged, UpdateFailure.Untrusted)) store.forgetCheck()
        step.value = UpdateStep.Failed(reason)
    }

    override fun cancel() {
        updating?.cancel()
        step.value = UpdateStep.Idle
    }

    override fun onReturnToApp() {
        if (step.value == UpdateStep.NeedsPermission && installer.isAllowed) update()
    }

    override fun onSystemScreenOpened(opened: Boolean) {
        if (opened) {
            step.update { if (it is UpdateStep.Confirm) it.copy(isOpened = true) else it }
        } else {
            val job = updating
            job?.cancel()
            scope.launch {
                job?.join()
                step.value = UpdateStep.Failed(UpdateFailure.Blocked)
            }
        }
    }

    /** Waits until nothing goes on any more. */
    internal suspend fun awaitIdle() = listOfNotNull(checking, updating).joinAll()
}
