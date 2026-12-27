package app.taktfahrplan.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ShortNavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffoldDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.scene.NavigationBackHandler
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.rememberNavigationEventState
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.NavDisplay
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_EXPANDED_LOWER_BOUND
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_MEDIUM_LOWER_BOUND
import app.taktfahrplan.AppContainer
import app.taktfahrplan.core.data.PlanNewsRepository
import app.taktfahrplan.core.data.StorageException
import app.taktfahrplan.core.designsystem.ProvideOpenSheets
import app.taktfahrplan.core.designsystem.detailPane
import app.taktfahrplan.core.designsystem.hasOnePane
import app.taktfahrplan.core.designsystem.isLowWindow
import app.taktfahrplan.core.designsystem.listPane
import app.taktfahrplan.core.designsystem.rememberListDetailStrategy
import app.taktfahrplan.core.designsystem.rememberSheetStrategy
import app.taktfahrplan.core.designsystem.sheet
import app.taktfahrplan.core.navigation.EventKey
import app.taktfahrplan.core.navigation.ImportKey
import app.taktfahrplan.core.navigation.ImportSourceKey
import app.taktfahrplan.core.navigation.LicensesKey
import app.taktfahrplan.core.navigation.NowKey
import app.taktfahrplan.core.navigation.PlanKey
import app.taktfahrplan.core.navigation.ScheduleKey
import app.taktfahrplan.core.navigation.SettingsKey
import app.taktfahrplan.core.navigation.ShortlistKey
import app.taktfahrplan.core.navigation.TaktfahrplanKey
import app.taktfahrplan.core.ui.LocalOpenEvent
import app.taktfahrplan.core.ui.LocalPickMessages
import app.taktfahrplan.core.ui.LocalShowWay
import app.taktfahrplan.core.ui.PickMessages
import app.taktfahrplan.rememberShowWay
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** The frame of the app: the top level destinations around the screen the [navigator] points to. */
@Composable
internal fun AppNavigation(container: AppContainer, navigator: Navigator = rememberNavigator()) {
    val suiteType = navigationSuiteType()
    NavigationSuiteScaffold(
        navigationItems = {
            TopLevelDestination.entries.forEach { destination ->
                TopLevelItem(
                    destination = destination,
                    selected = destination == navigator.selected,
                    suiteType = suiteType,
                    onClick = { navigator.select(destination) },
                )
            }
        },
        navigationSuiteType = suiteType,
        navigationSuiteColors = NavigationSuiteDefaults.colors(
            wideNavigationRailColors = WideNavigationRailDefaults.colors(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ),
        ),
    ) {
        container.updates.Frame(atStart = navigator.isAtStart) { Screens(container, navigator) }
    }
    val top = navigator.backStack.last() as TaktfahrplanKey
    RememberShownChanges(container.data.planNews, showsPlan = top.showsPlanChanges)
}

/** Tells [planNews] what the visitor has in front of them, on whichever of the screens that show their plan. */
@Composable
private fun RememberShownChanges(planNews: PlanNewsRepository, showsPlan: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(planNews, showsPlan, lifecycle) {
        if (!showsPlan) return@LaunchedEffect
        planNews.changes.flowWithLifecycle(lifecycle).collectLatest { changes ->
            // Time for the screen to draw them.
            delay(1.seconds)
            try {
                planNews.markShown(changes)
            } catch (_: StorageException) {
                // They are shown again the next time.
            }
        }
    }
}

/**
 * A bar up to medium width, which leaves two panes their room, and a rail beyond it. Also a rail on a phone on its side,
 * where a bar would take a fifth of the height.
 */
@Composable
private fun navigationSuiteType(): NavigationSuiteType {
    val windowInfo = currentWindowAdaptiveInfoV2()
    return when {
        isLowWindow() && windowInfo.windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_MEDIUM_LOWER_BOUND) ->
            NavigationSuiteType.WideNavigationRailCollapsed
        windowInfo.windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_EXPANDED_LOWER_BOUND) ->
            NavigationSuiteScaffoldDefaults.navigationSuiteType(windowInfo)
        // Large text does not fit beside the icon.
        LocalDensity.current.fontScale > MAX_FONT_SCALE_BESIDE_ICON -> NavigationSuiteType.ShortNavigationBarCompact
        else -> NavigationSuiteType.ShortNavigationBarMedium
    }
}

private const val MAX_FONT_SCALE_BESIDE_ICON = 1.3f

/** Material's item with the small radius of this app. Material offers only a pill, so the item draws its own background. */
@Composable
private fun TopLevelItem(
    destination: TopLevelDestination,
    selected: Boolean,
    suiteType: NavigationSuiteType,
    onClick: () -> Unit,
) {
    val background = Modifier.itemBackground(
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
    )
    val labelBesideIcon = suiteType == NavigationSuiteType.ShortNavigationBarMedium
    val isRail = suiteType == NavigationSuiteType.WideNavigationRailCollapsed
    NavigationSuiteItem(
        selected = selected,
        onClick = onClick,
        icon = { TopLevelIcon(destination, selected) },
        label = {
            Text(
                text = stringResource(destination.label),
                modifier = if (labelBesideIcon) Modifier else Modifier.padding(horizontal = 8.dp),
                // Shrinks to stay on the background when large text meets a narrow phone.
                autoSize = TextAutoSize.StepBased(
                    minFontSize = 9.sp,
                    maxFontSize = MaterialTheme.typography.labelMedium.fontSize,
                ),
                maxLines = 1,
            )
        },
        // The bar is taller than its items need, a rail gives them no room of their own.
        modifier = if (isRail) background.padding(vertical = 6.dp) else Modifier.padding(vertical = 6.dp).then(background),
        navigationSuiteType = suiteType,
        colors = ShortNavigationBarItemDefaults.colors(
            selectedIndicatorColor = Color.Transparent,
            selectedTextColorTopIconPosition = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    )
}

/** Drawn with a margin at the sides, because the items share their edges and expect their full width. */
private fun Modifier.itemBackground(shape: Shape, color: Color) = drawBehind {
    inset(horizontal = 6.dp.toPx(), vertical = 0f) {
        drawOutline(shape.createOutline(size, layoutDirection, this), color)
    }
}

@Composable
private fun Screens(container: AppContainer, navigator: Navigator) {
    val screens = entryProvider<NavKey> {
        featureEntries(container, navigator)
        importEntries(container, navigator)
    }
    val hasOnePane = hasOnePane()
    // After the phone was turned upright.
    LaunchedEffect(hasOnePane, navigator) { if (hasOnePane) navigator.closeEventsOutOfSight() }
    val motion = rememberScreenMotion()
    val sceneState = rememberSceneState(
        entries = navigator.entries { destination, key, isOverPage -> screens(key).placedIn(destination, key, isOverPage) },
        sceneStrategies = listOf(rememberSheetStrategy(), rememberListDetailStrategy()),
        onBack = navigator::goBack,
    )
    val backState = rememberNavigationEventState(sceneState)
    NavigationBackHandler(sceneState, backState, onBackCompleted = navigator::goBack)
    CompositionLocalProvider(
        LocalPickMessages provides viewModel<RetainedMessages>().messages,
        LocalOpenEvent provides (navigator.backStack.last() as? EventKey)?.sessionId,
        LocalShowWay provides rememberShowWay(container.data.settingsRepository),
    ) {
        ProvideOpenSheets(sceneState) {
            NavDisplay(
                sceneState = sceneState,
                navigationEventState = backState,
                // A screen that moves stays beside the rail.
                modifier = Modifier.clipToBounds(),
                transitionSpec = motion.open,
                popTransitionSpec = motion.close,
                predictivePopTransitionSpec = motion.closeByGesture,
            )
        }
    }
}

/** Outlives a rotation, like the screens that leave their messages here. */
internal class RetainedMessages : ViewModel() {
    val messages = PickMessages()
}

private const val DESTINATION = "app.taktfahrplan.destination"

/**
 * Marks an entry with the [destination] it is open in. The same event can be open in two of them,
 * and each needs its own state and its own pair of panes. One [isOverPage] fills the window, because no list is beside it.
 */
internal fun NavEntry<NavKey>.placedIn(
    destination: TopLevelDestination,
    key: NavKey,
    isOverPage: Boolean = false,
): NavEntry<NavKey> = NavEntry(
    key = key,
    contentKey = "$destination/$contentKey",
    metadata = metadata + paneOf(key, destination, isOverPage) + (DESTINATION to destination),
) { Content() }

private fun paneOf(key: NavKey, destination: TopLevelDestination, isOverPage: Boolean): Map<String, Any> = when {
    (key as TaktfahrplanKey).isList -> listPane(destination) { NoEventSelected() }
    key is EventKey -> if (isOverPage) sheet() else detailPane(destination) + sheet()
    else -> emptyMap()
}

/** Whether an event can stand beside it. */
internal val TaktfahrplanKey.isList: Boolean
    get() = when (this) {
        NowKey, ScheduleKey, PlanKey, is ShortlistKey -> true
        is EventKey, is ImportKey, ImportSourceKey, SettingsKey, LicensesKey -> false
    }

internal val Scene<NavKey>.destination: TopLevelDestination
    get() = entries.last().metadata.getValue(DESTINATION) as TopLevelDestination
