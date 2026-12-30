package com.sza.deviceinfo.wear.ui.common

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEVINF-0269: the clock is drawn only while the title's content starts below it. */
class WearClockTitleClearanceTest {

    @Test
    fun titleRestingUnderTheClockKeepsIt() {
        assertTrue(isTitleClearOfClock(titleTopPx = 45f, titlePaddingPx = 40f, clockBottomPx = 75f, slopPx = 4f))
    }

    @Test
    fun titleScrolledIntoTheClockAreaHidesIt() {
        assertFalse(isTitleClearOfClock(titleTopPx = -20f, titlePaddingPx = 40f, clockBottomPx = 75f, slopPx = 4f))
    }
}
