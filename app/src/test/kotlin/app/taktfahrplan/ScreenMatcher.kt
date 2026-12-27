package app.taktfahrplan

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading

/** The screen called [title], by its visible title or, if it has none, by what a screen reader calls it. */
internal fun isScreen(title: String): SemanticsMatcher =
    (hasText(title) and isHeading()) or SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)
