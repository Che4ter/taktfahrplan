package app.taktfahrplan.feature.event

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.LocalSheet
import app.taktfahrplan.core.designsystem.SheetHandle
import app.taktfahrplan.core.designsystem.SheetScaffold
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.model.MediaState
import app.taktfahrplan.core.model.PickChange
import app.taktfahrplan.core.model.PickState
import app.taktfahrplan.core.model.PlanChange
import app.taktfahrplan.core.model.PlanItem
import app.taktfahrplan.core.model.Session
import app.taktfahrplan.core.model.SessionId
import app.taktfahrplan.core.model.SessionKind
import app.taktfahrplan.core.model.Way
import app.taktfahrplan.core.model.wayTo
import app.taktfahrplan.core.model.isSigned
import app.taktfahrplan.core.ui.EmptyState
import app.taktfahrplan.core.model.end
import app.taktfahrplan.core.model.start
import app.taktfahrplan.core.model.title
import app.taktfahrplan.core.ui.FirstStartFailed
import app.taktfahrplan.core.ui.MediaButton
import app.taktfahrplan.core.ui.PickReport
import app.taktfahrplan.core.ui.PickSnackbarHost
import app.taktfahrplan.core.ui.ScheduleLoading
import app.taktfahrplan.core.ui.SessionColors
import app.taktfahrplan.core.ui.WatchedButton
import app.taktfahrplan.core.ui.WayButton
import app.taktfahrplan.core.ui.changeText
import app.taktfahrplan.core.ui.formatTime
import app.taktfahrplan.core.ui.hasButton
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.ui.isHubUrl
import app.taktfahrplan.core.ui.kindName
import app.taktfahrplan.core.ui.languageNames
import app.taktfahrplan.core.ui.mediaText
import app.taktfahrplan.core.ui.openInBrowser
import app.taktfahrplan.core.ui.placeText
import app.taktfahrplan.core.ui.rememberReportingUriHandler
import app.taktfahrplan.core.ui.sessionColors
import app.taktfahrplan.core.ui.sessionIcon
import app.taktfahrplan.core.ui.speaksPlace
import app.taktfahrplan.core.ui.timeRangeText
import app.taktfahrplan.core.ui.trackName
import app.taktfahrplan.core.ui.weekdayText
import app.taktfahrplan.core.ui.whenText
import app.taktfahrplan.core.ui.withStrongPlace
import app.taktfahrplan.core.ui.R as UiR

/** Keeps lines at a length that reads well in a wide pane. */
internal val MaxTextWidth = 560.dp

@Composable
internal fun EventScreen(
    uiState: EventUiState,
    onRetry: () -> Unit,
    onPick: (PickState) -> Unit,
    onSetWatched: (Boolean) -> Unit,
    onUndo: () -> Unit,
    onChangeShown: (PickChange) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    onShare: (EventUiState.Content) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    report: PickReport? = null,
) {
    val content = uiState as? EventUiState.Content
    // Up here, so that the position outlives the moment without content after a restart.
    val scrollState = rememberScrollState()
    val snackbars = remember { SnackbarHostState() }
    val uriHandler = rememberReportingUriHandler(snackbars)
    val sheet = LocalSheet.current
    if (sheet != null) {
        val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
        val hasPickBar = content != null && pickOptions(content).isNotEmpty()
        SheetScaffold(
            title = content?.session?.title,
            header = { EventSheetHead(content, sides, onShare, onBack.takeIf { sheet.hasPrevious }) },
            bottomBar = { if (content != null) EventPickBar(content, onPick) },
            snackbarHost = { PickSnackbarHost(content?.lastChange, onUndo, onChangeShown, hostState = snackbars, report = report) },
            modifier = modifier,
        ) {
            val below = if (hasPickBar) Modifier else Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom))
            when (uiState) {
                EventUiState.Loading -> Centered(below.height(SheetNoticeHeight)) { ScheduleLoading() }
                is EventUiState.NotLoaded -> Centered(below.heightIn(min = SheetNoticeHeight)) {
                    FirstStartFailed(uiState.error, uiState.retrying, onRetry, Modifier.verticalScroll(rememberScrollState()))
                }
                EventUiState.NotFound -> NotFound(below.height(SheetNoticeHeight))
                is EventUiState.Content -> CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    EventContent(uiState, sides, onSetWatched, onOpenSession, below.verticalScroll(scrollState), isInSheet = true)
                }
            }
        }
        return
    }
    Scaffold(
        modifier = modifier,
        topBar = { EventTopBar(content, onShare, onBack) },
        bottomBar = { if (content != null) EventPickBar(content, onPick) },
        snackbarHost = { PickSnackbarHost(content?.lastChange, onUndo, onChangeShown, hostState = snackbars) },
    ) { padding ->
        when (uiState) {
            EventUiState.Loading -> Centered(Modifier.fillMaxSize().padding(padding)) { ScheduleLoading() }
            is EventUiState.NotLoaded -> Centered(Modifier.fillMaxSize().padding(padding)) {
                FirstStartFailed(uiState.error, uiState.retrying, onRetry, Modifier.verticalScroll(rememberScrollState()))
            }
            EventUiState.NotFound -> NotFound(Modifier.fillMaxSize().padding(padding))
            is EventUiState.Content -> CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                EventContent(
                    uiState, padding, onSetWatched, onOpenSession,
                    Modifier.fillMaxSize().padding(VerticalPadding(padding)).verticalScroll(scrollState),
                )
            }
        }
    }
}

private val SheetNoticeHeight = 240.dp

/** Stays at the top of the sheet, so that its handle and the kind of the session are always in view. */
@Composable
private fun EventSheetHead(
    content: EventUiState.Content?,
    sides: PaddingValues,
    onShare: (EventUiState.Content) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = content?.let { sessionColors(it.session, it.colorMode) }
    val container = colors?.container ?: MaterialTheme.colorScheme.surface
    val onContainer = colors?.onContainer ?: MaterialTheme.colorScheme.onSurface
    Box(Modifier.fillMaxWidth().background(container)) {
        CompositionLocalProvider(LocalContentColor provides onContainer) {
            Row(
                modifier = Modifier.padding(sides).padding(top = 12.dp).heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onBack != null) BackButton(onBack)
                if (content != null) {
                    val icon = sessionIcon(content.session.kind, content.session.track, content.colorMode)
                    Category(content.session, icon, onContainer, Modifier.weight(1f).padding(start = if (onBack == null) 16.dp else 4.dp))
                    ShareButton(content, onShare)
                }
            }
        }
        SheetHandle(onContainer.copy(alpha = 0.6f), Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = dropUnlessResumed(block = onBack), shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.ArrowBack), stringResource(R.string.event_back))
    }
}

@Composable
private fun ShareButton(content: EventUiState.Content, onShare: (EventUiState.Content) -> Unit) {
    IconButton(onClick = dropUnlessResumed { onShare(content) }, shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.Share), stringResource(UiR.string.share))
    }
}

@Composable
private fun EventTopBar(
    content: EventUiState.Content?,
    onShare: (EventUiState.Content) -> Unit,
    onBack: (() -> Unit)?,
) {
    val colors = content?.let { sessionColors(it.session, it.colorMode) }
    val container = colors?.container ?: MaterialTheme.colorScheme.surface
    val onContainer = colors?.onContainer ?: MaterialTheme.colorScheme.onSurface
    TopAppBar(
        // The title is part of the content, where it has room for several lines.
        title = {},
        navigationIcon = { if (onBack != null) BackButton(onBack) },
        actions = { if (content != null) ShareButton(content, onShare) },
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
    val options = pickOptions(content)
    if (options.isNotEmpty()) PickBar(content.pick, options, onPick)
}

private fun pickOptions(content: EventUiState.Content): List<PickState> {
    val pick = content.pick
    // Nobody can plan a cancelled session, but whoever has can take it out.
    if (content.session.cancelled) return listOfNotNull(pick)
    return PickState.entries.filter {
        it != PickState.WatchLater || content.session.recordingPlanned || pick == PickState.WatchLater
    }
}

@Composable
private fun Centered(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { content() }
}

/** The schedule can lose a session, for example while a reminder still names it. */
@Composable
private fun NotFound(modifier: Modifier = Modifier) {
    Centered(modifier) {
        EmptyState(TaktfahrplanIcons.Search, stringResource(R.string.event_not_found), Modifier.verticalScroll(rememberScrollState()))
    }
}

@Composable
private fun EventContent(
    content: EventUiState.Content,
    padding: PaddingValues,
    onSetWatched: (Boolean) -> Unit,
    onOpenSession: (SessionId) -> Unit,
    modifier: Modifier = Modifier,
    isInSheet: Boolean = false,
) {
    val session = content.session
    val direction = LocalLayoutDirection.current
    val sides = PaddingValues(
        start = padding.calculateStartPadding(direction) + 16.dp,
        end = padding.calculateEndPadding(direction) + 16.dp,
    )
    val colors = sessionColors(session, content.colorMode)
    Column(modifier) {
        if (isInSheet) {
            // The category is in the head of the sheet, and the title belongs right below it.
            Header(session, colors, sides)
            if (session.cancelled) CancelledBanner(sides)
        } else {
            if (session.cancelled) CancelledBanner(sides)
            Header(session, colors, sides) {
                Category(session, sessionIcon(session.kind, session.track, content.colorMode), colors.onContainer)
            }
        }
        Column(
            modifier = Modifier.padding(sides).padding(vertical = 16.dp).widthIn(max = MaxTextWidth),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (content.media.hasButton || content.isWatched != null) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MediaButton(content.media)
                    content.isWatched?.let { WatchedButton(it, onSetWatched) }
                }
            }
            Facts(content, onOpenSession)
            val (certain, possible) = content.overlaps
            if (certain.isNotEmpty()) {
                Overlaps(stringResource(R.string.event_overlaps), certain, MaterialTheme.colorScheme.errorContainer, onOpenSession)
            }
            if (possible.isNotEmpty()) {
                Overlaps(
                    title = stringResource(R.string.event_overlaps_maybe),
                    items = possible,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    onOpenSession = onOpenSession,
                )
            }
            Texts(if (LocalLocale.current.language == "de") content.germanTexts else content.englishTexts)
            if (isHubUrl(session.hubUrl)) HubLink(session.hubUrl)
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
private fun Header(session: Session, colors: SessionColors, sides: PaddingValues, category: (@Composable () -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().background(colors.container)) {
        Column(
            modifier = Modifier.padding(sides).padding(top = if (session.cancelled && category != null) 12.dp else 4.dp, bottom = 16.dp).widthIn(max = MaxTextWidth),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            category?.invoke()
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
private fun Category(session: Session, @DrawableRes icon: Int, color: Color, modifier: Modifier = Modifier) {
    val text = listOfNotNull(
        stringResource(kindName(session.kind)),
        session.track?.let { stringResource(trackName(it)) },
    ).joinToString(" · ")
    IconLine(icon, modifier, color) { Text(text, style = MaterialTheme.typography.labelMedium) }
}

@Composable
private fun Facts(content: EventUiState.Content, onOpenSession: (SessionId) -> Unit) {
    val session = content.session
    Column {
        val change = content.change?.let { changeText(it) }
        val isOnlyPlace = content.change?.change is PlanChange.RoomChanged
        Fact(TaktfahrplanIcons.Schedule, whenText(session.start, session.end), detail = change.takeUnless { isOnlyPlace })
        PlaceFact(placeText(content.room, session.locationText), change.takeIf { isOnlyPlace }, session.wayTo(content.room))
        val media = mediaText(content.media)
        val recording = when {
            session.cancelled || content.media is MediaState.Recorded || content.media == MediaState.RecordingPending -> null
            session.recordingPlanned -> stringResource(UiR.string.session_recorded)
            // Elsewhere nobody expects a recording.
            session.kind == SessionKind.MainStage -> stringResource(UiR.string.session_not_recorded)
            else -> null
        }
        // Whoever has to be there to see it should not overlook that.
        if (recording != null && !session.recordingPlanned) Fact(TaktfahrplanIcons.NotRecorded, recording)
        val planned = recording.takeIf { session.recordingPlanned }
        when {
            media != null -> Fact(TaktfahrplanIcons.Play, media, detail = planned)
            planned != null -> Fact(TaktfahrplanIcons.Recording, planned)
        }
        Languages(session)
        if (content.repeats.isNotEmpty()) Repeats(content.repeats, onOpenSession)
    }
}

/** The place with the way there beside it, or below it if the text is large. */
@Composable
private fun PlaceFact(place: String, change: String?, way: Way?) {
    val isLarge = LocalDensity.current.fontScale >= LARGE_TEXT
    val button = @Composable { WayButton(way, isShort = true) }
    FactLine(TaktfahrplanIcons.Place) {
        Column(Modifier.weight(1f)) {
            Text(withStrongPlace(place, place), Modifier.speaksPlace(place), style = MaterialTheme.typography.bodyLarge)
            change?.let { Detail(it) }
            if (isLarge) button()
        }
        if (!isLarge) button()
    }
}

private const val LARGE_TEXT = 1.5f

@Composable
private fun Fact(@DrawableRes icon: Int, text: String, detail: String? = null) {
    FactLine(icon) {
        Column {
            Text(text, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
            detail?.let { Detail(it) }
        }
    }
}

/** All facts are about as high as the one with a button, so that they stand at even distances. */
@Composable
private fun FactLine(@DrawableRes icon: Int, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size(iconSize()))
        content()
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
    val isSigned = remember(session) { session.isSigned }
    if (languages.isEmpty() && interpretation.isEmpty() && !isSigned) return
    FactLine(TaktfahrplanIcons.Translate) {
        Column {
            if (languages.isNotEmpty()) {
                Text(languages, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyLarge)
            }
            if (interpretation.isNotEmpty()) {
                Detail(stringResource(R.string.event_interpretation, interpretation))
            }
            if (isSigned) Detail(stringResource(R.string.event_signed))
        }
    }
}

@Composable
private fun Repeats(repeats: List<Session>, onOpenSession: (SessionId) -> Unit) {
    IconLine(TaktfahrplanIcons.Repeat, Modifier.padding(top = 12.dp)) {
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
private fun Overlaps(title: String, items: List<PlanItem>, color: Color, onOpenSession: (SessionId) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = color,
    ) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Text(
                text = title,
                modifier = Modifier.padding(horizontal = 12.dp),
                style = MaterialTheme.typography.titleSmall,
            )
            items.forEach { item ->
                val open = (item as? PlanItem.Picked)?.let { dropUnlessResumed { onOpenSession(it.session.id) } }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(
                            if (open == null) {
                                Modifier.semantics(mergeDescendants = true) {}
                            } else {
                                Modifier.clickable(onClickLabel = stringResource(UiR.string.session_open), role = Role.Button, onClick = open)
                            },
                        )
                        .heightIn(min = if (open == null) 0.dp else 48.dp)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = timeRangeText(item.start, item.end),
                        color = LocalContentColor.current.copy(alpha = 0.8f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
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
            if (texts.abstract != null) Text(texts.abstract, style = style)
            if (texts.description != null) Text(texts.description, style = style)
        }
    }
}

@Composable
private fun HubLink(url: String) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    // The visitor is in the app that such links may lead to. Without a browser the handler says so.
    FilledTonalButton(onClick = { if (!context.openInBrowser(url)) uriHandler.openUri(url) }, shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.OpenInNew), contentDescription = null, Modifier.size(iconSize()))
        Text(stringResource(R.string.event_open_in_hub), Modifier.padding(start = 8.dp))
    }
}
