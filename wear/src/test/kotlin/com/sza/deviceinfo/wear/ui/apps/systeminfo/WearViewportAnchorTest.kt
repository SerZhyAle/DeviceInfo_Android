package com.sza.deviceinfo.wear.ui.apps.systeminfo

import com.sza.deviceinfo.wear.ui.common.WearViewportAnchor
import com.sza.deviceinfo.wear.ui.common.findAnchorRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** DEVINF-0223: full-list viewport anchor mapping, save lookup, send-outcome alias fallback, and report row compatibility. */
class WearViewportAnchorTest {

    private val sampleRowKeys = listOf(
        listOf("section:system_info_section_app"),
        emptyList(),
        listOf("field:system_info_section_app/system_info_field_version"),
        listOf("empty:system_info_section_sensors"),
    )

    @Test
    fun `leading items save and restore stable anchors with and without send outcome`() {
        val withoutOutcome = viewportAnchorKeys(
            hasSendOutcome = false,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = true,
            hasColorScheme = true,
        )
        assertEquals(WearViewportAnchor(ANCHOR_LEADING_TITLE, -6), viewportAnchorFor(withoutOutcome, 0, -6))
        assertEquals(0, findAnchorRow(withoutOutcome, ANCHOR_LEADING_TITLE))
        assertEquals(WearViewportAnchor(ANCHOR_LEADING_ACTIONS, 4), viewportAnchorFor(withoutOutcome, 1, 4))
        assertEquals(1, findAnchorRow(withoutOutcome, ANCHOR_LEADING_ACTIONS))

        val withOutcome = viewportAnchorKeys(
            hasSendOutcome = true,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = true,
            hasColorScheme = true,
        )
        assertEquals(WearViewportAnchor(ANCHOR_LEADING_TITLE, 0), viewportAnchorFor(withOutcome, 0, 0))
        assertEquals(WearViewportAnchor(ANCHOR_LEADING_ACTIONS, 0), viewportAnchorFor(withOutcome, 1, 0))
        assertEquals(WearViewportAnchor(ANCHOR_LEADING_SEND_OUTCOME, 12), viewportAnchorFor(withOutcome, 2, 12))
        assertEquals(2, findAnchorRow(withOutcome, ANCHOR_LEADING_SEND_OUTCOME))
    }

    @Test
    fun `saved send outcome anchor falls back to action buttons when outcome is absent on relaunch`() {
        val withoutOutcome = viewportAnchorKeys(
            hasSendOutcome = false,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = true,
            hasColorScheme = true,
        )
        assertEquals(1, findAnchorRow(withoutOutcome, ANCHOR_LEADING_SEND_OUTCOME))
    }

    @Test
    fun `existing report row anchors shift cleanly with send outcome and stay backward compatible`() {
        val withoutOutcome = viewportAnchorKeys(
            hasSendOutcome = false,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = true,
            hasColorScheme = true,
        )
        assertEquals(2, findAnchorRow(withoutOutcome, "section:system_info_section_app"))
        assertEquals(4, findAnchorRow(withoutOutcome, "field:system_info_section_app/system_info_field_version"))
        assertEquals(5, findAnchorRow(withoutOutcome, "empty:system_info_section_sensors"))

        val withOutcome = viewportAnchorKeys(
            hasSendOutcome = true,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = true,
            hasColorScheme = true,
        )
        assertEquals(3, findAnchorRow(withOutcome, "section:system_info_section_app"))
        assertEquals(5, findAnchorRow(withOutcome, "field:system_info_section_app/system_info_field_version"))
        assertEquals(6, findAnchorRow(withOutcome, "empty:system_info_section_sensors"))
    }

    @Test
    fun `divider and out of range indices yield no anchor`() {
        val keys = viewportAnchorKeys(
            hasSendOutcome = false,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = true,
            hasColorScheme = true,
        )
        assertNull(viewportAnchorFor(keys, -1, 0))
        assertNull(viewportAnchorFor(keys, 3, 5))
        assertNull(viewportAnchorFor(keys, keys.size, 0))
    }

    @Test
    fun `trailing utility entries map accurately with and without optional controls`() {
        val withOptionals = viewportAnchorKeys(
            hasSendOutcome = false,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = true,
            hasColorScheme = true,
        )
        assertEquals(11, withOptionals.size)
        assertEquals(WearViewportAnchor(ANCHOR_TRAILING_INTERFACE_SCALE, 0), viewportAnchorFor(withOptionals, 6, 0))
        assertEquals(WearViewportAnchor(ANCHOR_TRAILING_COLOR_SCHEME, 0), viewportAnchorFor(withOptionals, 7, 0))
        assertEquals(WearViewportAnchor(ANCHOR_TRAILING_DISPLAY_CHECK, 0), viewportAnchorFor(withOptionals, 8, 0))
        assertEquals(WearViewportAnchor(ANCHOR_TRAILING_HELP, 0), viewportAnchorFor(withOptionals, 9, 0))
        assertEquals(WearViewportAnchor(ANCHOR_TRAILING_ABOUT, 0), viewportAnchorFor(withOptionals, 10, 0))
        assertEquals(10, findAnchorRow(withOptionals, ANCHOR_TRAILING_ABOUT))

        val withoutOptionals = viewportAnchorKeys(
            hasSendOutcome = false,
            rowKeys = sampleRowKeys,
            hasInterfaceScale = false,
            hasColorScheme = false,
        )
        assertEquals(9, withoutOptionals.size)
        assertEquals(-1, findAnchorRow(withoutOptionals, ANCHOR_TRAILING_INTERFACE_SCALE))
        assertEquals(-1, findAnchorRow(withoutOptionals, ANCHOR_TRAILING_COLOR_SCHEME))
        assertEquals(6, findAnchorRow(withoutOptionals, ANCHOR_TRAILING_DISPLAY_CHECK))
        assertEquals(7, findAnchorRow(withoutOptionals, ANCHOR_TRAILING_HELP))
        assertEquals(8, findAnchorRow(withoutOptionals, ANCHOR_TRAILING_ABOUT))
    }
}
