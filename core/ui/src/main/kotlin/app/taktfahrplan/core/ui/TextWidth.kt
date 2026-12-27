package app.taktfahrplan.core.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp

/** How wide the widest of [texts] is on one line, by default on a button. */
@Composable
public fun widthOf(texts: List<String>, style: TextStyle = MaterialTheme.typography.labelLarge): Dp {
    val measurer = rememberTextMeasurer()
    val widest = texts.maxOf { measurer.measure(it, style).size.width }
    return with(LocalDensity.current) { widest.toDp() }
}
