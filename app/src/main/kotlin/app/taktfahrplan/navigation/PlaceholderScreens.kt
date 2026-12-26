package app.taktfahrplan.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import app.taktfahrplan.R
import app.taktfahrplan.core.designsystem.TaktfahrplanIcons
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.NowKey
import app.taktfahrplan.core.navigation.PlanKey
import app.taktfahrplan.core.navigation.ScheduleKey
import app.taktfahrplan.core.navigation.SettingsKey
import app.taktfahrplan.core.navigation.ShortlistKey
import app.taktfahrplan.core.navigation.TaktfahrplanKey
import app.taktfahrplan.core.ui.SettingsButton

/** Stand-ins that name their screen. Each one goes when its feature brings its own entries. */
internal fun EntryProviderScope<NavKey>.placeholderEntries(
    onNavigate: (from: TaktfahrplanKey, to: TaktfahrplanKey) -> Unit,
    onBack: () -> Unit,
) {
    entry<NowKey> { TopLevelPlaceholder(R.string.now, onSettings = { onNavigate(it, SettingsKey) }) }
    entry<ScheduleKey> { TopLevelPlaceholder(R.string.schedule, onSettings = { onNavigate(it, SettingsKey) }) }
    entry<PlanKey> { TopLevelPlaceholder(R.string.my_day, onSettings = { onNavigate(it, SettingsKey) }) }
    entry<EventKey> { InnerPlaceholder(R.string.event, onBack) }
    entry<ShortlistKey> { InnerPlaceholder(R.string.shortlist, onBack) }
    entry<SettingsKey> { InnerPlaceholder(R.string.settings, onBack) }
}

@Composable
private fun TopLevelPlaceholder(@StringRes title: Int, onSettings: () -> Unit) {
    Placeholder(title, actions = { SettingsButton(onClick = dropUnlessResumed(block = onSettings)) })
}

@Composable
private fun InnerPlaceholder(@StringRes title: Int, onBack: () -> Unit) {
    Placeholder(
        title = title,
        navigationIcon = {
            IconButton(onClick = dropUnlessResumed(block = onBack), shape = MaterialTheme.shapes.medium) {
                Icon(painterResource(TaktfahrplanIcons.ArrowBack), contentDescription = stringResource(R.string.back))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class) // reason: Material has no stable top app bar yet
@Composable
private fun Placeholder(
    @StringRes title: Int,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable () -> Unit = {},
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(title), Modifier.semantics { heading() }) },
                navigationIcon = navigationIcon,
                actions = { actions() },
            )
        },
    ) { padding ->
        Box(Modifier.padding(padding))
    }
}

/** The second pane while the list has nothing open. */
@Composable
internal fun NoEventSelected() {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(R.string.no_event_selected),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
