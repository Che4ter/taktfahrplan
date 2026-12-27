package app.taktfahrplan.feature.event

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.Room
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.ui.FirstStartFailed
import app.taktfahrplan.core.ui.MediaButton
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.ScheduleLoading
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.changeText
import app.taktfahrplan.core.ui.dayText
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.ui.isWebUrl
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.mediaText
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.rememberReportingUriHandler
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.withStrongPlace
import java.util.Locale
import app.taktfahrplan.core.ui.R as UiR

/** Keeps lines at a length that reads well in a wide pane. */
internal val MaxTextWidth = 560.dp

@Composable
internal fun EventScreen(
    uiState: EventUiState,
    onRetry: () -> Unit,
    onPick: (PickState) -> Unit,
    onUndo: () -> Unit,
    onChangeShown: (PickChange) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onShare: (title: String, text: String) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val content = uiState as? EventUiState.Content
    // Up here, so that the position outlives the moment without content after a restart.
    val scrollState = rememberScrollState()
    val snackbars = remember { SnackbarHostState() }
    val uriHandler = rememberReportingUriHandler(snackbars)
    Scaffold(
        modifier = modifier,
        topBar = { EventTopBar(content, onShare, onBack) },
        bottomBar = { if (content != null) EventPickBar(content, onPick) },
        snackbarHost = { PickSnackbarHost(content?.lastChange, onUndo, onChangeShown, hostState = snackbars) },
    ) { padding ->
        when (uiState) {
            EventUiState.Loading -> Centered(Modifier.padding(padding)) { ScheduleLoading() }
            is EventUiState.NotLoaded -> Centered(Modifier.padding(padding)) {
                FirstStartFailed(uiState.error, uiState.retrying, onRetry, Modifier.verticalScroll(rememberScrollState()))
            }
            EventUiState.NotFound -> Notice(stringResource(R.string.event_not_found), Modifier.padding(padding))
            is EventUiState.Content -> CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                EventContent(uiState, scrollState, padding, onOpenSession)
            }
        }
    }
}

@Composable
private fun EventTopBar(
    content: EventUiState.Content?,
    onShare: (title: String, text: String) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = content?.let { sessionColors(it.session, it.colorMode) }
    val container = colors?.container ?: MaterialTheme.colorScheme.surface
    val onContainer = colors?.onContainer ?: MaterialTheme.colorScheme.onSurface
    TopAppBar(
        // The title is part of the content, where it has room for several lines.
        title = {},
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = dropUnlessResumed(block = onBack), shape = MaterialTheme.shapes.medium) {
                    Icon(painterResource(TaktfahrplanIcons.ArrowBack), stringResource(R.string.event_back))
                }
            }
        },
        actions = {
            if (content != null) {
                val text = shareText(content.session, content.room)
                IconButton(
                    onClick = dropUnlessResumed { onShare(content.session.title, text) },
                    shape = MaterialTheme.shapes.medium,
                ) {
                    Icon(painterResource(TaktfahrplanIcons.Share), stringResource(R.string.event_share))
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = container,
            scrolledContainerColor = container,
            navigationIconContentColor = onContainer,
            actionIconContentColor = onContainer,
        ),
    )
}

@Composable
private fun EventPickBar(content: EventUiState.Content, onPick: (PickState) -> Unit) {
    val session = content.session
    val pick = content.pick
    val options = when {
        // Nobody can plan a cancelled session, but whoever has can take it out.
        session.cancelled -> listOfNotNull(pick)
        else -> PickState.entries.filter {
            it != PickState.WatchLater || session.recordingPlanned || pick == PickState.WatchLater
        }
    }
    if (options.isNotEmpty()) PickBar(pick, options, onPick)
}

@Composable
private fun Centered(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

@Composable
private fun Notice(text: String, modifier: Modifier = Modifier) {
    Centered(modifier.padding(24.dp)) {
        Text(
            text = text,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun EventContent(
    content: EventUiState.Content,
    scrollState: ScrollState,
    padding: PaddingValues,
    onOpenSession: (SessionId) -> Unit,
) {
    val session = content.session
    val direction = LocalLayoutDirection.current
    val sides = PaddingValues(
        start = padding.calculateStartPadding(direction) + 16.dp,
        end = padding.calculateEndPadding(direction) + 16.dp,
    )
    Column(
        Modifier
            .fillMaxSize()
            .padding(VerticalPadding(padding))
            .verticalScroll(scrollState),
    ) {
        if (session.cancelled) CancelledBanner(sides)
        Header(session, sessionColors(session, content.colorMode), sessionIcon(session.kind, session.track, content.colorMode), sides)
        Column(
            modifier = Modifier.padding(sides).padding(vertical = 16.dp).widthIn(max = MaxTextWidth),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MediaButton(content.media)
            Facts(content, onOpenSession)
            if (content.overlaps.isNotEmpty()) Overlaps(content.overlaps)
            Texts(if (LocalLocale.current.language == "de") content.germanTexts else content.englishTexts)
            if (isWebUrl(session.hubUrl)) HubLink(session.hubUrl)
        }
    }
}

/**
 * Leaves out the sides, which the colours of the header fill. It reads [padding] during layout, because during
 * composition the height of the bottom bar is not known yet, and a wrong height would cut a restored scroll position.
 */
private class VerticalPadding(padding: PaddingValues) : PaddingValues by padding {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp

    override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
}

@Composable
private fun CancelledBanner(sides: PaddingValues) {
    Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.error) {
        IconLine(TaktfahrplanIcons.Cancelled, Modifier.padding(sides).padding(vertical = 12.dp)) {
            Text(stringResource(R.string.event_cancelled), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun Header(session: Session, colors: SessionColors, @DrawableRes icon: Int, sides: PaddingValues) {
    Box(Modifier.fillMaxWidth().background(colors.container)) {
        Column(
            modifier = Modifier.padding(sides).padding(top = if (session.cancelled) 12.dp else 4.dp, bottom = 16.dp).widthIn(max = MaxTextWidth),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val category = listOfNotNull(
                stringResource(kindName(session.kind)),
                session.track?.let { stringResource(trackName(it)) },
            ).joinToString(" · ")
            IconLine(icon, color = colors.onContainer) { Text(category, style = MaterialTheme.typography.labelMedium) }
            Text(
                // The feed does not name the language of the title. The first one of the session is the best guess.
                text = AnnotatedString(session.title).inLanguage(session.languages.firstOrNull()),
                modifier = Modifier.semantics { heading() },
                color = colors.onContainer,
                textDecoration = if (session.cancelled) TextDecoration.LineThrough else null,
                style = MaterialTheme.typography.headlineLarge,
            )
            if (session.speakers.isNotEmpty()) {
                Text(session.speakers.joinToString(), color = colors.onContainerVariant, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun Facts(content: EventUiState.Content, onOpenSession: (SessionId) -> Unit) {
    val session = content.session
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val change = content.change?.let { changeText(it) }
        val isOnlyPlace = content.change?.change is PlanChange.RoomChanged
        Fact(TaktfahrplanIcons.Schedule, whenText(session), detail = change.takeUnless { isOnlyPlace })
        val place = placeText(content.room, session.locationText)
        IconLine(TaktfahrplanIcons.Place) {
            Column {
                Text(withStrongPlace(place, place), Modifier.speaksPlace(place), style = MaterialTheme.typography.bodyLarge)
                change.takeIf { isOnlyPlace }?.let { Detail(it) }
            }
        }
        when {
            session.cancelled || content.media is MediaState.Recorded || content.media == MediaState.RecordingPending -> Unit
            session.recordingPlanned -> Fact(TaktfahrplanIcons.Recording, stringResource(R.string.event_recording_planned))
            // Elsewhere nobody expects a recording.
            session.kind == SessionKind.MainStage ->
                Fact(TaktfahrplanIcons.NotRecorded, stringResource(UiR.string.session_not_recorded))
        }
        mediaText(content.media)?.let { Fact(TaktfahrplanIcons.Play, it) }
        Languages(session)
        if (content.repeats.isNotEmpty()) Repeats(content.repeats, onOpenSession)
    }
}

@Composable
private fun Fact(@DrawableRes icon: Int, text: String, detail: String? = null) {
    IconLine(icon) {
        Column {
            Text(text, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Detail(it) }
        }
    }
}

@Composable
private fun Detail(text: String) {
    Text(text, Modifier.speaksPlace(text), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

/** An icon beside the first line of [content]. It grows with the text and says nothing that the text does not. */
@Composable
private fun IconLine(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
    content: @Composable () -> Unit,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(iconSize()), tint = color)
        CompositionLocalProvider(LocalContentColor provides color, content = content)
    }
}

@Composable
private fun iconSize(): Dp = with(LocalDensity.current) { 21.sp.toDp() }

@Composable
private fun Languages(session: Session) {
    val languages = languageNames(session.languages)
    val interpretation = languageNames(session.interpretation)
    if (languages.isEmpty() && interpretation.isEmpty()) return
    IconLine(TaktfahrplanIcons.Translate) {
        Column {
            if (languages.isNotEmpty()) {
                Text(languages, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
            }
            if (interpretation.isNotEmpty()) {
                Detail(stringResource(R.string.event_interpretation, interpretation))
            }
        }
    }
}

/** The names of the [languages], without codes that are not well-formed. */
@Composable
private fun languageNames(languages: List<String>): String {
    val locale = LocalLocale.current.platformLocale
    return remember(languages, locale) {
        languages.map { Locale.forLanguageTag(it).getDisplayLanguage(locale) }.filter { it.isNotEmpty() }.joinToString()
    }
}

@Composable
private fun Repeats(repeats: List<Session>, onOpenSession: (SessionId) -> Unit) {
    IconLine(TaktfahrplanIcons.Repeat) {
        Column {
            Text(stringResource(R.string.event_repeats), fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                repeats.forEach { repeat ->
                    FilledTonalButton(
                        onClick = dropUnlessResumed { onOpenSession(repeat.id) },
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Text(weekdayText(repeat.start) + " " + formatTime(repeat.start))
                    }
                }
            }
        }
    }
}

@Composable
private fun Overlaps(overlaps: List<Overlap>) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.event_overlaps), style = MaterialTheme.typography.titleSmall)
            overlaps.forEach {
                Text(
                    text = stringResource(R.string.event_overlap, timeRangeText(it.start, it.end), it.title),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun Texts(texts: EventTexts) {
    if (texts.abstract == null && texts.description == null) return
    val style = MaterialTheme.typography.bodyLarge
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (texts.abstract != null) Text(texts.abstract, fontWeight = FontWeight.Medium, style = style)
            if (texts.description != null) Text(texts.description, style = style)
        }
    }
}

@Composable
private fun HubLink(url: String) {
    val uriHandler = LocalUriHandler.current
    FilledTonalButton(onClick = { uriHandler.openUri(url) }, shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.OpenInNew), contentDescription = null, Modifier.size(iconSize()))
        Text(stringResource(R.string.event_open_in_hub), Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun whenText(session: Session): String =
    stringResource(R.string.event_when, dayText(session.start), timeRangeText(session.start, session.end))

@Composable
private fun shareText(session: Session, room: Room?): String = listOfNotNull(
    session.title,
    stringResource(R.string.event_cancelled).takeIf { session.cancelled },
    whenText(session),
    placeText(room, session.locationText),
    session.hubUrl.takeIf(::isWebUrl),
).joinToString("\n")
