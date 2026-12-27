package app.taktfahrplan.core.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.designsystem.MorphingShapes
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons

/** The gear of every top level screen. It has the same colour wherever it is, although a top bar has one of its own. */
@Composable
public fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface)
    IconButton(onClick, MorphingShapes.iconButton(), modifier, colors = colors) {
        Icon(painterResource(TaktfahrplanIcons.Settings), contentDescription = stringResource(R.string.open_settings))
    }
}
