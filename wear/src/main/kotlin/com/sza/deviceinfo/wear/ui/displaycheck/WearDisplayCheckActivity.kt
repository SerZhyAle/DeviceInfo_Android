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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.ui.common.WearActionButton
import kotlinx.coroutines.delay
import timber.log.Timber
import kotlin.math.abs

/**
 * Display & Touch check for the watch (DEVINF-0112): the round-screen color cycle (dead pixels, burn-in) and a touch
 * plus rotary crown or bezel response check. Zero permission, nothing saved. Back (swipe back or the side button)
 * leaves a running check at once and then the screen.
 *
 * Deliberate difference from the phone: no Max brightness toggle (the watch keeps its own brightness policy) and
 * the touch grid is coarser (PARITY_MATRIX). The phone module holds its own copy of the cycle rules.
 */
class WearDisplayCheckActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_DeviceInfoWear)
        super.onCreate(savedInstanceState)
        Timber.d("DEVINF-0112: watch display check opened")
        setContent {
            MaterialTheme { DisplayCheckScreen(onExit = ::finish) }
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

private const val GRID = 5
private const val HINT_VISIBLE_MS = 2000L

@Composable
private fun DisplayCheckScreen(onExit: () -> Unit) {
    var mode by remember { mutableStateOf(CheckMode.CARD) }
    BackHandler(enabled = mode != CheckMode.CARD) { mode = CheckMode.CARD }
    when (mode) {
        CheckMode.CARD -> Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colors.background)
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.display_check_title),
                style = MaterialTheme.typography.caption1,
                textAlign = TextAlign.Center,
            )
            WearActionButton(
                label = stringResource(R.string.display_check_colors),
                icon = null,
                enabled = true,
                onClick = { mode = CheckMode.COLORS },
            )
            WearActionButton(
                label = stringResource(R.string.display_check_touch),
                icon = null,
                enabled = true,
                onClick = { mode = CheckMode.TOUCH },
            )
            Text(
                text = stringResource(R.string.display_check_exit_hint),
                style = MaterialTheme.typography.caption2,
                textAlign = TextAlign.Center,
                modifier = Modifier.clickable(onClick = onExit),
            )
        }
        CheckMode.COLORS -> ColorsCheck()
        CheckMode.TOUCH -> TouchCheck()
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
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        fingers = pressed.size
                        if (event.type != PointerEventType.Release) {
                            val add = pressed.mapNotNull { change ->
                                val x = change.position.x
                                val y = change.position.y
                                if (x < 0f || y < 0f || x > size.width || y > size.height) {
                                    null
                                } else {
                                    val col = (x / size.width * GRID).toInt().coerceIn(0, GRID - 1)
                                    val row = (y / size.height * GRID).toInt().coerceIn(0, GRID - 1)
                                    row * GRID + col
                                }
                            }
                            if (add.isNotEmpty()) touched.value = touched.value + add
                        }
                        event.changes.forEach { it.consume() }
                    }
                }
            }
            .drawBehind {
                val cw = size.width / GRID
                val ch = size.height / GRID
                touched.value.forEach { cell ->
                    drawRect(
                        color = Color(0xFF2E7D32),
                        topLeft = Offset((cell % GRID) * cw, (cell / GRID) * ch),
                        size = Size(cw, ch),
                    )
                }
                for (i in 0..GRID) {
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
