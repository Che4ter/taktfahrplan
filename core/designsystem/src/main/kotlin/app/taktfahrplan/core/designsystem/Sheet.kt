package app.taktfahrplan.core.designsystem

import android.view.WindowInsetsController
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scrim
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.rememberLifecycleOwner
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** How much of the window a sheet covers at first. Material offers only half of it, which hides too much of a session. */
private const val FIRST_HEIGHT = 0.6f

/** With text this large, the first height shows little more than the title of an event. */
private const val LARGE_TEXT = 1.5f

/** The sheet around the current screen, or `null` if that is a whole screen or a pane. */
public val LocalSheet: ProvidableCompositionLocal<Sheet?> = staticCompositionLocalOf { null }

internal enum class SheetPosition { Hidden, First, Full }

/** A modal sheet, which opens at a part of the window's height and can be pulled up to all of it. */
public class Sheet internal constructor(
    internal val drag: AnchoredDraggableState<SheetPosition>,
    private val scope: CoroutineScope,
) {
    /** Where the visitor had left it, until there is enough content again to go back there. */
    private var restored: SheetPosition? = drag.settledValue.takeIf { it == SheetPosition.Full }

    /** How many movements to a known target run. Everything else is a finger, or the sheet settling after one. */
    private var movements = 0

    private var windowHeight by mutableIntStateOf(0)

    /** The height it has when it opens. */
    internal var firstHeight by mutableIntStateOf(0)
        private set

    /** Whether back leads to an earlier screen in the same sheet. */
    public var hasPrevious: Boolean by mutableStateOf(false)
        internal set

    internal var slideInSpec: FiniteAnimationSpec<Float>? = null
    internal var slideOutSpec: FiniteAnimationSpec<Float>? = null
    internal var onClose: () -> Unit = {}

    internal val canExpand: Boolean
        get() = drag.anchors.hasPositionFor(SheetPosition.Full)

    /** To be read during layout or drawing. */
    internal val visibleHeight: Float
        get() = if (drag.offset.isNaN()) 0f else windowHeight - drag.offset

    /** Decided by where it is, because what it aims at can be out of date after its height has changed under a finger. */
    internal val isGone: Boolean
        get() = visibleHeight < 0.5f

    /** Whether it has come to rest once, so that the second tap of two does not close what the first one has opened. */
    internal val hasArrived: Boolean
        get() = drag.settledValue != SheetPosition.Hidden

    internal fun onMeasured(window: Int, height: Int) {
        windowHeight = window
        firstHeight = min(height, (window * FIRST_HEIGHT).roundToInt())
        val anchors = DraggableAnchors {
            SheetPosition.Hidden at window.toFloat()
            SheetPosition.First at (window - firstHeight).toFloat()
            if (height > firstHeight) SheetPosition.Full at (window - height).toFloat()
        }
        // Content that becomes higher or lower leaves the sheet where the visitor has put it.
        val wanted = if (movements > 0) drag.targetValue else restored?.takeIf(anchors::hasPositionFor) ?: restingPosition
        drag.updateAnchors(anchors, wanted.takeIf(anchors::hasPositionFor) ?: SheetPosition.First)
        if (drag.settledValue == restored && movements == 0) restored = null
    }

    /** Scrolling can bring it to a position without settling it there. */
    private val restingPosition: SheetPosition
        get() = drag.currentValue.takeIf { drag.offset == drag.anchors.positionOf(it) } ?: drag.settledValue

    /** The visitor has moved it, which settles where it belongs. */
    internal suspend fun onSettled() {
        restored = null
        // A height that changed under the finger has left a target behind, which only a movement to one clears.
        if (movements == 0 && drag.isAnimationRunning) {
            val closest = drag.anchors.closestAnchor(drag.requireOffset()) ?: return
            move(closest, checkNotNull(slideInSpec))
        }
    }

    private suspend fun move(position: SheetPosition, spec: FiniteAnimationSpec<Float>) {
        movements++
        try {
            drag.animateTo(position, spec)
        } finally {
            movements--
        }
    }

    /** Opens at its full height, or goes there, as soon as there is enough content for it. */
    internal fun showWhole() {
        if (hasArrived && canExpand) moveTo(SheetPosition.Full) else restored = SheetPosition.Full
    }

    internal fun moveTo(position: SheetPosition) {
        restored = null
        scope.launch { move(position, checkNotNull(slideInSpec)) }
    }

    /** Does nothing if it is already there, as after a rotation, and returns if it was just about to leave. */
    internal suspend fun slideIn() {
        snapshotFlow { drag.anchors.hasPositionFor(SheetPosition.First) }.first { it }
        val position = drag.settledValue.takeIf { it != SheetPosition.Hidden && drag.anchors.hasPositionFor(it) }
        val first = restored?.takeIf { drag.anchors.hasPositionFor(it) } ?: SheetPosition.First
        move(position ?: first, checkNotNull(slideInSpec))
        // The content can have come while it was moving.
        restored?.takeIf { drag.anchors.hasPositionFor(it) }?.let { move(it, checkNotNull(slideInSpec)) }
    }

    /** Returns only when the sheet is gone, even if a finger is still on it. */
    internal suspend fun slideOut() {
        while (!isGone) {
            try {
                move(SheetPosition.Hidden, checkNotNull(slideOutSpec))
            } catch (_: CancellationException) {
                currentCoroutineContext().ensureActive()
            }
        }
    }
}

@Composable
internal fun rememberSheet(): Sheet {
    val drag = rememberSaveable(saver = AnchoredDraggableState.Saver()) { AnchoredDraggableState(SheetPosition.Hidden) }
    val scope = rememberCoroutineScope()
    val slideIn = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val slideOut = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val sheet = remember(drag, scope) { Sheet(drag, scope) }
    SideEffect {
        sheet.slideInSpec = slideIn
        sheet.slideOutSpec = slideOut
    }
    return sheet
}

/**
 * Shows the last of the [pages] in a [sheet] over everything else. [onBack] leads to the page before, or closes the
 * sheet with the first one, and [onClose] always closes it. Either has to change [pages] or [isOpen].
 */
@Composable
internal fun ModalSheet(
    sheet: Sheet,
    isOpen: Boolean,
    pages: List<Any>,
    onBack: () -> Unit,
    onClose: () -> Unit,
    content: @Composable (page: Any) -> Unit,
) {
    val currentOnClose by rememberUpdatedState(onClose)
    val closing = remember { ClosingGuard() }
    // A second tap before the sheet starts to leave must not close what is below it.
    val close = remember { { if (closing.begin()) currentOnClose() } }
    SideEffect {
        closing.isPossible = isOpen
        sheet.onClose = close
        sheet.hasPrevious = pages.size > 1
    }
    LaunchedEffect(sheet, isOpen) {
        if (!isOpen) return@LaunchedEffect
        launch { snapshotFlow { sheet.isGone }.dropWhile { it }.filter { it }.collect { close() } }
        // On its own, because a finger that catches the sheet cancels it, and the sheet can still be closed after that.
        launch { sheet.slideIn() }
    }

    val needsWhole = needsWholeSheet()
    LaunchedEffect(sheet, needsWhole) { if (needsWhole) sheet.showWhole() }

    val lifecycleOwner = rememberLifecycleOwner()
    Dialog(
        onDismissRequest = { if (isOpen) onBack() },
        properties = DialogProperties(
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            scrimAlpha = 0f,
        ),
    ) {
        SheetWindow()
        CompositionLocalProvider(LocalLifecycleOwner provides lifecycleOwner, LocalSheet provides sheet) {
            Box(Modifier.fillMaxSize().semantics { isTraversalGroup = true }) {
                Scrim(
                    contentDescription = stringResource(R.string.sheet_close),
                    modifier = Modifier.semantics { role = Role.Button },
                    onClick = if (isOpen && sheet.hasArrived) close else null,
                    alpha = { if (sheet.firstHeight == 0) 0f else sheet.visibleHeight / sheet.firstHeight },
                )
                SheetSurface(sheet, isOpen, pages, onBack, content)
            }
        }
    }
}

/**
 * Whether what lies below the first height would be out of reach or hard to find: a screen reader and a keyboard go from
 * one thing to the next without pulling at the sheet, and large text leaves too little of the event in view.
 */
@Composable
private fun needsWholeSheet(): Boolean = isScreenReaderOn() ||
    LocalInputModeManager.current.inputMode == InputMode.Keyboard ||
    LocalDensity.current.fontScale >= LARGE_TEXT

private class ClosingGuard {
    var isPossible = false

    fun begin(): Boolean = isPossible.also { isPossible = false }
}

/** Leaves the animation to the sheet, and the system bars to the colours of the app. */
@Composable
private fun SheetWindow() {
    val window = (LocalView.current.parent as DialogWindowProvider).window
    val isLight = MaterialTheme.colorScheme.surface.luminance() > 0.5f
    SideEffect {
        window.setWindowAnimations(0)
        window.isNavigationBarContrastEnforced = false
        val lightBars = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
            WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (isLight) lightBars else 0, lightBars)
    }
}

@Composable
private fun SheetSurface(
    sheet: Sheet,
    isOpen: Boolean,
    pages: List<Any>,
    onBack: () -> Unit,
    content: @Composable (page: Any) -> Unit,
) {
    val threshold = with(LocalDensity.current) { 56.dp.toPx() }
    val settling = AnchoredDraggableDefaults.flingBehavior(
        state = sheet.drag,
        positionalThreshold = remember(threshold) { { threshold } },
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
    )
    val scope = rememberCoroutineScope()
    val fling = remember(sheet, settling, scope) { SheetFling(sheet, settling, scope) }
    val nestedScroll = remember(sheet, fling) { SheetNestedScroll(sheet.drag, fling) }
    val topInset = WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val shape = MaterialTheme.shapes.large.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp))
    val color = MaterialTheme.colorScheme.surface
    // The spring can lift the sheet a little too far. What shows below it then continues the bar at its bottom.
    val below = MaterialTheme.colorScheme.surfaceContainer
    val backGesture = rememberBackGesture(isOpen, onBack)
    val closing = rememberClosingProgress(if (pages.size == 1) backGesture else null, isOpen)

    Box(
        Modifier
            .layout { measurable, constraints ->
                val window = constraints.maxHeight
                val placeable = measurable.measure(
                    constraints.copy(minWidth = constraints.maxWidth, minHeight = 0, maxHeight = window - topInset.getTop(this)),
                )
                sheet.onMeasured(window, placeable.height)
                layout(constraints.maxWidth, window) { placeable.place(0, sheet.drag.requireOffset().roundToInt()) }
            }
            .graphicsLayer {
                val progress = closing.value
                val scale = 1f - progress * 48.dp.toPx() / size.width
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0.5f, 0f)
                translationY = progress * sheet.visibleHeight * 0.2f
            }
            .then(if (isOpen) Modifier.nestedScroll(nestedScroll) else Modifier)
            .anchoredDraggable(sheet.drag, Orientation.Vertical, enabled = isOpen, flingBehavior = fling)
            .drawBehind { drawRect(below, Offset(0f, size.height), Size(size.width, size.height)) }
            .clip(shape)
            .background(color),
    ) {
        SheetPages(pages, if (pages.size > 1) backGesture else null, content)
    }
}

/** How far the gesture back has come, or `null` without one. Nothing follows it if the visitor wants no motion. */
@Composable
private fun rememberBackGesture(isEnabled: Boolean, onBack: () -> Unit): Float? {
    val state = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(state, isBackEnabled = isEnabled, onBackCompleted = onBack)
    val transition = state.transitionState
    return if (transition is NavigationEventTransitionState.InProgress && hasMotion()) {
        BackEasing.transform(transition.latestEvent.progress)
    } else {
        null
    }
}

/** The curve of Material's own sheet. */
private val BackEasing = CubicBezierEasing(0.1f, 0.1f, 0f, 1f)

/** Follows the [gesture]. After that it returns to zero, unless the sheet leaves from where the finger has put it. */
@Composable
private fun rememberClosingProgress(gesture: Float?, isOpen: Boolean): Animatable<Float, *> {
    val progress = remember { Animatable(0f) }
    val spec = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    LaunchedEffect(gesture, isOpen) {
        if (gesture != null) progress.snapTo(gesture) else if (isOpen) progress.animateTo(0f, spec)
    }
    return progress
}

/** The last of the [pages]. The [gesture] back shows the one before it already on the way. */
@Composable
private fun SheetPages(pages: List<Any>, gesture: Float?, content: @Composable (page: Any) -> Unit) {
    val current = pages.last()
    val state = remember { SeekableTransitionState(current) }
    LaunchedEffect(current, gesture) {
        if (gesture != null) state.seekTo(gesture, pages[pages.lastIndex - 1]) else state.animateTo(current)
    }
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val move = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
    val resize = MaterialTheme.motionScheme.defaultSpatialSpec<IntSize>()
    rememberTransition(state).AnimatedContent(
        transitionSpec = {
            val from = pages.indexOf(initialState)
            val isForward = from >= 0 && pages.indexOf(targetState) > from
            val direction = if (isForward) 1 else -1
            ContentTransform(
                targetContentEnter = fadeIn(fade) + slideInHorizontally(move) { direction * it / 8 },
                initialContentExit = fadeOut(fade) + slideOutHorizontally(move) { -direction * it / 8 },
                sizeTransform = SizeTransform(clip = false) { _, _ -> resize },
            )
        },
        contentAlignment = Alignment.TopStart,
    ) { page -> content(page) }
}

/** Lets the [sheet] know where a finger has left it. */
private class SheetFling(
    private val sheet: Sheet,
    private val settling: FlingBehavior,
    private val scope: CoroutineScope,
) : FlingBehavior {
    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        val left = with(settling) { performFling(initialVelocity) }
        // Not here, because the sheet is still held by this movement.
        scope.launch { sheet.onSettled() }
        return left
    }
}

/** Scrolling up first pulls the sheet to its full height, and scrolling down beyond the start pulls it down. */
private class SheetNestedScroll(
    private val drag: AnchoredDraggableState<SheetPosition>,
    private val fling: FlingBehavior,
) : NestedScrollConnection {
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
        if (available.y < 0 && source == NestedScrollSource.UserInput) dragBy(available.y) else Offset.Zero

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
        if (available.y != 0f && source == NestedScrollSource.UserInput) dragBy(available.y) else Offset.Zero

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (available.y >= 0 || isAtTop) return Velocity.Zero
        settle(available.y)
        return available
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (available.y < 0 && isAtTop) return Velocity.Zero
        settle(available.y)
        // Whatever is left of it must not stretch the text, which would then hold on to the next movement.
        return available
    }

    private val isAtTop get() = drag.requireOffset() <= drag.anchors.minPosition()

    private fun dragBy(delta: Float) = Offset(0f, drag.dispatchRawDelta(delta))

    private suspend fun settle(velocity: Float) {
        drag.anchoredDrag {
            val scroll = object : ScrollScope {
                override fun scrollBy(pixels: Float): Float {
                    val before = drag.requireOffset()
                    val after = (before + pixels).coerceIn(drag.anchors.minPosition(), drag.anchors.maxPosition())
                    dragTo(after)
                    return after - before
                }
            }
            with(fling) { scroll.performFling(velocity) }
        }
    }
}

/**
 * What a screen shows within its [Sheet]: a [header] that stays at the top, usually with a [SheetHandle], the [content],
 * which scrolls by itself, and a [bottomBar] that stays in view while the sheet shows only its upper part.
 */
@Composable
public fun SheetScaffold(
    title: String?,
    header: @Composable () -> Unit,
    bottomBar: @Composable () -> Unit,
    snackbarHost: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val sheet = checkNotNull(LocalSheet.current) { "There is no sheet around this screen" }
    Layout(
        contents = listOf(header, content, bottomBar, snackbarHost),
        modifier = modifier.semantics { if (title != null) paneTitle = title },
    ) { (headers, contents, bars, snackbars), constraints ->
        val wide = constraints.copy(minWidth = constraints.maxWidth, minHeight = 0)
        val bar = bars.map { it.measure(wide) }
        val barHeight = bar.maxOfOrNull { it.height } ?: 0
        val head = headers.map { it.measure(wide) }
        val headHeight = head.maxOfOrNull { it.height } ?: 0
        val body = contents.map { it.measure(wide.copy(maxHeight = max(0, constraints.maxHeight - headHeight - barHeight))) }
        val snackbar = snackbars.map { it.measure(wide) }
        val height = headHeight + (body.maxOfOrNull { it.height } ?: 0) + barHeight
        layout(constraints.maxWidth, height) {
            head.forEach { it.place(0, 0) }
            body.forEach { it.place(0, headHeight) }
            val visible = max(sheet.firstHeight, sheet.visibleHeight.roundToInt()).coerceAtMost(height)
            bar.forEach { it.place(0, visible - barHeight) }
            snackbar.forEach { it.place(0, visible - barHeight - it.height) }
        }
    }
}

/** Shows that the sheet can be dragged, and lets the screen reader do what a finger does. */
@Composable
public fun SheetHandle(color: Color, modifier: Modifier = Modifier) {
    val sheet = checkNotNull(LocalSheet.current) { "There is no sheet around this handle" }
    val description = stringResource(R.string.sheet_handle)
    val expand = stringResource(R.string.sheet_expand)
    val collapse = stringResource(R.string.sheet_collapse)
    val close = stringResource(R.string.sheet_close)
    val isFull = sheet.drag.targetValue == SheetPosition.Full
    val canExpand = sheet.canExpand && !isFull
    val interactions = remember { MutableInteractionSource() }
    val isFocused by interactions.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(48.dp)
            .then(if (isFocused) Modifier.border(2.dp, color, MaterialTheme.shapes.small) else Modifier)
            .clickable(
                interactionSource = interactions,
                indication = null,
                onClickLabel = if (canExpand) expand else close,
                role = Role.Button,
            ) { if (canExpand) sheet.moveTo(SheetPosition.Full) else sheet.onClose() }
            .semantics {
                contentDescription = description
                if (canExpand) {
                    expand(expand) {
                        sheet.moveTo(SheetPosition.Full)
                        true
                    }
                }
                if (isFull) {
                    collapse(collapse) {
                        sheet.moveTo(SheetPosition.First)
                        true
                    }
                }
                dismiss(close) {
                    sheet.onClose()
                    true
                }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        Box(Modifier.padding(top = 8.dp).size(width = 32.dp, height = 4.dp).background(color, CircleShape))
    }
}
