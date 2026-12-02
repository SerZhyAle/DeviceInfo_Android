package com.sza.deviceinfo.wear.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.AutoCenteringParams
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.ScalingLazyListScope
import androidx.wear.compose.foundation.lazy.ScalingLazyListState
import androidx.wear.compose.foundation.lazy.ScalingParams
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/**
 * Where a wear list stands the moment it opens, counted in lazy items (FMS_A S2466).
 *
 * The second data row sits in the middle of the frame, so the opening frame carries the tail of row
 * one, all of row two, and the head of row three instead of a title with a single row under it.
 */
const val WEAR_LIST_ANCHOR = 2

/** The same second data row on a list that opens straight into data, with no title item above it. */
const val WEAR_LIST_UNTITLED_ANCHOR = 1

/** Opt-out for fixed control panels and single-message screens: open exactly where the layout puts it. */
const val WEAR_LIST_NO_ANCHOR = 0

/**
 * Milliseconds to wait after the list first holds the anchor before scrolling so async packing and
 * recomposition settle first.
 */
private const val ANCHOR_SETTLE_DELAY_MS = 100L

/** Minimum tap target clearance added to bottom list content padding (UI-SIZING 48 dp). */
private const val DEFAULT_MIN_TARGET_DP = 48

/**
 * Creates and remembers a [ScalingLazyListState] for use with [WearListColumn].
 *
 * DEVINF-0080 deliberate difference from upstream: DeviceInfo persists viewport anchors by stable row
 * key in [WearViewportStore] (S0023) rather than in-memory `LocalWearListPositions`, so callers pass
 * [restored] = `true` when a saved anchor exists so [WearListOpeningAnchor] does not overwrite it.
 * [positionKey] is retained in the signature for call-site compatibility.
 */
@Composable
fun rememberWearListState(
    initialCenterItemIndex: Int = WEAR_LIST_ANCHOR,
    initialCenterItemScrollOffset: Int = 0,
    @Suppress("UNUSED_PARAMETER") positionKey: String? = null,
    restored: Boolean = false
): ScalingLazyListState {
    val state = rememberScalingLazyListState(
        initialCenterItemIndex = initialCenterItemIndex,
        initialCenterItemScrollOffset = initialCenterItemScrollOffset
    )
    WearListOpeningAnchor(state = state, index = initialCenterItemIndex, restored = restored)
    return state
}

/**
 * Puts the list on its opening anchor once it actually has rows.
 *
 * `initialCenterItemIndex` cannot do this on its own because [WearListColumn] passes
 * `autoCentering = null`, and lists filled asynchronously start empty on the first frame.
 * Skipped when [restored] is true so a saved viewport anchor wins over the generic opening rule.
 */
@Composable
private fun WearListOpeningAnchor(state: ScalingLazyListState, index: Int, restored: Boolean) {
    if (restored || index <= WEAR_LIST_NO_ANCHOR) {
        return
    }
    LaunchedEffect(index) {
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > index }
        delay(ANCHOR_SETTLE_DELAY_MS)
        state.scrollToItem(index)
    }
}

/**
 * Puts a list whose first item is information on its first item once real content stands under it (FMS_A S4136).
 */
@Composable
fun WearListSnapToTop(state: ScalingLazyListState, active: Boolean) {
    LaunchedEffect(active) {
        if (!active) {
            return@LaunchedEffect
        }
        snapshotFlow { state.layoutInfo.totalItemsCount }.first { it > 1 }
        delay(ANCHOR_SETTLE_DELAY_MS)
        if (state.layoutInfo.visibleItemsInfo.firstOrNull()?.index == 0) {
            state.scrollToItem(0)
        }
    }
}

/**
 * Default content padding for [WearListColumn], augmenting [wearScreenInsets] with extra
 * bottom space (one 48 dp min tap target height) so the last row remains reachable and clickable
 * on a round display when auto-centering is disabled.
 */
@Composable
private fun wearListDefaultContentPadding(): PaddingValues {
    val insets = wearScreenInsets()
    val layoutDirection = LocalLayoutDirection.current
    return PaddingValues(
        start = insets.calculateStartPadding(layoutDirection),
        top = insets.calculateTopPadding(),
        end = insets.calculateEndPadding(layoutDirection),
        bottom = insets.calculateBottomPadding() + DEFAULT_MIN_TARGET_DP.dp
    )
}

/** The width a row of a [WearListColumn] gets out of [available] after side insets. */
@Composable
fun wearListRowWidth(available: Dp): Dp {
    val insets = wearScreenInsets()
    val layoutDirection = LocalLayoutDirection.current
    return available - insets.calculateStartPadding(layoutDirection) - insets.calculateEndPadding(layoutDirection)
}

/** Content padding for a list drawn inside a dialog rather than inside a screen scaffold (FMS_A S2762). */
@Composable
fun wearDialogListContentPadding(): PaddingValues = PaddingValues(
    horizontal = wearRingInset(),
    vertical = 0.dp
)

/** Clearance a list's viewport keeps from the display edge it is bounded at (FMS_A S4136). */
@Composable
fun wearBoundedViewportInset(): Dp = wearBandEdgeOffset(wearMaxSquareSide())

/** List state for a dialog: opens where the layout puts it, never on [WEAR_LIST_ANCHOR]. */
@Composable
fun rememberWearDialogListState(): ScalingLazyListState =
    rememberWearListState(initialCenterItemIndex = WEAR_LIST_NO_ANCHOR)

/** [WearListColumn] for a dialog: the same list with bounded dialog viewport insets. */
@Composable
fun WearDialogListColumn(
    state: ScalingLazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = wearDialogListContentPadding(),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    content: ScalingLazyListScope.() -> Unit
) {
    WearListColumn(
        state = state,
        modifier = modifier.padding(vertical = wearBoundedViewportInset()),
        contentPadding = contentPadding,
        verticalArrangement = verticalArrangement,
        content = content
    )
}

/**
 * Common list wrapper for all scrolling lists on Wear OS (FMS_A S2466).
 *
 * DEVINF-0080 deliberate difference from upstream: passes `rotaryScrollableBehavior = null` to
 * Wear Compose Foundation 1.4.1's `ScalingLazyColumn` so [rotaryActionScroll] and
 * [LocalWearRotaryFocusStack] remain the sole rotary handler without focus-fighting, double scroll,
 * or bypassing `rotary = false`.
 */
@Suppress("LongParameterList")
@Composable
fun WearListColumn(
    state: ScalingLazyListState,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = wearListDefaultContentPadding(),
    scalingParams: ScalingParams = WearGridScalingParams,
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(4.dp),
    centered: Boolean = false,
    rotary: Boolean = true,
    content: ScalingLazyListScope.() -> Unit
) {
    ScalingLazyColumn(
        modifier = if (rotary) modifier.rotaryActionScroll(state) else modifier,
        state = state,
        contentPadding = contentPadding,
        scalingParams = scalingParams,
        verticalArrangement = verticalArrangement,
        autoCentering = if (centered) AutoCenteringParams() else null,
        rotaryScrollableBehavior = null,
        content = content
    )
}
