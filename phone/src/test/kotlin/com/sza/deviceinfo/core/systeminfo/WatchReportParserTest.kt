package com.sza.deviceinfo.core.systeminfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchReportParserTest {

    @Test
    fun `stored report is split into header and sections`() {
        val text = "device: Pixel Watch (Android 14)\nwatch app: 2.61 (1.2)\ncaptured: 20261215_101500\n\n" +
            "Battery\nLevel: 80%\nHealth: good\n\nSensors\nCount: 12\n"
        val report = WatchReportParser.parse(text)
        assertEquals("Pixel Watch (Android 14)", report.device)
        assertEquals("20261215_101500", report.captured)
        assertEquals(listOf("Battery", "Sensors"), report.sections.map { it.title })
        assertEquals(listOf("Level: 80%", "Health: good"), report.sections[0].lines)
    }

    @Test
    fun `unknown layout falls back to plain text`() {
        val report = WatchReportParser.parse("just some text\nwithout a header")
        assertNull(report.device)
        assertTrue(report.sections.isEmpty())
        assertEquals("just some text\nwithout a header", report.body)
    }

    @Test
    fun `a block without fields drops structure but keeps the text`() {
        val report = WatchReportParser.parse("device: W (Android 13)\n\nOnly a title\n\nBattery\nLevel: 1%\n")
        assertTrue(report.sections.isEmpty())
        assertTrue(report.body.contains("Level: 1%"))
    }
}
