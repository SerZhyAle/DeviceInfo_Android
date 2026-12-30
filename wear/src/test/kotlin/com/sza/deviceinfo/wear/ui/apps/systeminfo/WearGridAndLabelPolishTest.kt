package com.sza.deviceinfo.wear.ui.apps.systeminfo

import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoField
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoSection
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoValue
import com.sza.deviceinfo.wear.ui.common.WearSettingsItem
import com.sza.deviceinfo.wear.ui.common.multiColumnCellWidthPx
import com.sza.deviceinfo.wear.ui.common.packSettingsRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** DEVINF-0267: full-width dotted values, row cell width math, and empty collapsed chip captions. */
class WearGridAndLabelPolishTest {

    @Test
    fun `detects long whitespace-free dotted values without flagging ordinary text`() {
        assertTrue(isLongDottedValue("2.61.1100.000-DEBUG"))
        assertTrue(isLongDottedValue("26.11.10.00.6"))
        assertFalse(isLongDottedValue("1.2.3"))
        assertFalse(isLongDottedValue("1.2"))
        assertFalse(isLongDottedValue("Wear OS 5.0"))
        assertFalse(isLongDottedValue("2.61.1100 000"))
        assertFalse(isLongDottedValue(""))
    }

    @Test
    fun `version, build, enumerated, and long dotted fields claim full width`() {
        assertTrue(fieldNeedsFullWidth(textField(R.string.system_info_app_version, "1.0")))
        assertTrue(fieldNeedsFullWidth(textField(R.string.system_info_build_number, "100")))
        assertTrue(fieldNeedsFullWidth(textField(R.string.system_info_model, "1.2.3.4.5.6")))
        assertTrue(
            fieldNeedsFullWidth(
                WearSystemInfoField(
                    R.string.system_info_sensors_present,
                    WearSystemInfoValue.Enumerated(listOf("Accelerometer"))
                )
            )
        )
        assertFalse(fieldNeedsFullWidth(textField(R.string.system_info_os_version, "14")))
        assertFalse(fieldNeedsFullWidth(textField(R.string.system_info_api_level, "34")))
    }

    @Test
    fun `packs version and build on their own full-width rows while pairing compact fields`() {
        val model = textField(R.string.system_info_model, "Galaxy Watch7")
        val os = textField(R.string.system_info_os_version, "14")
        val version = textField(R.string.system_info_app_version, "2.61.1100.000-DEBUG")
        val build = textField(R.string.system_info_build_number, "26.11.10.00.6")
        val api = textField(R.string.system_info_api_level, "34")
        val chipset = textField(R.string.system_info_chipset, "Exynos W1000")

        val items = listOf(model, os, version, build, api, chipset).map { field ->
            WearSettingsItem(fullWidth = fieldNeedsFullWidth(field)) { }
        }
        val rows = packSettingsRows(items, columns = 2)

        assertEquals(listOf(2, 1, 1, 2), rows.map { it.size })
    }

    @Test
    fun `computes equal multi-column cell width safely`() {
        assertEquals(196, multiColumnCellWidthPx(rowWidthPx = 400, gapPx = 8, columns = 2))
        assertEquals(0, multiColumnCellWidthPx(rowWidthPx = 0, gapPx = 8, columns = 2))
        assertEquals(0, multiColumnCellWidthPx(rowWidthPx = 100, gapPx = 8, columns = 0))
        assertEquals(0, multiColumnCellWidthPx(rowWidthPx = 4, gapPx = 8, columns = 2))
    }

    @Test
    fun `omits zero count on collapsed empty sections and keeps positive counts`() {
        val emptyPhone = WearSystemInfoSection(
            titleRes = R.string.system_info_section_phone,
            fields = emptyList(),
            emptyReasonRes = R.string.system_info_link_none
        )
        val populatedDevice = WearSystemInfoSection(
            titleRes = R.string.system_info_section_device,
            fields = listOf(
                textField(R.string.system_info_model, "Watch"),
                textField(R.string.system_info_os_version, "14")
            )
        )

        assertNull(collapsedSectionCount(emptyPhone))
        assertEquals(2, collapsedSectionCount(populatedDevice))
        assertEquals("Phone", groupCaption("Phone", collapsedSectionCount(emptyPhone)).text)
        assertEquals("Device (2)", groupCaption("Device", collapsedSectionCount(populatedDevice)).text)
    }

    private fun textField(labelRes: Int, value: String) =
        WearSystemInfoField(labelRes, WearSystemInfoValue.Text(value))
}
