package com.sza.deviceinfo.wear.ui.displaycheck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Text
import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.ui.common.LocalWearInterfaceScale
import com.sza.deviceinfo.wear.ui.common.WearActionButton
import com.sza.deviceinfo.wear.ui.common.WearInterfaceScaleScope
import com.sza.deviceinfo.wear.ui.common.WearInterfaceScaleStore
import com.sza.deviceinfo.wear.ui.common.fitTextStyleToWidth
import com.sza.deviceinfo.wear.ui.common.rememberTitleClearOfClock
import com.sza.deviceinfo.wear.ui.common.wearClockClearance
import com.sza.deviceinfo.wear.ui.theme.DeviceInfoWearTheme
import com.sza.deviceinfo.wear.ui.theme.LocalWearColorScheme
import com.sza.deviceinfo.wear.ui.theme.WearColorSchemeStore
import com.sza.ui.wear.LocalWearRotaryFocusStack
import com.sza.ui.wear.WEAR_LIST_NO_ANCHOR
import com.sza.ui.wear.WearListColumn
import com.sza.ui.wear.WearRotaryFocusStack
import com.sza.ui.wear.WearScreenScaffold
import com.sza.ui.wear.rememberWearListState
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.math.abs

/**
 * Display & Touch check for the watch (DEVINF-0112): the round-screen color cycle (dead pixels, burn-in) and a touch
 * plus rotary crown or bezel response check. Zero permission, nothing saved. Back (left-edge swipe back or the side
 * button) leaves a running check at once and then the screen.
 *
 * DEVINF-0250: inside-grid strokes and multi-touch gestures consume pointer events and disallow parent
 * swipe-to-dismiss interception so left-to-right drags paint cells without closing the test; single-finger touches
 * starting inside the physical left-edge strip stay unconsumed so Wear OS swipe-to-dismiss still fires BackHandler.
 *
 * Deliberate difference from the phone: no Max brightness toggle (the watch keeps its own brightness policy) and
 * the touch grid is coarser (PARITY_MATRIX). The phone module holds its own copy of the cycle rules.
 */
@AndroidEntryPoint
class WearDisplayCheckActivity : ComponentActivity() {

    @Inject lateinit var interfaceScale: WearInterfaceScaleStore
    @Inject lateinit var colorScheme: WearColorSchemeStore

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_DeviceInfoWear)
        super.onCreate(savedInstanceState)
        setContent {
            val rotaryFocus = remember { WearRotaryFocusStack() }
            CompositionLocalProvider(
                LocalWearInterfaceScale provides interfaceScale,
                LocalWearColorScheme provides colorScheme,
                LocalWearRotaryFocusStack provides rotaryFocus,
            ) {
                WearInterfaceScaleScope(interfaceScale.percent) {
                    DeviceInfoWearTheme(scheme = colorScheme.scheme) {
                        DisplayCheckScreen(onExit = ::finish)
                    }
                }
            }
        }
    }
}

private enum class CheckMode { CARD, COLORS, TOUCH }

private val PANELS = listOf(
    Color.Black,
    Color.White,
    Color.Red,
    Color.Green,
    Color.Blue,
    Color(0xFF808080),
)

private const val HINT_VISIBLE_MS = 2000L
private val CARD_SPACING = 8.dp
private val TITLE_HORIZONTAL_INSET = 24.dp

@Composable
private fun DisplayCheckScreen(onExit: () -> Unit) {
    var mode by remember { mutableStateOf(CheckMode.CARD) }
    val listState = rememberWearListState(initialCenterItemIndex = WEAR_LIST_NO_ANCHOR)
    BackHandler(enabled = mode != CheckMode.CARD) { mode = CheckMode.CARD }
    when (mode) {
        CheckMode.CARD -> CheckCard(listState = listState, onSelect = { mode = it }, onExit = onExit)
        CheckMode.COLORS -> ColorsCheck()
        CheckMode.TOUCH -> TouchCheck()
    }
}

@Composable
private fun CheckCard(listState: ScalingLazyListState, onSelect: (CheckMode) -> Unit, onExit: () -> Unit) {
    val showClock = rememberTitleClearOfClock(listState)
    WearScreenScaffold(
        contentPadding = PaddingValues(0.dp),
        scrollState = null,
        showTimeText = showClock,
        hierarchicalFocus = true,
        positionIndicator = { PositionIndicator(listState) },
    ) {
        val clockClearance = wearClockClearance()
        WearListColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(CARD_SPACING),
        ) {
            item {
                val title = stringResource(R.string.display_check_title)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = TITLE_HORIZONTAL_INSET)
                        .padding(top = clockClearance),
                ) {
                    val baseStyle = MaterialTheme.typography.caption1
                    val style = if (constraints.hasBoundedWidth) {
                        fitTextStyleToWidth(title, baseStyle, constraints.maxWidth)
                    } else {
                        baseStyle
                    }
                    Text(
                        text = title,
                        style = style,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            item {
                WearActionButton(
                    label = stringResource(R.string.display_check_colors),
                    icon = null,
                    enabled = true,
                    onClick = { onSelect(CheckMode.COLORS) },
                )
            }
            item {
                WearActionButton(
                    label = stringResource(R.string.display_check_touch),
                    icon = null,
                    enabled = true,
                    onClick = { onSelect(CheckMode.TOUCH) },
                )
            }
            item {
                val exitHint = stringResource(R.string.display_check_exit_hint)
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onExit),
                ) {
                    val baseStyle = MaterialTheme.typography.caption2
                    val style = if (constraints.hasBoundedWidth) {
                        fitTextStyleToWidth(exitHint, baseStyle, constraints.maxWidth)
                    } else {
                        baseStyle
                    }
                    Text(
                        text = exitHint,
                        style = style,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ColorsCheck() {
    var panel by remember { mutableIntStateOf(0) }
    var hintVisible by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(HINT_VISIBLE_MS)
        hintVisible = false
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PANELS[panel])
            .clickable { panel = (panel + 1) % PANELS.size },
        contentAlignment = Alignment.Center,
    ) {
        if (hintVisible) {
            Text(
                text = stringResource(R.string.display_check_colors_hint),
                style = MaterialTheme.typography.caption2,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(Color(0xAA000000))
                    .padding(8.dp),
            )
        }
    }
}

@Composable
private fun TouchCheck() {
    val touched = remember { mutableStateOf(setOf<Int>()) }
    var fingers by remember { mutableIntStateOf(0) }
    var crown by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    val view = LocalView.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onRotaryScrollEvent {
                if (abs(it.verticalScrollPixels) > 0f) crown += 1
                true
            }
            .focusRequester(focus)
            .focusable()
            .pointerInput(view) {
                // Read the Activity view's unscaled physical density so WearInterfaceScaleScope (115-150%) does not
                // widen the left-edge dismiss strip into the touch grid.
                val physicalDensity = view.resources.displayMetrics.density
                awaitPointerEventScope {
                    val gestureState = WearTouchGestureState()
                    var interceptDisallowed = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        fingers = pressed.size
                        val firstPressedX = pressed.firstOrNull()?.position?.x ?: 0f
                        val consumeForGrid = gestureState.onPointerFrame(
                            pressedCount = pressed.size,
                            firstPressedX = firstPressedX,
                            widthPx = size.width,
                            physicalDensity = physicalDensity,
                        )
                        if (pressed.isNotEmpty() && consumeForGrid && !interceptDisallowed) {
                            view.parent?.requestDisallowInterceptTouchEvent(true)
                            interceptDisallowed = true
                        }
                        if (event.type != PointerEventType.Release) {
                            val add = pressed.mapNotNull { change ->
                                WearDisplayCheckLogic.cellAt(
                                    x = change.position.x,
                                    y = change.position.y,
                                    width = size.width,
                                    height = size.height,
                                ).takeIf { it >= 0 }
                            }
                            if (add.isNotEmpty()) touched.value = touched.value + add
                        }
                        if (consumeForGrid) {
                            event.changes.forEach { it.consume() }
                        }
                        if (pressed.isEmpty() && interceptDisallowed) {
                            view.parent?.requestDisallowInterceptTouchEvent(false)
                            interceptDisallowed = false
                        }
                    }
                }
            }
            .drawBehind {
                val cw = size.width / WearDisplayCheckLogic.GRID
                val ch = size.height / WearDisplayCheckLogic.GRID
                touched.value.forEach { cell ->
                    drawRect(
                        color = Color(0xFF2E7D32),
                        topLeft = Offset((cell % WearDisplayCheckLogic.GRID) * cw, (cell / WearDisplayCheckLogic.GRID) * ch),
                        size = Size(cw, ch),
                    )
                }
                for (i in 0..WearDisplayCheckLogic.GRID) {
                    drawLine(Color.Gray, Offset(i * cw, 0f), Offset(i * cw, size.height))
                    drawLine(Color.Gray, Offset(0f, i * ch), Offset(size.width, i * ch))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = stringResource(R.string.display_check_touch_count, fingers),
                style = MaterialTheme.typography.caption1,
                color = Color.White,
            )
            Text(
                text = stringResource(R.string.display_check_touch_crown, crown.toString()),
                style = MaterialTheme.typography.caption1,
                color = Color.White,
            )
        }
    }
}
