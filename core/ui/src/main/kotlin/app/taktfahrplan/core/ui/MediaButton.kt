package app.taktfahrplan.core.ui

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.MediaState

/**
 * Opens the stream or the recording of a session with the given [state]. Without one of them there is no button.
 * Where a screen can have several of these, the screen reader also needs the [title] of the session.
 */
@Composable
public fun MediaButton(
    state: MediaState,
    modifier: Modifier = Modifier,
    title: String? = null,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
) {
    val (label, url) = when (state) {
        is MediaState.Live -> R.string.stream_watch to state.url
        is MediaState.Recorded -> R.string.recording_watch to state.url
        is MediaState.StreamFrom, MediaState.RecordingPending, MediaState.None -> return
    }
    val text = stringResource(label)
    val uriHandler = LocalUriHandler.current
    Button(
        onClick = { uriHandler.openUri(url) },
        modifier = modifier
            .heightIn(min = 48.dp)
            .semantics { if (title != null) contentDescription = "$text, $title" },
        shape = MaterialTheme.shapes.medium,
        colors = colors,
    ) {
        val size = with(LocalDensity.current) { 24.sp.toDp() }
        Icon(painterResource(TaktfahrplanIcons.Play), contentDescription = null, Modifier.size(size))
        Text(text, Modifier.padding(start = 8.dp))
    }
}

/** What there will be to watch, such as `Stream from 14:20`, or `null` if there is a [MediaButton] or nothing to say. */
@Composable
public fun mediaText(state: MediaState): String? = when (state) {
    is MediaState.StreamFrom -> stringResource(R.string.stream_from, formatTime(state.start))
    MediaState.RecordingPending -> stringResource(R.string.recording_pending)
    is MediaState.Live, is MediaState.Recorded, MediaState.None -> null
}
