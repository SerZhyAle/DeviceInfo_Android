package com.sza.deviceinfo.ui.displaycheck

import android.graphics.Color

/**
 * Pure rules of the Display & Touch check (DEVINF-0112), kept free of Android views so they are unit-tested without
 * a device. The watch carries its own copy (the two modules share no source set).
 */
object DisplayCheckLogic {

    /** The solid panels of the Screen colors check, in cycle order: black, white, red, green, blue, mid-gray. */
    val PANEL_COLORS: IntArray = intArrayOf(
        Color.BLACK,
        Color.WHITE,
        Color.RED,
        Color.GREEN,
        Color.BLUE,
        // a literal, not Color.rgb(): framework methods are not implemented in unit tests
        0xFF808080.toInt(),
    )

    const val GRID_COLUMNS = 6
    const val GRID_ROWS = 10

    /** The index of the panel after [index], wrapping from the last to the first. */
    fun nextPanel(index: Int): Int = (index + 1).mod(PANEL_COLORS.size)

    /**
     * The grid cell (row-major index) under the point [x], [y] of a view [width] by [height] pixels, or -1 when the
     * point is outside the view or the view has no size. Points on the far edge map to the last column or row.
     */
    fun cellAt(x: Float, y: Float, width: Int, height: Int): Int {
        if (width <= 0 || height <= 0 || x < 0f || y < 0f || x > width || y > height) return -1
        val col = (x / width * GRID_COLUMNS).toInt().coerceIn(0, GRID_COLUMNS - 1)
        val row = (y / height * GRID_ROWS).toInt().coerceIn(0, GRID_ROWS - 1)
        return row * GRID_COLUMNS + col
    }

    /** True when the touch test is offered: the device reports a touchscreen and is not a television. */
    fun touchTestOffered(hasTouchscreen: Boolean, isTelevision: Boolean): Boolean = hasTouchscreen && !isTelevision

    /**
     * Picks the starter-card intro string resource id: [withTouchResId] when the touch test is offered,
     * [screenOnlyResId] otherwise (for example on Android TV or devices without a touchscreen).
     */
    fun introTextRes(touchOffered: Boolean, withTouchResId: Int, screenOnlyResId: Int): Int =
        if (touchOffered) withTouchResId else screenOnlyResId
}
