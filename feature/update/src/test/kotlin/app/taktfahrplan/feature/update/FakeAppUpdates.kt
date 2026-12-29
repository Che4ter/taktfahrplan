package app.taktfahrplan.feature.update

import app.taktfahrplan.core.model.LocalizedText
import app.taktfahrplan.core.update.AppUpdates
import app.taktfahrplan.core.update.Offer
import app.taktfahrplan.core.update.UpdateState
import app.taktfahrplan.core.update.UpdateStep
import kotlinx.coroutines.flow.MutableStateFlow

internal val offer = Offer(
    versionName = "0.0.6",
    size = 12_400_000,
    notes = LocalizedText(
        de = "Erinnerungen vor jedem Event in deinem Plan. Der Kalender öffnet sich schneller und behält beim Wechsel " +
            "seinen Zoom. Dazu kleinere Korrekturen.",
        en = "Reminders before every event in your plan. The calendar opens faster and keeps its zoom when you switch. " +
            "A few smaller fixes as well.",
    ),
    isHidden = false,
)

/** Shows what the test sets and notes down what it was asked for. */
internal class FakeAppUpdates(state: UpdateState = UpdateState(enabled = true, offer)) : AppUpdates {
    override val downloadPage = "https://example.org/releases"
    override val state = MutableStateFlow(state)
    val calls = mutableListOf<String>()

    fun step(step: UpdateStep) {
        state.value = state.value.copy(step = step)
    }

    override fun checkIfDue() {
        calls += "check"
    }

    override fun searchNow() {
        calls += "search"
    }

    override fun setEnabled(enabled: Boolean) {
        calls += "enabled $enabled"
    }

    override fun setTestVersions(wanted: Boolean) {
        calls += "test versions $wanted"
    }

    override fun hideOffer() {
        calls += "hide"
    }

    override fun update(allowMetered: Boolean) {
        calls += "update $allowMetered"
    }

    override fun install() {
        calls += "install"
    }

    override fun cancel() {
        calls += "cancel"
    }

    override fun onReturnToApp() {
        calls += "return"
    }

    override fun onSystemScreenOpened(opened: Boolean) {
        calls += "opened $opened"
        val step = state.value.step
        if (opened && step is UpdateStep.Confirm) step(step.copy(isOpened = true))
    }
}
