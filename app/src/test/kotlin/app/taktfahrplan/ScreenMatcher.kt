package app.taktfahrplan

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading

/**
 * The screen called [title], by what a screen reader calls it or, if that is nothing, by its visible title. A sheet has
 * both, and counts once.
 */
internal fun isScreen(title: String): SemanticsMatcher {
    val isPane = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)
    return isPane or (hasText(title) and isHeading() and !hasAnyAncestor(isPane))
}
