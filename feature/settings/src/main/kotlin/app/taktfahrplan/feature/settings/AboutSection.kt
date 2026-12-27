package app.taktfahrplan.feature.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons

/** Where the data in the app comes from. */
private val sources = listOf(
    R.string.settings_source_schedule to "https://fahrplan.events.ccc.de/congress/2026/fahrplan/",
    R.string.settings_source_media to "https://media.ccc.de/c/40c3",
    R.string.settings_source_rooms to "https://40c3.c3nav.de/",
)

/** What the app says about itself. Without a [downloadPage] a store takes care of the app. */
internal class About(val version: String, val downloadPage: String?, val onOpenLicenses: () -> Unit)

/** The part of the settings about the app, without its title. [onNoBrowser] is called if no app opens a link. */
@Composable
internal fun AboutSection(about: About, onNoBrowser: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val open = { url: String ->
        try {
            uriHandler.openUri(url)
        } catch (_: IllegalArgumentException) {
            onNoBrowser()
        }
    }
    Paragraphs(
        stringResource(R.string.settings_version, about.version),
        stringResource(R.string.settings_unofficial),
    )
    if (about.downloadPage != null) {
        Link(stringResource(R.string.settings_download), TaktfahrplanIcons.OpenInNew) { open(about.downloadPage) }
    }
    sources.forEach { (text, url) -> Link(stringResource(text), TaktfahrplanIcons.OpenInNew) { open(url) } }
    Link(stringResource(R.string.settings_licenses), icon = null, about.onOpenLicenses)
}

@Composable
private fun Link(text: String, @DrawableRes icon: Int?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (icon != null) {
            Icon(painterResource(icon), contentDescription = null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
