package app.taktfahrplan.feature.schedule

import androidx.compose.runtime.ExperimentalComposeRuntimeApi
import androidx.compose.runtime.RecomposeScope
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.tooling.CompositionObserver
import androidx.compose.runtime.tooling.CompositionRegistrationObserver
import androidx.compose.runtime.tooling.ObservableComposition

/** Lists every scope that is composed after [start]. */
@OptIn(ExperimentalComposeRuntimeApi::class) // reason: the only way to count what is composed
internal class ScopeCounter : CompositionRegistrationObserver, CompositionObserver {
    val entered = mutableListOf<RecomposeScope>()

    fun start() = Recomposer.runningRecomposers.value.forEach { it.observe(this) }

    override fun onCompositionRegistered(composition: ObservableComposition) {
        composition.setObserver(this)
    }

    override fun onCompositionUnregistered(composition: ObservableComposition) = Unit

    override fun onBeginComposition(composition: ObservableComposition) = Unit

    override fun onScopeEnter(scope: RecomposeScope) {
        entered += scope
    }

    override fun onReadInScope(scope: RecomposeScope, value: Any) = Unit

    override fun onScopeExit(scope: RecomposeScope) = Unit

    override fun onEndComposition(composition: ObservableComposition) = Unit

    override fun onScopeInvalidated(scope: RecomposeScope, value: Any?) = Unit

    override fun onScopeDisposed(scope: RecomposeScope) = Unit
}
