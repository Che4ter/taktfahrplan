package app.taktfahrplan.core.ui

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import app.taktfahrplan.core.designsystem.CategoryColors
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTheme
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Track

/** The colours of a session. Show them together with its [sessionIcon]. */
public typealias SessionColors = CategoryColors

/** The colours of [session] by its kind or its track, as [mode] says. */
@Composable
@ReadOnlyComposable
public fun sessionColors(session: Session, mode: ColorMode): SessionColors =
    sessionColors(session.kind, session.track, mode)

/** The colours for a [kind] or a [track], as [mode] says. Without a track they are neutral in track mode. */
@Composable
@ReadOnlyComposable
public fun sessionColors(kind: SessionKind, track: Track?, mode: ColorMode): SessionColors =
    when (mode) {
        ColorMode.Kind -> kindColors(kind)
        ColorMode.Track -> trackColors(track)
    }

@Composable
@ReadOnlyComposable
private fun kindColors(kind: SessionKind): SessionColors = with(TaktfahrplanTheme.colors.categories) {
    when (kind) {
        SessionKind.MainStage -> green
        SessionKind.Workshop -> pink
        SessionKind.SelfOrganized -> cyan
        SessionKind.Community -> blue
        SessionKind.Tour -> purple
    }
}

@Composable
@ReadOnlyComposable
private fun trackColors(track: Track?): SessionColors = with(TaktfahrplanTheme.colors.categories) {
    when (track) {
        Track.Security -> indigo
        Track.Hardware -> violet
        Track.Science -> teal
        Track.Society -> red
        Track.Community -> green
        Track.Art -> orange
        Track.Entertainment -> sand
        null -> neutral
    }
}

/** The icon that goes with [sessionColors]. Without a track it is the icon of the kind. */
@DrawableRes
public fun sessionIcon(kind: SessionKind, track: Track?, mode: ColorMode): Int =
    if (mode == ColorMode.Track && track != null) trackIcon(track) else kindIcon(kind)

private fun kindIcon(kind: SessionKind) = when (kind) {
    SessionKind.MainStage -> TaktfahrplanIcons.Mic
    SessionKind.Workshop -> TaktfahrplanIcons.Tools
    SessionKind.SelfOrganized -> TaktfahrplanIcons.Groups
    SessionKind.Community -> TaktfahrplanIcons.Forum
    SessionKind.Tour -> TaktfahrplanIcons.Flag
}

private fun trackIcon(track: Track) = when (track) {
    Track.Security -> TaktfahrplanIcons.Lock
    Track.Hardware -> TaktfahrplanIcons.Memory
    Track.Science -> TaktfahrplanIcons.Science
    Track.Society -> TaktfahrplanIcons.Balance
    Track.Community -> TaktfahrplanIcons.Diversity
    Track.Art -> TaktfahrplanIcons.Palette
    Track.Entertainment -> TaktfahrplanIcons.Theater
}

/** The name of a [kind]. */
@StringRes
public fun kindName(kind: SessionKind): Int = when (kind) {
    SessionKind.MainStage -> R.string.kind_main_stage
    SessionKind.Workshop -> R.string.kind_workshop
    SessionKind.SelfOrganized -> R.string.kind_self_organized
    SessionKind.Community -> R.string.kind_community
    SessionKind.Tour -> R.string.kind_tour
}

/** The name of a [track]. */
@StringRes
public fun trackName(track: Track): Int = when (track) {
    Track.Security -> R.string.track_security
    Track.Hardware -> R.string.track_hardware
    Track.Science -> R.string.track_science
    Track.Society -> R.string.track_society
    Track.Community -> R.string.track_community
    Track.Art -> R.string.track_art
    Track.Entertainment -> R.string.track_entertainment
}
