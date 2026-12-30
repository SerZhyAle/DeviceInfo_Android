package com.sza.deviceinfo.wear.ui.displaycheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WearDisplayCheckLogicTest {

    @Test
    fun `edgeSwipeWidthPx computes 30dp capped at 15 percent and guards non-positive inputs`() {
        // Wear_OS_Large_Round (454 px): 30 * 2.0 = 60 (< 68.1), 30 * 2.125 = 63.75 (< 68.1).
        assertEquals(60f, WearDisplayCheckLogic.edgeSwipeWidthPx(454, 2.0f), 0.001f)
        assertEquals(63.75f, WearDisplayCheckLogic.edgeSwipeWidthPx(454, 2.125f), 0.001f)

        // Small round (384 px @ 2.0): 30 * 2.0 = 60 > 384 * 0.15 = 57.6.
        assertEquals(57.6f, WearDisplayCheckLogic.edgeSwipeWidthPx(384, 2.0f), 0.001f)

        // Square (360 px @ 2.0): 30 * 2.0 = 60 > 360 * 0.15 = 54.0.
        assertEquals(54.0f, WearDisplayCheckLogic.edgeSwipeWidthPx(360, 2.0f), 0.001f)

        // Invalid dimensions or density yield 0f.
        assertEquals(0f, WearDisplayCheckLogic.edgeSwipeWidthPx(0, 2.0f), 0.001f)
        assertEquals(0f, WearDisplayCheckLogic.edgeSwipeWidthPx(-100, 2.0f), 0.001f)
        assertEquals(0f, WearDisplayCheckLogic.edgeSwipeWidthPx(454, 0f), 0.001f)
        assertEquals(0f, WearDisplayCheckLogic.edgeSwipeWidthPx(454, -1.5f), 0.001f)
    }

    @Test
    fun `startsInEdgeDismissZone includes left bezel and excludes inside-grid x90 and x140`() {
        assertTrue(WearDisplayCheckLogic.startsInEdgeDismissZone(-1f, 454, 2.0f))
        assertTrue(WearDisplayCheckLogic.startsInEdgeDismissZone(0f, 454, 2.0f))
        assertTrue(WearDisplayCheckLogic.startsInEdgeDismissZone(5f, 454, 2.0f))
        assertTrue(WearDisplayCheckLogic.startsInEdgeDismissZone(30f, 454, 2.0f))

        assertFalse(WearDisplayCheckLogic.startsInEdgeDismissZone(60f, 454, 2.0f))
        assertFalse(WearDisplayCheckLogic.startsInEdgeDismissZone(90f, 454, 2.0f))
        assertFalse(WearDisplayCheckLogic.startsInEdgeDismissZone(140f, 454, 2.0f))

        assertFalse(WearDisplayCheckLogic.startsInEdgeDismissZone(90f, 454, 2.125f))
        assertFalse(WearDisplayCheckLogic.startsInEdgeDismissZone(140f, 454, 2.125f))

        assertFalse(WearDisplayCheckLogic.startsInEdgeDismissZone(5f, 0, 2.0f))
        assertFalse(WearDisplayCheckLogic.startsInEdgeDismissZone(5f, 454, 0f))
    }

    @Test
    fun `inside-grid right drags from x140 and x90 consume through release and reset`() {
        for (startX in listOf(140f, 90f)) {
            val state = WearTouchGestureState()
            assertTrue(state.onPointerFrame(1, startX, 454, 2.0f))
            assertTrue(state.gestureActive)
            assertFalse(state.allowEdgeDismiss)

            assertTrue(state.onPointerFrame(1, 250f, 454, 2.0f))
            assertTrue(state.onPointerFrame(1, 400f, 454, 2.0f))

            // Final release frame is consumed, then state resets.
            assertTrue(state.onPointerFrame(0, 0f, 454, 2.0f))
            assertFalse(state.gestureActive)
            assertFalse(state.allowEdgeDismiss)
        }
    }

    @Test
    fun `left-edge single-finger swipe stays unconsumed and resets for next gesture`() {
        val state = WearTouchGestureState()
        assertFalse(state.onPointerFrame(1, 5f, 454, 2.0f))
        assertTrue(state.gestureActive)
        assertTrue(state.allowEdgeDismiss)

        assertFalse(state.onPointerFrame(1, 20f, 454, 2.0f))
        assertFalse(state.onPointerFrame(1, 380f, 454, 2.0f))

        // Cancel or lift finishes the edge swipe without consuming.
        assertFalse(state.onPointerFrame(0, 0f, 454, 2.0f))
        assertFalse(state.gestureActive)
        assertFalse(state.allowEdgeDismiss)

        // Subsequent inside-grid stroke consumes cleanly.
        assertTrue(state.onPointerFrame(1, 140f, 454, 2.0f))
    }

    @Test
    fun `second finger joining left-edge touch promotes gesture to grid ownership until all lift`() {
        val state = WearTouchGestureState()
        assertFalse(state.onPointerFrame(1, 5f, 454, 2.0f))
        assertTrue(state.allowEdgeDismiss)

        assertTrue(state.onPointerFrame(2, 5f, 454, 2.0f))
        assertFalse(state.allowEdgeDismiss)

        // Lifting second finger keeps grid ownership active.
        assertTrue(state.onPointerFrame(1, 5f, 454, 2.0f))
        assertFalse(state.allowEdgeDismiss)

        // Final release consumes and resets.
        assertTrue(state.onPointerFrame(0, 0f, 454, 2.0f))
        assertFalse(state.gestureActive)
    }

    @Test
    fun `leftward drag ending near left edge stays owned by grid`() {
        val state = WearTouchGestureState()
        assertTrue(state.onPointerFrame(1, 400f, 454, 2.0f))
        assertTrue(state.onPointerFrame(1, 100f, 454, 2.0f))
        assertTrue(state.onPointerFrame(1, 10f, 454, 2.0f))
        assertTrue(state.onPointerFrame(0, 0f, 454, 2.0f))
        assertFalse(state.gestureActive)
    }

    @Test
    fun `idle release returns false`() {
        val state = WearTouchGestureState()
        assertFalse(state.onPointerFrame(0, 0f, 454, 2.0f))
        assertFalse(state.gestureActive)
    }

    @Test
    fun `cellAt maps corners boundaries and rejects out-of-bounds or empty viewports`() {
        assertEquals(0, WearDisplayCheckLogic.cellAt(0f, 0f, 454, 454))
        assertEquals(4, WearDisplayCheckLogic.cellAt(454f, 0f, 454, 454))
        assertEquals(20, WearDisplayCheckLogic.cellAt(0f, 454f, 454, 454))
        assertEquals(24, WearDisplayCheckLogic.cellAt(454f, 454f, 454, 454))
        assertEquals(12, WearDisplayCheckLogic.cellAt(227f, 227f, 454, 454))

        assertEquals(-1, WearDisplayCheckLogic.cellAt(-1f, 10f, 454, 454))
        assertEquals(-1, WearDisplayCheckLogic.cellAt(10f, -1f, 454, 454))
        assertEquals(-1, WearDisplayCheckLogic.cellAt(455f, 10f, 454, 454))
        assertEquals(-1, WearDisplayCheckLogic.cellAt(10f, 455f, 454, 454))
        assertEquals(-1, WearDisplayCheckLogic.cellAt(10f, 10f, 0, 454))
        assertEquals(-1, WearDisplayCheckLogic.cellAt(10f, 10f, 454, 0))
    }
}
