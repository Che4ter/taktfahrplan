package app.taktfahrplan.core.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons

/**
 * Marks a session as watched and takes the mark off again. An outline until then, so that it stays behind the way to the
 * recording. Where a screen can have several of these, the screen reader also needs the [title] of the session.
 */
@Composable
public fun WatchedButton(
    isWatched: Boolean,
    onSetWatched: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val text = stringResource(R.string.watched)
    ToggleButton(
        checked = isWatched,
        onCheckedChange = onSetWatched,
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { if (title != null) contentDescription = "$text, $title" },
        shapes = MaterialTheme.shapes.run { ToggleButtonShapes(shape = medium, pressedShape = small, checkedShape = medium) },
        colors = ToggleButtonDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = scheme.onSurface,
            checkedContainerColor = scheme.secondaryContainer,
            checkedContentColor = scheme.onSecondaryContainer,
        ),
        border = BorderStroke(1.dp, scheme.outline).takeIf { !isWatched },
    ) {
        val size = with(LocalDensity.current) { 24.sp.toDp() }
        Icon(painterResource(TaktfahrplanIcons.Done), contentDescription = null, Modifier.size(size))
        Text(text, Modifier.padding(start = 8.dp))
    }
}
