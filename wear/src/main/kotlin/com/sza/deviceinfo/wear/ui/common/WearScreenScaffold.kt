package com.sza.deviceinfo.wear.ui.common

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.ExperimentalWearFoundationApi
import androidx.wear.compose.foundation.HierarchicalFocusCoordinator
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.material.LocalContentColor
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.TimeTextDefaults
import timber.log.Timber
import kotlin.math.sqrt

/** Warning threshold percentage: above it the bar is neutral white (FMS_A S3100). */
private const val BATTERY_HIGH_THRESHOLD = 25

/** Critical threshold percentage: at it or below the bar is red (FMS_A S3100). */
private const val BATTERY_LOW_THRESHOLD = 10

/** Full battery scale percentage. */
private const val BATTERY_FULL_PERCENT = 100

private const val BATTERY_COLOR_HIGH_HEX = 0xFFFFFFFFL
private const val BATTERY_COLOR_MEDIUM_HEX = 0xFFFFC107L
private const val BATTERY_COLOR_LOW_HEX = 0xFFF44336L
private const val BATTERY_TRACK_COLOR_HEX = 0x66000000L
private const val BATTERY_COLOR_MEDIUM_LIGHT_HEX = 0xFFB26A00L
private const val BATTERY_LIGHT_TRACK_ALPHA = 0.20f

private val BATTERY_COLOR_HIGH = Color(BATTERY_COLOR_HIGH_HEX)
private val BATTERY_COLOR_MEDIUM = Color(BATTERY_COLOR_MEDIUM_HEX)
private val BATTERY_COLOR_LOW = Color(BATTERY_COLOR_LOW_HEX)
private val BATTERY_TRACK_COLOR = Color(BATTERY_TRACK_COLOR_HEX)
private val BATTERY_COLOR_MEDIUM_LIGHT = Color(BATTERY_COLOR_MEDIUM_LIGHT_HEX)

private val BATTERY_BAR_WIDTH_DP = 36.dp
private val BATTERY_BAR_HEIGHT_DP = 2.5.dp
private val BATTERY_BAR_CORNER_RADIUS_DP = 1.25.dp
private val BATTERY_BAR_GAP_DP = 1.dp

/** Mirrors the library's private TimeTextDefaults padding, which is what the clock sits inside. */
private val TIME_TEXT_PADDING_DP = 2.dp
private const val CLOCK_SAMPLE_TEXT = "00:00"

/** The item the library's `scrollAway(ScalingLazyListState)` follows by default (FMS_A S4073). */
private const val CLOCK_ANCHOR_ITEM_INDEX = 1

/** Rounding room around the centre line, so an item resting on it does not flicker the clock. */
private val CLOCK_SCROLL_SLOP = 2.dp

/**
 * Share of the shorter screen edge kept clear of controls on a round display. A chord near the top
 * or bottom of a circle is far shorter than the diameter, so an overlay that reaches an edge loses
 * its ends unless it is inset in proportion to the screen instead of by a fixed dp value.
 */
private const val ROUND_INSET_FRACTION = 0.10f

/**
 * Lightness at which a pinned container stops being dark. An explicit opaque background opposes the
 * colour actually painted rather than the one the palette declares (FMS_A S2522).
 */
private const val PINNED_LUMINANCE_MIDPOINT = 0.5f

/** A square screen clips nothing, so the inset only has to keep content off the bezel. */
private val SQUARE_INSET = 4.dp

/**
 * Share of the shorter edge a square may take before its corners leave a round display.
 *
 * The largest square inscribed in a circle has a side of the diameter divided by the square root of
 * two, about 0.707; 0.70 keeps a margin under that.
 */
private const val ROUND_SQUARE_FRACTION = 0.70f

/** Shorter screen edge below which a screen is compact. */
private const val COMPACT_SCREEN_BREAKPOINT_DP = 225

/**
 * The two scroll positions a browse-style screen owns: its list, and the state block that stands in
 * for the list when there is nothing to list.
 */
data class WearScreenScrolls(
    val list: ScalingLazyListState,
    val stateBlock: ScrollState
)

/**
 * Common root for every screen in the module: a Wear [Scaffold] that draws [TimeText] with Play WO-V16
 * whole-or-absent scroll hiding, [WearBatteryBar], proportional round insets, and [LocalContentColor].
 *
 * DEVINF-0080 / DEVINF-0082 deliberate differences from upstream:
 * - Excludes FMS_A's `WearAppBackground` / `LocalWearWallpaperState` wallpaper scrim and paints
 *   `MaterialTheme.colors.background` when [background] is [Color.Transparent].
 * - Excludes `WearGeometryMode.ORIGINAL` Play-rejected branches so only Play-compliant round geometry
 *   and WO-V16 clock hiding are used.
 * - Retains DeviceInfo's `HierarchicalFocusCoordinator(requiresFocus = { true })` wrapper.
 * - Adapts `TimeText` shadow (`Shadow.None` on light surfaces) and `WearBatteryBar` colours for
 *   light palettes so top chrome stays legible without a dark wallpaper scrim.
 */
@Composable
@OptIn(ExperimentalWearFoundationApi::class)
@Suppress("LongParameterList")
fun WearScreenScaffold(
    modifier: Modifier = Modifier,
    positionIndicator: (@Composable () -> Unit)? = null,
    pageIndicator: (@Composable () -> Unit)? = null,
    scrollState: ScalingLazyListState? = null,
    showTimeText: Boolean = true,
    contentPadding: PaddingValues = wearScreenInsets(),
    background: Color = Color.Transparent,
    content: @Composable BoxScope.() -> Unit
) {
    val contentColor = when {
        background == Color.Transparent -> MaterialTheme.colors.onBackground
        background.luminance() < PINNED_LUMINANCE_MIDPOINT -> Color.White
        else -> Color.Black
    }
    val containerBackground = if (background == Color.Transparent) {
        MaterialTheme.colors.background
    } else {
        background
    }
    val isLightSurface = containerBackground.luminance() >= PINNED_LUMINANCE_MIDPOINT

    HierarchicalFocusCoordinator(requiresFocus = { true }) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            positionIndicator = positionIndicator,
            pageIndicator = pageIndicator,
            timeText = if (showTimeText) {
                {
                    val textStyle = TimeTextDefaults.timeTextStyle().copy(
                        color = contentColor,
                        shadow = if (isLightSurface) {
                            Shadow.None
                        } else {
                            Shadow(
                                color = Color.Black,
                                offset = Offset.Zero,
                                blurRadius = 6f
                            )
                        }
                    )
                    val batteryLevel = rememberBatteryLevel()
                    val clockTextHeight = with(LocalDensity.current) {
                        rememberTextMeasurer().measure(CLOCK_SAMPLE_TEXT, textStyle).size.height.toDp()
                    }
                    // FMS_A S4073 / Play WO-V16: show the clock whole while item 1 is at rest, or
                    // omit it altogether once the list scrolls past the centre line.
                    val clockAtRest = rememberClockAtRest(scrollState)
                    LaunchedEffect(clockAtRest, batteryLevel) {
                        Timber.d("DEVINF-0080: scaffold clockAtRest=%b batteryLevel=%d", clockAtRest, batteryLevel)
                    }
                    if (clockAtRest) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            TimeText(timeTextStyle = textStyle)
                            WearBatteryBar(
                                batteryLevel = batteryLevel,
                                isLightSurface = isLightSurface,
                                contentColor = contentColor,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = TIME_TEXT_PADDING_DP + clockTextHeight + BATTERY_BAR_GAP_DP)
                            )
                        }
                    }
                }
            } else {
                null
            }
        ) {
            CompositionLocalProvider(LocalContentColor provides contentColor) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(containerBackground)
                        .padding(contentPadding),
                    contentAlignment = Alignment.Center,
                    content = content
                )
            }
        }
    }
}

/**
 * Padding that keeps content inside the visible area of the current screen.
 *
 * Derived from the shape and size the platform reports, never from a single hardcoded device.
 */
@Composable
fun wearScreenInsets(): PaddingValues = PaddingValues(uniformRoundInset())

@Composable
private fun uniformRoundInset(): Dp {
    val configuration = LocalConfiguration.current
    return if (configuration.isScreenRound) {
        val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
        shorterEdge * ROUND_INSET_FRACTION
    } else {
        SQUARE_INSET
    }
}

/** Side of the largest square this display can draw whole. */
@Composable
fun wearMaxSquareSide(): Dp {
    val configuration = LocalConfiguration.current
    val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    return if (configuration.isScreenRound) {
        shorterEdge * ROUND_SQUARE_FRACTION
    } else {
        shorterEdge - SQUARE_INSET * 2
    }
}

/** Clearance between the largest square [wearMaxSquareSide] admits and the edge of the display. */
@Composable
fun wearRingInset(): Dp {
    val configuration = LocalConfiguration.current
    return if (configuration.isScreenRound) {
        val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
        (shorterEdge - wearMaxSquareSide()) / 2
    } else {
        SQUARE_INSET
    }
}

/** Clearance a control needs when it stands at the middle of the left or right side. */
@Composable
fun wearSideBandInset(controlHeight: Dp): Dp {
    val configuration = LocalConfiguration.current
    if (!configuration.isScreenRound) {
        return SQUARE_INSET
    }
    val radius = wearScreenRadius()
    return sagitta(radius, controlHeight.value / 2).dp.coerceAtLeast(SQUARE_INSET)
}

/** Horizontal clearance a full-width element needs when its worst edge stands [edgeOffset] from top/bottom. */
@Composable
fun wearChordInset(edgeOffset: Dp): Dp {
    val configuration = LocalConfiguration.current
    if (!configuration.isScreenRound) {
        return uniformRoundInset()
    }
    val radius = wearScreenRadius()
    val distanceFromCentre = (radius - edgeOffset.value).coerceIn(0f, radius)
    return sagitta(radius, distanceFromCentre).dp.coerceAtLeast(SQUARE_INSET)
}

/** How far from the top or bottom edge a band of fixed width [bandWidth] must stand to fit the arc. */
@Composable
fun wearBandEdgeOffset(bandWidth: Dp): Dp {
    val configuration = LocalConfiguration.current
    if (!configuration.isScreenRound) {
        return uniformRoundInset()
    }
    val radius = wearScreenRadius()
    return sagitta(radius, bandWidth.value / 2).dp.coerceAtLeast(SQUARE_INSET)
}

/** How far above the bottom of the display a scrolling viewport has to end. */
@Composable
fun wearScrollViewportInset(): Dp = wearRingInset()

/** Side of a square panel that stands alone in the middle of the display. */
@Composable
fun wearCenteredSquareSide(): Dp = wearMaxSquareSide()

/**
 * Where a band stands beneath the centred [wearCenteredSquareSide] panel, and how wide it may be.
 */
data class WearBandPlacement(val bottomOffset: Dp, val maxWidth: Dp)

/** Placement of a band of [bandHeight] directly beneath the centred square panel. */
@Composable
fun wearBelowSquareBand(bandHeight: Dp): WearBandPlacement {
    val configuration = LocalConfiguration.current
    if (!configuration.isScreenRound) {
        return WearBandPlacement(bottomOffset = 0.dp, maxWidth = Dp.Infinity)
    }
    val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    val bottomOffset = ((shorterEdge - wearCenteredSquareSide()) / 2 - bandHeight).coerceAtLeast(0.dp)
    val sideClearance = wearChordInset(bottomOffset) + SQUARE_INSET
    return WearBandPlacement(
        bottomOffset = bottomOffset,
        maxWidth = (shorterEdge - sideClearance * 2).coerceAtLeast(0.dp)
    )
}

/** Side of the largest square that stays whole when a block of [extraHeight] stands beneath it. */
@Composable
fun wearStackedSquareSide(extraHeight: Dp): Dp {
    val configuration = LocalConfiguration.current
    val shorterEdge = minOf(configuration.screenWidthDp, configuration.screenHeightDp).dp
    val unbounded = if (!configuration.isScreenRound) {
        shorterEdge - SQUARE_INSET * 2 - extraHeight
    } else if (extraHeight <= 0.dp) {
        wearMaxSquareSide()
    } else {
        val extra = extraHeight.value
        val inner = (2 * shorterEdge.value * shorterEdge.value - extra * extra).coerceAtLeast(0f)
        ((sqrt(inner) - extra) / 2).dp
    }
    return unbounded.coerceAtLeast(0.dp)
}

/** Whether this screen is below the compact round breakpoint (225 dp). */
@Composable
fun wearIsCompactScreen(): Boolean {
    val configuration = LocalConfiguration.current
    return minOf(configuration.screenWidthDp, configuration.screenHeightDp) < COMPACT_SCREEN_BREAKPOINT_DP
}

@Composable
private fun wearScreenRadius(): Float {
    val configuration = LocalConfiguration.current
    return minOf(configuration.screenWidthDp, configuration.screenHeightDp).toFloat() / 2
}

private fun sagitta(radius: Float, halfChord: Float): Float =
    radius - sqrt((radius * radius - halfChord * halfChord).coerceAtLeast(0f))

/**
 * FMS_A S4073: whether the library's `scrollAway(listState)` would leave the clock unmoved right now.
 *
 * True with no list, with too few items for [CLOCK_ANCHOR_ITEM_INDEX], or while item 1 sits at or below
 * the viewport centre line within [CLOCK_SCROLL_SLOP].
 */
@Composable
private fun rememberClockAtRest(listState: ScalingLazyListState?): Boolean {
    if (listState == null) return true
    val slopPx = with(LocalDensity.current) { CLOCK_SCROLL_SLOP.toPx() }
    val atRest by remember(listState, slopPx) {
        derivedStateOf {
            val info = listState.layoutInfo
            val anchor = info.visibleItemsInfo.firstOrNull { it.index == CLOCK_ANCHOR_ITEM_INDEX }
            when {
                info.totalItemsCount <= CLOCK_ANCHOR_ITEM_INDEX -> true
                anchor == null -> false
                else -> -anchor.offset <= slopPx
            }
        }
    }
    return atRest
}

/** Monitors the current watch battery percentage via system broadcast. */
@Composable
private fun rememberBatteryLevel(): Int {
    val context = LocalContext.current
    var batteryLevel by remember { mutableIntStateOf(BATTERY_FULL_PERCENT) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
                if (level >= 0 && scale > 0) {
                    batteryLevel = (level * BATTERY_FULL_PERCENT) / scale
                }
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val initialIntent = context.registerReceiver(receiver, filter)
        val initialLevel = initialIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val initialScale = initialIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        if (initialLevel >= 0 && initialScale > 0) {
            batteryLevel = (initialLevel * BATTERY_FULL_PERCENT) / initialScale
        }
        onDispose {
            try {
                context.unregisterReceiver(receiver)
            } catch (_: IllegalArgumentException) {
                // Ignore if already unregistered
            }
        }
    }
    return batteryLevel
}

/**
 * Small battery charge indicator bar drawn directly below the time text.
 *
 * Width is 36 dp, height 2.5 dp, white above 25%, amber at 25% and below, red at 10% and below (FMS_A S3100).
 */
@Composable
private fun WearBatteryBar(
    batteryLevel: Int,
    isLightSurface: Boolean,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    val barColor = when {
        batteryLevel > BATTERY_HIGH_THRESHOLD -> if (isLightSurface) contentColor else BATTERY_COLOR_HIGH
        batteryLevel > BATTERY_LOW_THRESHOLD -> if (isLightSurface) BATTERY_COLOR_MEDIUM_LIGHT else BATTERY_COLOR_MEDIUM
        else -> if (isLightSurface) MaterialTheme.colors.error else BATTERY_COLOR_LOW
    }
    val trackColor = if (isLightSurface) contentColor.copy(alpha = BATTERY_LIGHT_TRACK_ALPHA) else BATTERY_TRACK_COLOR
    val clampedLevel = batteryLevel.coerceIn(0, BATTERY_FULL_PERCENT)
    val fillWidth = BATTERY_BAR_WIDTH_DP * (clampedLevel.toFloat() / BATTERY_FULL_PERCENT)

    Box(
        modifier = modifier
            .width(BATTERY_BAR_WIDTH_DP)
            .height(BATTERY_BAR_HEIGHT_DP)
            .clip(RoundedCornerShape(BATTERY_BAR_CORNER_RADIUS_DP))
            .background(trackColor)
    ) {
        Box(
            modifier = Modifier
                .width(fillWidth)
                .height(BATTERY_BAR_HEIGHT_DP)
                .clip(RoundedCornerShape(BATTERY_BAR_CORNER_RADIUS_DP))
                .background(barColor)
        )
    }
}
