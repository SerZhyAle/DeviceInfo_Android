package com.sza.deviceinfo.wear.ui.displaycheck

import kotlin.math.min

/**
 * Pure geometry and gesture-ownership rules for the watch Display & Touch check (DEVINF-0250), kept free of
 * Android View and Compose types so they can be unit-tested on the JVM without a device.
 */
object WearDisplayCheckLogic {
    const val GRID = 5

    // Matches Wear Compose SwipeToDismissBoxDefaults.EdgeWidth (30 dp).
    const val EDGE_SWIPE_WIDTH_DP = 30f
    const val MAX_EDGE_SWIPE_WIDTH_FRACTION = 0.15f

    /**
     * Width of the left-edge swipe-to-dismiss strip in pixels using the Activity's unscaled physical density so
     * Wear interface scaling (115-150%) does not widen the exit zone into the touch grid.
     */
    fun edgeSwipeWidthPx(widthPx: Int, physicalDensity: Float): Float {
        if (widthPx <= 0 || physicalDensity <= 0f) return 0f
        return min(EDGE_SWIPE_WIDTH_DP * physicalDensity, widthPx * MAX_EDGE_SWIPE_WIDTH_FRACTION)
    }

    /** True when a stroke begins inside the left-edge swipe-to-dismiss strip (including x <= 0 near the bezel). */
    fun startsInEdgeDismissZone(startX: Float, widthPx: Int, physicalDensity: Float): Boolean {
        val edgeWidth = edgeSwipeWidthPx(widthPx, physicalDensity)
        return edgeWidth > 0f && startX < edgeWidth
    }

    /**
     * Returns the row-major grid cell index for ([x], [y]) inside a [width] x [height] viewport, or -1 if outside
     * or if the viewport has non-positive dimensions.
     */
    fun cellAt(x: Float, y: Float, width: Int, height: Int): Int {
        if (width <= 0 || height <= 0 || x < 0f || y < 0f || x > width || y > height) return -1
        val col = (x / width * GRID).toInt().coerceIn(0, GRID - 1)
        val row = (y / height * GRID).toInt().coerceIn(0, GRID - 1)
        return row * GRID + col
    }
}

/**
 * Tracks whether the active touch gesture belongs to the grid (consuming pointer events and disallowing parent
 * swipe-to-dismiss interception) or remains eligible for a single-finger left-edge dismiss swipe.
 */
internal class WearTouchGestureState {
    var gestureActive: Boolean = false
        private set

    var allowEdgeDismiss: Boolean = false
        private set

    /**
     * Updates gesture state for the current pointer frame and returns true when the grid should consume the frame
     * and block parent swipe-to-dismiss interception.
     */
    fun onPointerFrame(
        pressedCount: Int,
        firstPressedX: Float,
        widthPx: Int,
        physicalDensity: Float,
    ): Boolean {
        if (pressedCount <= 0) {
            val consumeFinal = gestureActive && !allowEdgeDismiss
            gestureActive = false
            allowEdgeDismiss = false
            return consumeFinal
        }
        if (!gestureActive) {
            gestureActive = true
            allowEdgeDismiss = pressedCount == 1 &&
                WearDisplayCheckLogic.startsInEdgeDismissZone(firstPressedX, widthPx, physicalDensity)
        } else if (allowEdgeDismiss && pressedCount > 1) {
            // Promote multi-touch gestures to grid ownership until all pointers lift.
            allowEdgeDismiss = false
        }
        return !allowEdgeDismiss
    }
}
