package app.taktfahrplan.feature.now

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.Hall
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.RoomId
import app.taktfahrplan.core.ui.ContentSheet
import app.taktfahrplan.core.ui.SheetTitle
import app.taktfahrplan.core.ui.hallName
import app.taktfahrplan.core.ui.rememberClosableSheet
import app.taktfahrplan.core.ui.R as UiR

/** All rooms to choose from. Closes itself after a choice, and for a stream too, so that nothing covers a message about it. */
@Composable
internal fun RoomSheet(rooms: RoomChoice, selected: Room?, onSelect: (RoomId) -> Unit, onDismiss: () -> Unit) {
    val sheet = rememberClosableSheet()
    // The window of the sheet has a handler of its own, which fails without a browser.
    val uriHandler = LocalUriHandler.current
    ContentSheet(sheet, onDismiss) {
        RoomSheetContent(
            rooms = rooms,
            selected = selected,
            onSelect = { room ->
                onSelect(room)
                sheet.close(onDismiss)
            },
            onOpenStream = { page ->
                uriHandler.openUri(page)
                sheet.close(onDismiss)
            },
        )
    }
}

@Composable
internal fun RoomSheetContent(
    rooms: RoomChoice,
    selected: Room?,
    onSelect: (RoomId) -> Unit,
    onOpenStream: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val search = rememberTextFieldState()
    val name = stringResource(R.string.room_search)
    val keyboard = LocalSoftwareKeyboardController.current
    val query = search.text.trim().toString()
    // By the name of the hall too, as signs at the venue show it.
    val halls = rooms.halls.mapNotNull { (hall, inHall) ->
        val name = stringResource(hallName(hall) ?: UiR.string.other_rooms)
        val found = if (name.contains(query, ignoreCase = true)) inHall else inHall.filter { it.name.contains(query, ignoreCase = true) }
        if (found.isEmpty()) null else name to found
    }

    Column(modifier.padding(horizontal = 12.dp)) {
        SheetTitle(stringResource(R.string.room_unknown), Modifier.padding(horizontal = 4.dp))
        TextField(
            state = search,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).semantics { contentDescription = name },
            placeholder = { Text(name, maxLines = 1) },
            leadingIcon = { Icon(painterResource(TaktfahrplanIcons.Search), contentDescription = null) },
            trailingIcon = {
                if (search.text.isNotEmpty()) {
                    IconButton({ search.clearText() }, shape = MaterialTheme.shapes.medium) {
                        Icon(painterResource(TaktfahrplanIcons.Close), stringResource(R.string.room_search_clear))
                    }
                }
            },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { keyboard?.hide() },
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
                roomGroup("recent", rooms.recent, rooms.streams, selected, onSelect, onOpenStream) { stringResource(R.string.rooms_recent) }
            }
            halls.forEach { (name, inHall) -> roomGroup(name, inHall, rooms.streams, selected, onSelect, onOpenStream) { name } }
            if (halls.isEmpty()) {
                item(key = "none") {
                    Text(
                        text = stringResource(R.string.rooms_none, query),
                        modifier = Modifier.padding(4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.roomGroup(
    id: String,
    rooms: List<Room>,
    streams: Map<RoomId, String>,
    selected: Room?,
    onSelect: (RoomId) -> Unit,
    onOpenStream: (String) -> Unit,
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
        RoomRow(
            room = room,
            isSelected = room.id == selected?.id,
            onClick = { onSelect(room.id) },
            onOpenStream = streams[room.id]?.let { page -> { onOpenStream(page) } },
        )
    }
}

/** With a button of its own for the stream if there is one, because a tap on the room chooses it. */
@Composable
private fun RoomRow(room: Room, isSelected: Boolean, onClick: () -> Unit, onOpenStream: (() -> Unit)?) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 3.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (isSelected) scheme.primary else scheme.surfaceContainer),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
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
        if (onOpenStream != null) {
            IconButton(onOpenStream, shape = MaterialTheme.shapes.medium) {
                Icon(
                    painter = painterResource(TaktfahrplanIcons.Play),
                    contentDescription = stringResource(UiR.string.stream_watch) + ", " + room.name,
                    tint = if (isSelected) scheme.onPrimary else scheme.onSurface,
                )
            }
        }
    }
}
