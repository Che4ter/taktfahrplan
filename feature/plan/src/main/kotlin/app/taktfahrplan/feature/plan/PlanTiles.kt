package app.taktfahrplan.feature.plan

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons

/** What is left to do, as numbers that lead there. Beside each other, or below each other if the labels need the room. */
@Composable
internal fun PlanTiles(
    openCount: Int,
    conflictCount: Int,
    watchLaterCount: Int,
    onOpenShortlist: () -> Unit,
    onShowConflict: () -> Unit,
    onShowWatchLater: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tiles = listOf(
        Tile(
            icon = TaktfahrplanIcons.Checklist,
            count = openCount,
            label = stringResource(R.string.plan_shortlist),
            description = pluralStringResource(R.plurals.plan_shortlist_count, openCount, openCount),
            onClick = dropUnlessResumed(block = onOpenShortlist),
        ),
        Tile(
            icon = TaktfahrplanIcons.Conflict,
            count = conflictCount,
            label = pluralStringResource(R.plurals.plan_conflicts, conflictCount),
            description = pluralStringResource(R.plurals.plan_conflict_count, conflictCount, conflictCount),
            onClick = onShowConflict,
        ),
        Tile(
            icon = TaktfahrplanIcons.Play,
            count = watchLaterCount,
            label = stringResource(R.string.plan_watch_later),
            description = pluralStringResource(R.plurals.plan_watch_later_count, watchLaterCount, watchLaterCount),
            onClick = onShowWatchLater,
        ),
    )
    BoxWithConstraints(modifier) {
        val spacing = Arrangement.spacedBy(6.dp)
        val widest = widthOf(tiles.map { it.label }, MaterialTheme.typography.labelSmall) + TilePadding * 2
        if (widest <= (maxWidth - 12.dp) / tiles.size) {
            Row(horizontalArrangement = spacing) { tiles.forEach { TileButton(it, isWide = false, Modifier.weight(1f)) } }
        } else {
            Column(verticalArrangement = spacing) { tiles.forEach { TileButton(it, isWide = true, Modifier.fillMaxWidth()) } }
        }
    }
}

private val TilePadding = 10.dp

private class Tile(
    @param:DrawableRes val icon: Int,
    val count: Int,
    val label: String,
    val description: String,
    val onClick: () -> Unit,
)

@Composable
private fun TileButton(tile: Tile, isWide: Boolean, modifier: Modifier = Modifier) {
    val isEnabled = tile.count > 0
    Surface(
        onClick = tile.onClick,
        modifier = modifier.semantics {
            role = Role.Button
            contentDescription = tile.description
        },
        enabled = isEnabled,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = with(MaterialTheme.colorScheme) { if (isEnabled) onSurface else onSurfaceVariant },
    ) {
        val number = @Composable {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(tile.icon), contentDescription = null)
                Text(tile.count.toString(), style = MaterialTheme.typography.titleMedium)
            }
        }
        val label = @Composable { Text(tile.label, style = MaterialTheme.typography.labelSmall) }
        val content = Modifier.heightIn(min = 48.dp).padding(TilePadding).clearAndSetSemantics {}
        if (isWide) {
            Row(content, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                number()
                label()
            }
        } else {
            Column(content, Arrangement.spacedBy(2.dp)) {
                number()
                label()
            }
        }
    }
}
