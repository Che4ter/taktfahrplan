package app.taktfahrplan.feature.now

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.ui.hallName
import kotlinx.coroutines.launch
import app.taktfahrplan.core.ui.R as UiR

/** All rooms to choose from. Closes itself after a choice. */
@OptIn(ExperimentalMaterial3Api::class) // reason: Material has no stable bottom sheet yet
@Composable
internal fun RoomSheet(rooms: RoomChoice, selected: Room?, onSelect: (RoomId) -> Unit, onDismiss: () -> Unit) {
    val sheetState = rememberBottomSheetState(SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismiss, sheetState = sheetState, containerColor = MaterialTheme.colorScheme.surface) {
        RoomSheetContent(
            rooms = rooms,
            selected = selected,
            onSelect = { room ->
                onSelect(room)
                scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
            },
        )
    }
}

@Composable
internal fun RoomSheetContent(rooms: RoomChoice, selected: Room?, onSelect: (RoomId) -> Unit, modifier: Modifier = Modifier) {
    val search = rememberTextFieldState()
    val query = search.text.trim().toString()
    // By the name of the hall too, as signs at the venue show it.
    val halls = rooms.halls.mapNotNull { (hall, inHall) ->
        val name = stringResource(hallName(hall) ?: UiR.string.other_rooms)
        val found = if (name.contains(query, ignoreCase = true)) inHall else inHall.filter { it.name.contains(query, ignoreCase = true) }
        if (found.isEmpty()) null else name to found
    }

    Column(modifier.padding(horizontal = 12.dp)) {
        Text(
            text = stringResource(R.string.room_unknown),
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleLarge,
        )
        TextField(
            state = search,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            placeholder = { Text(stringResource(R.string.room_search), maxLines = 1) },
            leadingIcon = { Icon(painterResource(TaktfahrplanIcons.Search), contentDescription = null) },
            trailingIcon = {
                if (search.text.isNotEmpty()) {
                    IconButton({ search.clearText() }, shape = MaterialTheme.shapes.medium) {
                        Icon(painterResource(TaktfahrplanIcons.Close), stringResource(R.string.room_search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            lineLimits = TextFieldLineLimits.SingleLine,
            shape = MaterialTheme.shapes.medium,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        LazyColumn(Modifier.fillMaxWidth()) {
            if (query.isEmpty() && rooms.recent.isNotEmpty()) {
                // A room can also be in its hall below, so these have keys of their own.
                roomGroup("recent", rooms.recent, selected, onSelect) { stringResource(R.string.rooms_recent) }
            }
            halls.forEach { (name, inHall) -> roomGroup(name, inHall, selected, onSelect) { name } }
            if (halls.isEmpty()) {
                item(key = "none") {
                    Text(stringResource(R.string.rooms_none, query), Modifier.padding(4.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun LazyListScope.roomGroup(
    id: String,
    rooms: List<Room>,
    selected: Room?,
    onSelect: (RoomId) -> Unit,
    title: @Composable () -> String,
) {
    item(key = "group $id", contentType = "group") {
        Text(
            text = title(),
            modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall,
        )
    }
    items(rooms, key = { "$id ${it.id.value}" }, contentType = { "room" }) { room ->
        RoomRow(room, isSelected = room.id == selected?.id, onClick = { onSelect(room.id) })
    }
}

@Composable
private fun RoomRow(room: Room, isSelected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (isSelected) scheme.primary else scheme.surfaceContainer)
            .selectable(isSelected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(room.name, color = if (isSelected) scheme.onPrimary else scheme.onSurface, style = MaterialTheme.typography.bodyLarge)
        if (room.hall == Hall.Unknown) {
            Text(
                text = stringResource(R.string.room_no_walks),
                color = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
