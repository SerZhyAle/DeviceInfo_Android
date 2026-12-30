package com.sza.deviceinfo.ui.watchreports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class WatchReportDatesTest {

    @Test
    fun `a stamp is shown as a date and time with seconds`() {
        val shown = WatchReportDates.display("20261227_234108", Locale.US)
        assertFalse(shown.contains("20261227"))
        assertTrue(shown, shown.contains("2026"))
        assertTrue(shown, shown.contains("41:08"))
    }

    @Test
    fun `a value that is not a stamp stays as it is`() {
        assertEquals("yesterday", WatchReportDates.display("yesterday", Locale.US))
    }

    @Test
    fun `the stamp is taken from the report file name`() {
        assertEquals("20261227_234108", WatchReportDates.stampOf("report_20261227_234108.txt"))
        assertNull(WatchReportDates.stampOf("report.txt"))
    }
}
