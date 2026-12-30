package com.sza.deviceinfo.wear.ui.common

import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material.TimeTextDefaults
import com.sza.ui.wear.wearScreenInsets

private val BATTERY_BAR_HEIGHT_DP = 2.5.dp
private val BATTERY_BAR_GAP_DP = 1.dp

/** Mirrors the library's private TimeTextDefaults padding, which is what the clock sits inside. */
private val TIME_TEXT_PADDING_DP = 2.dp
private const val CLOCK_SAMPLE_TEXT = "00:00"

/** The screen title: the first item of every list that stands under the clock. */
private const val CLOCK_TITLE_ITEM_INDEX = 0

/** Breathing room between the clock chrome and the first content under it. */
private val CLOCK_CONTENT_GAP = 4.dp

/** Rounding room, so a title resting right under the clock does not flicker it. */
private val CLOCK_SCROLL_SLOP = 2.dp

internal fun isTitleClearOfClock(titleTopPx: Float, titlePaddingPx: Float, clockBottomPx: Float, slopPx: Float) =
    titleTopPx + titlePaddingPx >= clockBottomPx - slopPx

/** Lower edge of the battery bar under the clock, measured from the top of the screen. */
@Composable
private fun wearClockBottom(): Dp {
    val textStyle = TimeTextDefaults.timeTextStyle()
    val clockTextHeight = with(LocalDensity.current) {
        rememberTextMeasurer().measure(CLOCK_SAMPLE_TEXT, textStyle).size.height.toDp()
    }
    return TIME_TEXT_PADDING_DP + clockTextHeight + BATTERY_BAR_GAP_DP + BATTERY_BAR_HEIGHT_DP
}

/**
 * DEVINF-0169: how far below the inset of [wearScreenInsets] the first content of a list has to start so the clock
 * and the battery bar under it do not cover it.
 */
@Composable
fun wearClockClearance(): Dp {
    val topInset = wearScreenInsets().calculateStartPadding(LocalLayoutDirection.current)
    return (wearClockBottom() + CLOCK_CONTENT_GAP - topInset).coerceAtLeast(0.dp)
}

/**
 * DEVINF-0269: whether the title of the list still stands clear of the clock and the battery bar.
 *
 * Retained after adopting `com.sza.ui:wear-kit-core` (DEVINF-0230) because the kit's `rememberClockAtRest`
 * follows item 1, whereas a tall item 1 actions block keeps the clock drawn over a title already scrolled under it.
 */
@Composable
fun rememberTitleClearOfClock(listState: ScalingLazyListState): Boolean {
    val density = LocalDensity.current
    val slopPx = with(density) { CLOCK_SCROLL_SLOP.toPx() }
    val clearancePx = with(density) { wearClockClearance().toPx() }
    val clockBottomPx = with(density) { wearClockBottom().toPx() }
    val atRest by remember(listState, slopPx, clearancePx, clockBottomPx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val title = info.visibleItemsInfo.firstOrNull { it.index == CLOCK_TITLE_ITEM_INDEX }
            when {
                info.totalItemsCount == 0 -> true
                title == null -> false
                // The offset is the item's centre against the viewport's centre (anchor type ItemCenter).
                else -> isTitleClearOfClock(
                    titleTopPx = info.viewportSize.height / 2f + title.offset - title.size / 2f,
                    titlePaddingPx = clearancePx * title.scale,
                    clockBottomPx = clockBottomPx,
                    slopPx = slopPx
                )
            }
        }
    }
    return atRest
}
