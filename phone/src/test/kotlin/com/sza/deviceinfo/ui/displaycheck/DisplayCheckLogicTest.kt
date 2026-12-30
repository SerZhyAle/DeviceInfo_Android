package com.sza.deviceinfo.ui.displaycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DisplayCheckLogicTest {

    @Test
    fun panelsCycleAndWrap() {
        val size = DisplayCheckLogic.PANEL_COLORS.size
        assertEquals(6, size)
        assertEquals(1, DisplayCheckLogic.nextPanel(0))
        assertEquals(0, DisplayCheckLogic.nextPanel(size - 1))
    }

    @Test
    fun cellAtMapsCornersAndEdges() {
        assertEquals(0, DisplayCheckLogic.cellAt(0f, 0f, 600, 1000))
        assertEquals(DisplayCheckLogic.GRID_COLUMNS - 1, DisplayCheckLogic.cellAt(600f, 0f, 600, 1000))
        assertEquals(
            DisplayCheckLogic.GRID_COLUMNS * DisplayCheckLogic.GRID_ROWS - 1,
            DisplayCheckLogic.cellAt(600f, 1000f, 600, 1000),
        )
    }

    @Test
    fun cellAtRejectsOutsideAndEmpty() {
        assertEquals(-1, DisplayCheckLogic.cellAt(-1f, 10f, 600, 1000))
        assertEquals(-1, DisplayCheckLogic.cellAt(10f, 1001f, 600, 1000))
        assertEquals(-1, DisplayCheckLogic.cellAt(1f, 1f, 0, 0))
    }

    @Test
    fun touchTestHiddenWithoutTouchscreenOrOnTelevision() {
        assertTrue(DisplayCheckLogic.touchTestOffered(hasTouchscreen = true, isTelevision = false))
        assertFalse(DisplayCheckLogic.touchTestOffered(hasTouchscreen = false, isTelevision = false))
        assertFalse(DisplayCheckLogic.touchTestOffered(hasTouchscreen = true, isTelevision = true))
    }

    @Test
    fun introTextResMatchesTouchAvailability() {
        assertEquals(
            101,
            DisplayCheckLogic.introTextRes(touchOffered = true, withTouchResId = 101, screenOnlyResId = 202),
        )
        assertEquals(
            202,
            DisplayCheckLogic.introTextRes(touchOffered = false, withTouchResId = 101, screenOnlyResId = 202),
        )
    }
}
