package app.taktfahrplan.core.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons

/** The gear in the top bar of every top level screen. */
@Composable
public fun SettingsButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier, shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.Settings), contentDescription = stringResource(R.string.open_settings))
    }
}
