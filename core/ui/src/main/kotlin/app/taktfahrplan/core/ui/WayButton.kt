package app.taktfahrplan.core.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.Way

/** Shows a way in whatever app can do that. Every button and menu entry for it ends here. */
public val LocalShowWay: ProvidableCompositionLocal<(Way) -> Unit> = staticCompositionLocalOf { {} }

/**
 * Shows the [way]. Without one there is no button. Where a screen can have several of these, the screen reader also needs
 * the [title] of the session. Beside a place [isShort] is enough, there the screen reader still says all of it.
 */
@Composable
public fun WayButton(
    way: Way?,
    modifier: Modifier = Modifier,
    title: String? = null,
    isShort: Boolean = false,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
) {
    if (way == null) return
    val text = stringResource(R.string.way_show)
    val showWay = LocalShowWay.current
    FilledTonalButton(
        onClick = { showWay(way) },
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { if (title != null || isShort) contentDescription = listOfNotNull(text, title).joinToString() },
        shape = MaterialTheme.shapes.medium,
        colors = colors,
        contentPadding = if (isShort) PaddingValues(horizontal = 16.dp) else ButtonDefaults.ContentPadding,
    ) {
        val size = with(LocalDensity.current) { 24.sp.toDp() }
        Icon(painterResource(TaktfahrplanIcons.Walk), contentDescription = null, Modifier.size(size))
        Text(if (isShort) stringResource(R.string.way) else text, Modifier.padding(start = 8.dp))
    }
}
