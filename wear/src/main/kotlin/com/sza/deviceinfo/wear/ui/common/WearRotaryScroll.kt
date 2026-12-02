package com.sza.deviceinfo.wear.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import kotlinx.coroutines.launch

/**
 * Rotary crown and bezel helpers ported from FMS_A `RotarySeek.kt` (DEVINF-0080).
 *
 * DEVINF-0080 deliberate difference from upstream: omits `rotaryActionSteps` and `RotaryStepAccumulator`,
 * which are media-player step/seek helpers unrelated to DeviceInfo scrolling.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.rotaryAction(
    focusRequester: FocusRequester,
    onScroll: (Float) -> Unit
): Modifier = this
    .onRotaryScrollEvent { event ->
        onScroll(event.verticalScrollPixels)
        true
    }
    .focusRequester(focusRequester)
    .focusable()

/**
 * Rotary events are delivered to the focused composable only, and nothing on a watch grants focus by
 * touch, so a screen that never asks for it receives no rotation at all.
 *
 * Asking once is not enough where consumers overlap (FMS_A S2763). The request is therefore keyed on
 * being the newest live consumer in [LocalWearRotaryFocusStack]: a dialog or overlay opening over a
 * list takes the crown while it is there, and closing it makes the list top again, which re-fires the
 * request below. With no stack provided the condition is constant and this behaves as single-consumer.
 */
@Composable
fun rememberRotaryFocus(): FocusRequester {
    val focusRequester = remember { FocusRequester() }
    val stack = LocalWearRotaryFocusStack.current
    val token = remember { Any() }

    DisposableEffect(stack, token) {
        stack?.push(token)
        onDispose { stack?.remove(token) }
    }

    val owned = stack == null || stack.isTop(token)
    LaunchedEffect(owned) {
        if (owned) {
            focusRequester.requestFocus()
        }
    }
    return focusRequester
}

/**
 * Claims rotary focus and consumes every crown turn that reaches it.
 */
@Composable
fun Modifier.rotaryActionSwallow(focusRequester: FocusRequester = rememberRotaryFocus()): Modifier =
    this.rotaryAction(focusRequester) { }

/**
 * Wires explicit rotary scroll and [LocalWearRotaryFocusStack] focus management to a [ScalingLazyListState].
 */
@Composable
fun Modifier.rotaryActionScroll(listState: ScalingLazyListState): Modifier {
    val focusRequester = rememberRotaryFocus()
    val coroutineScope = rememberCoroutineScope()
    return this.rotaryAction(focusRequester) { delta ->
        coroutineScope.launch { listState.scrollBy(delta) }
    }
}

/**
 * Rotary scroll overload for a plain [ScrollState] container, such as an inscribed square scroll box.
 */
@Composable
fun Modifier.rotaryActionScroll(scrollState: ScrollState): Modifier {
    val focusRequester = rememberRotaryFocus()
    val coroutineScope = rememberCoroutineScope()
    return this.rotaryAction(focusRequester) { delta ->
        coroutineScope.launch { scrollState.scrollBy(delta) }
    }
}
