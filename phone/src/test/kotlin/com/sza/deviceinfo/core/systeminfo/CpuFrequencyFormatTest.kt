package com.sza.deviceinfo.core.systeminfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CpuFrequencyFormatTest {

    @Test
    fun `cpu frequency range uses non-breaking hyphen and non-breaking space before MHz`() {
        assertEquals("844\u20112841\u00A0MHz", formatCpuFrequencyRange(844_000L, 2_841_000L))
    }

    @Test
    fun `cpu frequency range truncates kHz to MHz and handles zero min`() {
        val formatted = formatCpuFrequencyRange(0L, 1_804_800L)
        assertEquals("0\u20111804\u00A0MHz", formatted)
        assertFalse(formatted.contains(' '))
        assertFalse(formatted.contains('-'))
        assertTrue(formatted.endsWith("\u00A0MHz"))
    }
}
