package app.taktfahrplan.feature.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.designsystem.TaktfahrplanTopAppBar
import app.taktfahrplan.core.model.Appearance
import app.taktfahrplan.core.model.ColorMode
import app.taktfahrplan.core.notifications.NotificationPage
import app.taktfahrplan.core.notifications.NotificationState
import app.taktfahrplan.core.ui.NAVI_DOWNLOAD
import app.taktfahrplan.core.ui.inLanguage
import app.taktfahrplan.core.ui.openNavi
import app.taktfahrplan.core.ui.rememberReportingUriHandler
import kotlinx.coroutines.launch
import app.taktfahrplan.core.ui.R as UiR

/** Keeps lines at a length that reads well in a wide window. */
internal val MaxContentWidth = 560.dp

@Composable
internal fun SettingsScreen(
    uiState: SettingsUiState,
    about: About,
    onChooseLanguage: (AppLanguage) -> Unit,
    onSetColorMode: (ColorMode) -> Unit,
    onSetAppearance: (Appearance) -> Unit,
    onSetReminders: (Boolean) -> Unit,
    onOpenNotificationPage: (NotificationPage) -> Unit,
    onOpenLinkSettings: () -> Unit,
    onSaveFailedShown: () -> Unit,
    onBack: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
    updates: (@Composable () -> Unit)? = null,
    onAddWidget: (() -> Unit)? = null,
) {
    val content = uiState as? SettingsUiState.Content
    val snackbars = remember { SnackbarHostState() }
    if (content?.saveFailed == true) {
        val message = stringResource(UiR.string.pick_not_saved)
        val currentOnShown by rememberUpdatedState(onSaveFailedShown)
        LaunchedEffect(snackbars, message) {
            snackbars.showSnackbar(message)
            currentOnShown()
        }
    }
    // Up here, so that the position outlives the moment without content after a restart.
    val scrollState = rememberScrollState()
    val uriHandler = rememberReportingUriHandler(snackbars)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val naviMissing = stringResource(R.string.settings_navi_missing)
    val naviDownload = stringResource(R.string.settings_navi_download)
    Scaffold(
        modifier = modifier,
        topBar = { TaktfahrplanTopAppBar(stringResource(R.string.settings_title), navigationIcon = { BackButton(onBack) }) },
        snackbarHost = { SnackbarHost(snackbars) },
    ) { padding ->
        if (content != null) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(scrollState)
                    // Without this the column keeps the width of the window.
                    .wrapContentWidth(Alignment.Start)
                    .widthIn(max = MaxContentWidth)
                    .padding(bottom = 16.dp),
            ) {
                LanguageRow(content.language, onChooseLanguage)
                AppearanceSection(content.appearance, onSetAppearance)
                ColorSection(content.colorMode, onSetColorMode)
                NotificationSection(content.reminders, content.notifications, onSetReminders, onOpenNotificationPage)
                LinkSection(content.linkOpener, onOpenLinkSettings)
                if (onAddWidget != null) WidgetSection(onAddWidget)
                if (updates != null) Section(R.string.settings_updates, updates)
                // What can be set comes first, what is only there to read comes last.
                DataSection(onImport = dropUnlessResumed(block = onImport), onOpenNavi = {
                    if (!context.openNavi()) {
                        scope.launch {
                            if (snackbars.showSnackbar(naviMissing, naviDownload) == SnackbarResult.ActionPerformed) uriHandler.openUri(NAVI_DOWNLOAD)
                        }
                    }
                })
                Section(R.string.settings_about) {
                    CompositionLocalProvider(LocalUriHandler provides uriHandler) { AboutSection(about) }
                }
            }
        }
    }
}

@Composable
internal fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = dropUnlessResumed(block = onBack), shape = MaterialTheme.shapes.medium) {
        Icon(painterResource(TaktfahrplanIcons.ArrowBack), stringResource(R.string.settings_back))
    }
}

/** One row, because all the languages would push everything else out of view. */
@Composable
private fun LanguageRow(selected: AppLanguage, onChoose: (AppLanguage) -> Unit) {
    var isChoosing by rememberSaveable { mutableStateOf(false) }
    TwoLines(
        title = AnnotatedString(stringResource(R.string.settings_language)),
        details = nameOf(selected),
        modifier = Modifier.clickable(role = Role.Button) { isChoosing = true },
    )
    if (isChoosing) {
        LanguageDialog(
            selected = selected,
            onChoose = {
                isChoosing = false
                onChoose(it)
            },
            onDismiss = { isChoosing = false },
        )
    }
}

@Composable
private fun LanguageDialog(selected: AppLanguage, onChoose: (AppLanguage) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onDismiss) { Text(stringResource(android.R.string.cancel)) } },
        title = { Text(stringResource(R.string.settings_language)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                AppLanguage.entries.forEach { language ->
                    Choice(nameOf(language), selected = language == selected, onClick = { onChoose(language) })
                }
            }
        },
    )
}

/** A screen reader pronounces the name of a language in that language. */
@Composable
private fun nameOf(language: AppLanguage): AnnotatedString {
    val name = when (language) {
        AppLanguage.System -> R.string.settings_language_system
        AppLanguage.German -> R.string.settings_language_german
        AppLanguage.English -> R.string.settings_language_english
        AppLanguage.Spanish -> R.string.settings_language_spanish
        AppLanguage.French -> R.string.settings_language_french
        AppLanguage.Italian -> R.string.settings_language_italian
        AppLanguage.Dutch -> R.string.settings_language_dutch
        AppLanguage.Polish -> R.string.settings_language_polish
    }
    return AnnotatedString(stringResource(name)).inLanguage(language.tag)
}

@Composable
private fun ColorSection(selected: ColorMode, onChoose: (ColorMode) -> Unit) {
    Section(R.string.settings_colors) {
        Column(Modifier.selectableGroup()) {
            ColorMode.entries.forEach { mode ->
                val name = when (mode) {
                    ColorMode.Kind -> R.string.settings_colors_kind
                    ColorMode.Track -> R.string.settings_colors_track
                }
                Choice(AnnotatedString(stringResource(name)), selected = mode == selected, onClick = { onChoose(mode) })
            }
        }
    }
}

@Composable
private fun NotificationSection(
    reminders: Boolean,
    system: NotificationState,
    onSetReminders: (Boolean) -> Unit,
    onOpen: (NotificationPage) -> Unit,
) {
    Section(R.string.settings_notifications) {
        TwoLines(
            title = stringResource(R.string.settings_reminders),
            details = stringResource(R.string.settings_reminders_details),
            modifier = Modifier.toggleable(value = reminders, role = Role.Switch, onValueChange = onSetReminders),
        ) {
            Switch(reminders, onCheckedChange = null)
        }
        // The rest is about what the system does with the reminders.
        if (!reminders) return@Section
        if (system.onlyRemindersOff) {
            PageLink(R.string.settings_reminders_off, R.string.settings_reminders_off_details, isProblem = true) {
                onOpen(NotificationPage.Reminders)
            }
            return@Section
        }
        if (!system.allowed) {
            PageLink(R.string.settings_notifications_off, R.string.settings_notifications_off_details, isProblem = true) {
                onOpen(NotificationPage.App)
            }
            return@Section
        }
        PageLink(R.string.settings_reminder_channel, R.string.settings_reminder_channel_details) {
            onOpen(NotificationPage.Reminders)
        }
        system.liveUpdates?.let { on ->
            val details = if (on) R.string.settings_live_updates_on else R.string.settings_live_updates_off
            PageLink(R.string.settings_live_updates, details) { onOpen(NotificationPage.LiveUpdates) }
        }
    }
}

/** One step at a time. When the visitor comes back from the system, the next one is there. */
@Composable
private fun LinkSection(opener: LinkOpener, onOpen: () -> Unit) {
    Section(R.string.settings_links) {
        when (opener) {
            LinkOpener.ThisApp -> PageLink(R.string.settings_links_here, R.string.settings_links_here_details, onOpen = onOpen)
            LinkOpener.FahrplanApp -> PageLink(R.string.settings_links_fahrplan, R.string.settings_links_fahrplan_details, onOpen = onOpen)
            LinkOpener.Other -> PageLink(R.string.settings_links_browser, R.string.settings_links_browser_details, onOpen = onOpen)
        }
    }
}

@Composable
private fun WidgetSection(onAdd: () -> Unit) {
    Section(R.string.settings_widget) {
        TwoLines(
            title = stringResource(R.string.settings_widget_add),
            details = stringResource(R.string.settings_widget_add_details),
            modifier = Modifier.clickable(role = Role.Button, onClick = onAdd),
        ) {
            Icon(painterResource(TaktfahrplanIcons.AddCircle), contentDescription = null)
        }
    }
}

/** Leads out of the app, such as to a page in the settings of the system. */
@Composable
private fun PageLink(@StringRes title: Int, @StringRes details: Int, isProblem: Boolean = false, onOpen: () -> Unit) {
    TwoLines(
        title = stringResource(title),
        details = stringResource(details),
        modifier = Modifier.clickable(role = Role.Button, onClick = onOpen),
        titleColor = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
    ) {
        Icon(painterResource(TaktfahrplanIcons.OpenInNew), contentDescription = null)
    }
}

@Composable
private fun TwoLines(
    title: String,
    details: String,
    modifier: Modifier,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    end: @Composable () -> Unit,
) = TwoLines(AnnotatedString(title), AnnotatedString(details), modifier, titleColor, end)

/** A row that is one target as a whole. What is at its [end] only shows the state. */
@Composable
private fun TwoLines(
    title: AnnotatedString,
    details: AnnotatedString,
    modifier: Modifier,
    titleColor: Color = MaterialTheme.colorScheme.onSurface,
    end: @Composable () -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = details,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        end()
    }
}

@Composable
private fun DataSection(onImport: () -> Unit, onOpenNavi: () -> Unit) {
    Section(R.string.settings_data) {
        TwoLines(
            title = stringResource(UiR.string.import_events),
            details = stringResource(R.string.settings_import_details),
            modifier = Modifier.clickable(role = Role.Button, onClick = onImport),
        ) {
            Icon(painterResource(TaktfahrplanIcons.AddCircle), contentDescription = null)
        }
        Paragraphs(
            stringResource(R.string.settings_data_private),
            stringResource(R.string.settings_data_transfer),
        )
        PageLink(R.string.settings_navi, R.string.settings_navi_details, onOpen = onOpenNavi)
    }
}

@Composable
internal fun Paragraphs(vararg texts: String) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        texts.forEach { Text(it, style = MaterialTheme.typography.bodyLarge) }
    }
}

@Composable
internal fun Section(@StringRes title: Int, content: @Composable () -> Unit) {
    Column {
        Text(
            text = stringResource(title),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.titleSmall,
        )
        content()
    }
}

/**
 * One of several options. The whole row is the target, so the button itself takes no clicks. With a [topic] a screen reader
 * tells it from an option of the same name.
 */
@Composable
internal fun Choice(text: AnnotatedString, selected: Boolean, onClick: () -> Unit, topic: String? = null) {
    val named = if (topic == null) Modifier else Modifier.semantics { contentDescription = "$text, $topic" }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(text, named, style = MaterialTheme.typography.bodyLarge)
    }
}
