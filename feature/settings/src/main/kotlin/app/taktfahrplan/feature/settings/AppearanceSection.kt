package app.taktfahrplan.feature.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import app.taktfahrplan.core.model.Appearance

@Composable
internal fun AppearanceSection(selected: Appearance, onChoose: (Appearance) -> Unit) {
    Section(R.string.settings_appearance) {
        Column(Modifier.selectableGroup()) {
            Appearance.entries.forEach { appearance ->
                val name = when (appearance) {
                    Appearance.System -> R.string.settings_appearance_system
                    Appearance.Light -> R.string.settings_appearance_light
                    Appearance.Dark -> R.string.settings_appearance_dark
                }
                Choice(
                    text = AnnotatedString(stringResource(name)),
                    selected = appearance == selected,
                    onClick = { onChoose(appearance) },
                    topic = stringResource(R.string.settings_appearance).takeIf { appearance == Appearance.System },
                )
            }
        }
    }
}
