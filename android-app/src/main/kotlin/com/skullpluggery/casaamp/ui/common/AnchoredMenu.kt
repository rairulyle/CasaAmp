package com.skullpluggery.casaamp.ui.common

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.snap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Text
import com.skullpluggery.casaamp.theme.AppIcons
import com.skullpluggery.casaamp.theme.CasaMotion
import com.skullpluggery.casaamp.theme.CasaSpace
import com.skullpluggery.casaamp.theme.CasaTheme
import com.skullpluggery.casaamp.theme.CasaType
import com.skullpluggery.casaamp.theme.LocalEffects
import com.skullpluggery.casaamp.ui.common.theme.CasaFocus
import com.skullpluggery.casaamp.ui.common.theme.InitialFocusEffect
import com.skullpluggery.casaamp.ui.common.theme.tryRequestFocus
import com.skullpluggery.casaamp.volumeKeyOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/* Six of these, the most a list has, fit between the library's sort chip and the screen's bottom margin. */
val MenuRowHeight = 36.dp

private val menuKeys = setOf(
    Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight, Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.Back, Key.Escape, Key.Tab,
)

internal fun menuTakes(key: Key, type: KeyEventType, onPressed: () -> Unit, toPage: () -> Boolean): Boolean {
    if (type == KeyEventType.KeyDown) onPressed()
    return key !in menuKeys && toPage()
}

internal fun menuRoom(layout: WindowLayout): Dp = layout.height - layout.edges.top - layout.edges.bottom

/* Hears of every message the screen shows. */
val LocalMessageShown = staticCompositionLocalOf<Flow<Unit>> { emptyFlow() }

/* Says something in the place for messages. */
val LocalSays = staticCompositionLocalOf<(PlaybackMessage) -> Unit> { {} }

/* To be told of a finger or a key in a window other than the app's own, which does not see it. */
val LocalInputUsed = staticCompositionLocalOf<() -> Unit> { {} }

/* A window of its own, over the page: the control keeps its focus under it. It closes when a message shows, which it would
   cover. Keys that are not the menu's (the media and search keys) go to the activity, which would not see them otherwise.
   Once closed it is only a picture that goes back into its control: focus, keys and touches are the page's again at once. */
@Composable
fun AnchoredMenu(open: Boolean, onClose: () -> Unit, onCovers: (Boolean) -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    var leaves by remember { mutableStateOf(false) }
    val times = remember { TimesOpened() }.count(open)
    /* Opened again while it leaves it is another one, which takes focus as every menu does. */
    if (open || leaves) key(times) { MenuWindow(open, onClose, onLeaves = { leaves = it }, onCovers, content) }
}

private class TimesOpened {
    private var times = 0
    private var wasOpen = false

    fun count(open: Boolean): Int {
        if (open && !wasOpen) times++
        wasOpen = open
        return times
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MenuWindow(open: Boolean, onClose: () -> Unit, onLeaves: (Boolean) -> Unit, onCovers: (Boolean) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val activity = LocalActivity.current
    val density = LocalDensity.current
    val layout = LocalWindowLayout.current
    val motion = LocalEffects.current.motion
    val visible = remember { MutableTransitionState(false) }.apply { targetState = open }
    val shown = rememberTransition(visible, label = "menu").animateFloat(
        transitionSpec = { if (!motion) CasaMotion.menuFades else if (targetState) CasaMotion.menuOpens else CasaMotion.menuCloses },
        label = "menuShown",
    ) { if (it) 1f else 0f }
    val come = remember(shown, motion) { MenuCome(shown, motion) }
    val position = remember(density, layout, come) { UnderAnchor(density, layout.edges, onCovers) { come.origin = it } }
    val leaves by rememberUpdatedState(onLeaves)
    LaunchedEffect(visible) { snapshotFlow { visible.currentState || visible.targetState }.collect { leaves(it) } }
    val scrolling = remember(density) { ScrollOnlyAsNeeded(margin = with(density) { CasaSpace.small.toPx() }) }
    val messageShown = LocalMessageShown.current
    val inputUsed = LocalInputUsed.current
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(messageShown) { messageShown.collect { close() } }
    Popup(popupPositionProvider = position, onDismissRequest = onClose, properties = PopupProperties(focusable = open)) {
        HandsOnKeys(volumeKeyOf.keys)
        ClosesByTouchBeside { close() }
        Box(modifier = Modifier.outOfReach(!open).onTouched(inputUsed).ignoresPressFromBefore().onPreviewKeyEvent { event ->
            menuTakes(event.key, event.type, inputUsed) { activity?.dispatchKeyEvent(event.nativeKeyEvent) == true }
        }) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides scrolling, LocalMenuCome provides come) {
                Column(
                    modifier = Modifier
                        .comes(come)
                        .background(CasaTheme.colors.surface, CasaTheme.shapes.card)
                        .border(CasaSpace.hairline, CasaTheme.colors.outline, CasaTheme.shapes.card)
                        .heightIn(max = menuRoom(layout))
                        .verticalScroll(rememberScrollState())
                        .padding(CasaSpace.small)
                        .width(IntrinsicSize.Max),
                    content = content,
                )
            }
        }
    }
}

private fun Modifier.outOfReach(isOut: Boolean): Modifier = if (!isOut) this else pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
}

/* How far a menu has come out of its control, from 0 to 1, and from which of its corners. */
@Stable
private class MenuCome(shown: State<Float>, val moves: Boolean) {
    private var rows = 0
    var origin by mutableStateOf(TransformOrigin(1f, 0f))
    val shown by shown

    fun nextRow(): Int = rows++
}

private val LocalMenuCome = staticCompositionLocalOf<MenuCome?> { null }

private fun Modifier.comes(come: MenuCome) = graphicsLayer {
    val shown = come.shown.coerceIn(0f, 1f)
    alpha = if (come.moves) (shown / CasaMotion.MENU_SOLID_BY).coerceAtMost(1f) else shown
    transformOrigin = come.origin
    scaleX = menuScale(shown, come.moves)
    scaleY = scaleX
}

/* On a menu's row: it settles a little after those before it. */
@Composable
private fun Modifier.settles(): Modifier {
    val come = LocalMenuCome.current ?: return this
    val row = remember(come) { come.nextRow() }
    return graphicsLayer {
        if (!come.moves) return@graphicsLayer
        val here = menuRowCome(come.shown, row)
        alpha = here
        translationY = (1f - here) * CasaMotion.menuRowRise.toPx() * if (come.origin.pivotFractionY == 0f) -1 else 1
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

internal fun menuScale(shown: Float, motion: Boolean): Float = if (motion) CasaMotion.MENU_FROM + (1f - CasaMotion.MENU_FROM) * shown else 1f

/* The rows far down a long menu come with the last of these. */
private const val LAST_ROW_APART = 8

internal fun menuRowCome(shown: Float, row: Int): Float {
    val behind = row.coerceAtMost(LAST_ROW_APART) * CasaMotion.MENU_ROW_STEP
    return ((shown - behind) / (1f - LAST_ROW_APART * CasaMotion.MENU_ROW_STEP)).coerceIn(0f, 1f)
}

/* The corner of the menu that is nearest to the middle of its control. */
internal fun menuOrigin(anchor: IntRect, at: IntOffset, menu: IntSize) = TransformOrigin(
    pivotFractionX = if (anchor.center.x * 2 >= at.x * 2 + menu.width) 1f else 0f,
    pivotFractionY = if (anchor.center.y * 2 >= at.y * 2 + menu.height) 1f else 0f,
)

/* From a window other than the app's own: with nothing focused in it, as when opened by touch, no key handler in it hears a key. */
@Composable
internal fun HandsOnKeys(keys: Set<Int>) {
    val activity = LocalActivity.current
    val view = LocalView.current
    DisposableEffect(view, activity, keys) {
        val listener = View.OnUnhandledKeyEventListener { _, event -> event.keyCode in keys && activity?.dispatchKeyEvent(event) == true }
        view.addOnUnhandledKeyEventListener(listener)
        onDispose { view.removeOnUnhandledKeyEventListener(listener) }
    }
}

internal enum class BesideUse { NotOurs, Held, Closes }

/* A finger put down beside the menu. The popup itself closes at once, and a swipe back from the screen's edge begins with
   that: the page would then get the rest of the swipe and leave too. The system cancels the touch such a swipe began with. */
internal class TouchBeside {
    private var began = false

    fun use(action: Int, inside: Boolean): BesideUse {
        if (action == MotionEvent.ACTION_DOWN) began = !inside
        return when {
            !began || action == MotionEvent.ACTION_OUTSIDE -> BesideUse.NotOurs
            action == MotionEvent.ACTION_UP -> BesideUse.Closes
            else -> BesideUse.Held
        }
    }
}

/* Only a touch that nothing in the menu took gets to the outermost view of its window. */
@SuppressLint("ClickableViewAccessibility")
@Composable
private fun ClosesByTouchBeside(close: () -> Unit) {
    val popup = LocalView.current.rootView
    val closes by rememberUpdatedState(close)
    DisposableEffect(popup) {
        val beside = TouchBeside()
        popup.setOnTouchListener { view, event ->
            val use = beside.use(event.actionMasked, inside = event.x >= 0 && event.y >= 0 && event.x < view.width && event.y < view.height)
            if (use == BesideUse.Closes) closes()
            use != BesideUse.NotOurs
        }
        onDispose { popup.setOnTouchListener(null) }
    }
}

typealias MenuContent = @Composable ColumnScope.(close: () -> Unit) -> Unit

/* A control that drops a menu under it; `menu` is given what closes it. A menu that covers the control hides it unless
   `staysVisible`: a small one's focus ring would show around the menu's corners. */
@Composable
fun MenuAnchor(
    menu: MenuContent,
    modifier: Modifier = Modifier,
    staysVisible: Boolean = false,
    onOpen: (Boolean) -> Unit = {},
    control: @Composable (open: () -> Unit) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    var covered by remember { mutableStateOf(false) }
    if (open) {
        DisposableEffect(Unit) {
            onOpen(true)
            onDispose { onOpen(false) }
        }
    }
    Box(modifier = modifier) {
        Box(modifier = Modifier.alpha(if (open && covered && !staysVisible) 0f else 1f)) { control { open = true } }
        AnchoredMenu(open, onClose = { open = false }, onCovers = { covered = it }) { menu { open = false } }
    }
}

@Composable
fun MenuChip(text: String, modifier: Modifier = Modifier, description: String = text, menu: MenuContent) {
    MenuAnchor(menu, modifier) { open ->
        CasaPill(text = text, onClick = open, endIcon = AppIcons.Expand, modifier = Modifier.semantics { contentDescription = description })
    }
}

private val checkSize = 18.dp

/* The rows of a menu that picks one of `options`: it opens on the one in use, which is ticked. */
@Composable
fun <T> ChoiceRows(options: List<T>, current: T, label: @Composable (T) -> String, onChoose: (T) -> Unit, endIcon: @Composable (T) -> Unit = {}) {
    val currentFocus = remember { FocusRequester() }
    InitialFocusEffect { currentFocus.tryRequestFocus() }
    options.forEach { option ->
        val chosen = option == current
        ChoiceRow(
            text = label(option),
            chosen = chosen,
            onClick = { onChoose(option) },
            modifier = if (chosen) Modifier.focusRequester(currentFocus) else Modifier,
            endIcon = { endIcon(option) },
        )
    }
}

@Composable
fun ChoiceRow(
    text: String,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = CasaType.body,
    height: Dp = LocalWindowLayout.current.menuRowHeight,
    endIcon: @Composable () -> Unit = {},
) {
    val lit by animateFloatAsState(if (chosen) 1f else 0f, if (LocalEffects.current.motion) CasaMotion.destinationLights() else snap(), label = "choice")
    MenuRow(text = text, onClick = onClick, modifier = modifier.semantics { selected = chosen }, lit = lit, textStyle = textStyle, height = height, endIcon = endIcon) {
        CasaIcon(
            icon = AppIcons.Check,
            contentDescription = null,
            modifier = Modifier.size(checkSize).alpha(lit),
        )
    }
}

private class UnderAnchor(density: Density, edges: Edges, private val onCovers: (Boolean) -> Unit, private val onOrigin: (TransformOrigin) -> Unit) : PopupPositionProvider {
    private val gap = with(density) { CasaSpace.small.roundToPx() }
    private val margin = with(density) { IntOffset(maxOf(edges.start, edges.end).roundToPx(), maxOf(edges.top, edges.bottom).roundToPx()) }

    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset =
        menuPosition(anchorBounds, windowSize, popupContentSize, gap, margin).also {
            onCovers(it.y < anchorBounds.bottom && it.y + popupContentSize.height > anchorBounds.top)
            onOrigin(menuOrigin(anchorBounds, it, popupContentSize))
        }
}

/* Under the anchor with their right edges in line, or above it where only there is room. With room on neither side it is moved
   up as far as the screen's margin asks and covers the anchor, whose choice it shows ticked. */
internal fun menuPosition(anchor: IntRect, window: IntSize, menu: IntSize, gap: Int, margin: IntOffset) = IntOffset(
    x = (anchor.right - menu.width).coerceAtMost(window.width - margin.x - menu.width).coerceAtLeast(margin.x),
    y = (anchor.bottom + gap).let { under ->
        val above = anchor.top - gap - menu.height
        val lowest = window.height - margin.y - menu.height
        if (under > lowest && above >= margin.y) above else under.coerceAtMost(lowest).coerceAtLeast(margin.y)
    },
)

@Composable
fun MenuRow(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    lit: Float = 0f,
    textColor: Color = Color.Unspecified,
    textStyle: TextStyle = CasaType.body,
    height: Dp = LocalWindowLayout.current.menuRowHeight,
    endIcon: @Composable () -> Unit = {},
    icon: @Composable () -> Unit = {},
) {
    CasaSurface(
        onClick = onClick,
        modifier = modifier.settles().fillMaxWidth().height(height),
        shape = ClickableSurfaceDefaults.shape(CasaTheme.shapes.card),
        colors = CasaFocus.colors(container = CasaTheme.colors.fill.let { it.copy(alpha = it.alpha * lit) }),
        border = CasaFocus.border(CasaTheme.shapes.card),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(
            modifier = Modifier.height(height).padding(start = CasaSpace.control, end = CasaSpace.large),
            horizontalArrangement = Arrangement.spacedBy(CasaSpace.control),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Text(text = text, style = textStyle, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            endIcon()
        }
    }
}
