package app.taktfahrplan.feature.plan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.taktfahrplan.core.designsystem.MorphingShapes
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.ui.R as UiR

/** Offers what brings something into the plan from outside the schedule. */
@Composable
internal fun AddButton(onAddOwn: () -> Unit, onImport: () -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    fun choose(action: () -> Unit) {
        isOpen = false
        action()
    }
    Box {
        IconButton(
            onClick = { isOpen = true },
            shapes = MorphingShapes.iconButton(),
            colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurface),
        ) {
            Icon(painterResource(TaktfahrplanIcons.Add), stringResource(R.string.plan_add))
        }
        DropdownMenuPopup(isOpen, onDismissRequest = { isOpen = false }) {
            DropdownMenuGroup(
                shapes = MenuDefaults.groupShapes(MaterialTheme.shapes.large),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                AddItem(stringResource(R.string.plan_add_own), TaktfahrplanIcons.Edit) { choose(onAddOwn) }
                AddItem(stringResource(UiR.string.import_events), TaktfahrplanIcons.Download) { choose(onImport) }
            }
        }
    }
}

@Composable
private fun AddItem(name: String, @DrawableRes icon: Int, onClick: () -> Unit) = DropdownMenuItem(
    onClick = onClick,
    text = { Text(name) },
    shape = MaterialTheme.shapes.medium,
    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
)
