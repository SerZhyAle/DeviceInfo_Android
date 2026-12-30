package com.sza.deviceinfo.ui.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class ReportDocumentSaverTest {

    @Test
    fun `document picker is used below Android 10 and MediaStore from Android 10 onward`() {
        for (sdk in 24..28) {
            assertTrue("Expected document picker for API $sdk", ReportSaveStrategy.shouldUseDocumentPicker(sdk))
        }
        for (sdk in listOf(29, 30, 33, 36)) {
            assertFalse("Expected MediaStore Downloads for API $sdk", ReportSaveStrategy.shouldUseDocumentPicker(sdk))
        }
    }

    @Test
    fun `display name uses queried document name when non-blank and falls back otherwise`() {
        assertEquals("renamed.txt", ReportSaveStrategy.resolveDisplayName("renamed.txt", "default.txt"))
        assertEquals("default.txt", ReportSaveStrategy.resolveDisplayName(null, "default.txt"))
        assertEquals("default.txt", ReportSaveStrategy.resolveDisplayName("", "default.txt"))
        assertEquals("default.txt", ReportSaveStrategy.resolveDisplayName("   ", "default.txt"))
    }

    @Test
    fun `utf8 writer emits exact bytes and closes stream`() {
        var closed = false
        val buffer = object : ByteArrayOutputStream() {
            override fun close() {
                closed = true
                super.close()
            }
        }
        val sample = "DeviceInfo — звіт / отчёт"
        writeUtf8Text(buffer, sample)
        assertTrue(closed)
        assertEquals(sample, buffer.toByteArray().toString(Charsets.UTF_8))
    }
}
