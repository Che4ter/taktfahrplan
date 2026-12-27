package app.taktfahrplan.buildlogic

import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult

/** This component and everything it depends on, each once. */
internal fun ResolvedComponentResult.withDependencies(): Set<ResolvedComponentResult> {
    val seen = linkedSetOf(this)
    val open = ArrayDeque(listOf(this))
    while (open.isNotEmpty()) {
        open.removeFirst().dependencies.filterIsInstance<ResolvedDependencyResult>().forEach {
            if (seen.add(it.selected)) open += it.selected
        }
    }
    return seen
}
