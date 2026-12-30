package com.sza.deviceinfo.ui.systeminfo.helpers

import com.sza.deviceinfo.core.systeminfo.REDACTED
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.core.systeminfo.renderSystemInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemInfoSearchMatcherTest {

    @Test
    fun `wifi without hyphen matches Wi-Fi labels`() {
        assertTrue(matchesSystemInfoSearch("Wi-Fi link", "wifi"))
        assertTrue(matchesSystemInfoSearch("Wi-Fi bands & standards", "wifi"))
    }

    @Test
    fun `hyphenated and spaced queries match regardless of punctuation and case`() {
        assertTrue(matchesSystemInfoSearch("WiFi", "Wi-Fi"))
        assertTrue(matchesSystemInfoSearch("Wi-Fi link", "wi fi"))
        assertTrue(matchesSystemInfoSearch("5 GHz", "5ghz"))
        assertTrue(matchesSystemInfoSearch("USB-C", "usbc"))
    }

    @Test
    fun `punctuation-only query falls back to raw substring match`() {
        assertTrue(matchesSystemInfoSearch("Wi-Fi link", "-"))
        assertFalse(matchesSystemInfoSearch("Battery level", "-"))
    }

    @Test
    fun `unicode letters are preserved during normalization`() {
        assertTrue(matchesSystemInfoSearch("Wi-Fi з'єднання", "wifiзєднання"))
        assertFalse(matchesSystemInfoSearch("Battery level", "wifi"))
    }

    @Test
    fun `copied label and value string matches the originating row`() {
        assertTrue(matchesSystemInfoField("SoC", "qcom", "SoC: qcom"))
        assertTrue(matchesSystemInfoField("SoC", "QTI SM8350", "SoC: QTI SM8350"))
        assertTrue(matchesSystemInfoField("SoC", "QTI SM8350", "soc qti sm8350"))
        assertTrue(matchesSystemInfoField("Wi-Fi link", "866 Mbps", "Wi-Fi link: 866 Mbps"))
        assertTrue(matchesSystemInfoField("Wi-Fi link", "866 Mbps", "wifi link 866"))
        assertFalse(matchesSystemInfoField("Battery level", "85%", "SoC: qcom"))
    }

    @Test
    fun `punctuation-only colon query does not match synthetic separator`() {
        assertFalse(matchesSystemInfoField("SoC", "qcom", ":"))
        assertTrue(matchesSystemInfoField("MAC", "aa:bb:cc", ":"))
    }

    @Test
    fun `processor and cpu keyword queries find the SoC row`() {
        listOf("cpu", "CPU", "processor", "proc", "процессор", "процесор", "проц", "цп", "soc", "chipset").forEach { query ->
            assertTrue("Expected query '$query' to match SoC row", matchesSystemInfoField("SoC", "qcom", query))
        }
        assertTrue(matchesSystemInfoField("شريحة النظام", "QTI SM8350", "cpu", socLabel = "شريحة النظام"))
        assertTrue(matchesSystemInfoField("شريحة النظام", "QTI SM8350", "معالج", socLabel = "شريحة النظام"))
        assertTrue(matchesSystemInfoField("شريحة النظام", "QTI SM8350", "المعالج", socLabel = "شريحة النظام"))
    }

    @Test
    fun `processor aliases do not match unrelated rows or unrelated short queries`() {
        assertFalse(matchesSystemInfoField("Battery level", "85%", "cpu"))
        assertFalse(matchesSystemInfoField("Battery level", "85%", "processor"))
        assertFalse(matchesSystemInfoField("SoC", "qcom", "ip"))
        assertFalse(matchesSystemInfoField("SoC", "qcom", "os"))
        assertFalse(matchesSystemInfoField("SoC", "qcom", "ram"))
        assertFalse(matchesSystemInfoField("SoC", "qcom", "wifi"))
    }

    @Test
    fun `renamed processor labels match soc cpu processor and localized aliases`() {
        val localizedLabels = listOf(
            "Processor",
            "Процессор",
            "Процесор",
            "المعالج",
            "处理器",
            "প্রসেসর",
            "Prozessor",
            "Procesador",
            "Processeur",
            "प्रोसेसर",
            "Processore",
            "Processador",
            "پروسیسر",
        )
        val coreQueries = listOf("soc", "cpu", "processor", "процессор", "процесор")
        localizedLabels.forEach { label ->
            coreQueries.forEach { query ->
                assertTrue(
                    "Expected query '$query' to match renamed label '$label'",
                    matchesSystemInfoField(label, "QTI SM8350", query, socLabel = label),
                )
            }
            assertTrue(
                "Expected localized label '$label' to match itself",
                matchesSystemInfoField(label, "QTI SM8350", label, socLabel = label),
            )
        }
    }

    @Test
    fun `app bitness labels do not match processor search queries`() {
        val bitnessLabels = listOf(
            "App bitness",
            "Разрядность приложения",
            "Розрядність застосунку",
        )
        val processorQueries = listOf("soc", "cpu", "processor", "процессор", "процесор")
        bitnessLabels.forEach { label ->
            processorQueries.forEach { query ->
                assertFalse(
                    "Did not expect query '$query' to match bitness label '$label'",
                    matchesSystemInfoField(label, "64-bit", query, socLabel = "Processor"),
                )
            }
        }
    }

    @Test
    fun `sectionForCopy with blank query returns full section un-filtered`() {
        val section = networkSection()
        val copied = sectionForCopy(section, "   ", socLabel = "Processor")
        assertNotNull(copied)
        assertFalse(copied!!.isFiltered)
        assertEquals(4, copied.copiedCount)
        assertEquals(4, copied.totalCount)
        assertEquals(section, copied.section)
    }

    @Test
    fun `sectionForCopy with subset query copies only matching rows and keeps redaction`() {
        val section = networkSection()
        val copied = sectionForCopy(section, "wifi", socLabel = "Processor")
        assertNotNull(copied)
        assertTrue(copied!!.isFiltered)
        assertEquals(2, copied.copiedCount)
        assertEquals(4, copied.totalCount)
        val rendered = listOf(copied.section).renderSystemInfo()
        assertTrue(rendered.contains("Wi-Fi link: 866 Mbps"))
        assertTrue(rendered.contains("Wi-Fi bands & standards: 2.4 / 5 GHz"))
        assertFalse(rendered.contains("Bluetooth / NFC"))
        assertFalse(rendered.contains("IP address"))
        assertFalse(rendered.contains(REDACTED))
    }

    @Test
    fun `sectionForCopy with query matching section title returns all rows un-filtered`() {
        val section = networkSection()
        val copied = sectionForCopy(section, "network", socLabel = "Processor")
        assertNotNull(copied)
        assertFalse(copied!!.isFiltered)
        assertEquals(4, copied.copiedCount)
        assertEquals(4, copied.totalCount)
    }

    @Test
    fun `sectionForCopy with non-matching query returns null`() {
        assertNull(sectionForCopy(networkSection(), "camera", socLabel = "Processor"))
    }

    @Test
    fun `sectionForCopy matches localized SoC aliases and copies only matching rows`() {
        val hardware = SystemInfoSection(
            title = "Hardware",
            fields = listOf(
                "Processor" to "QTI SM8350",
                "CPU cores" to "8",
                "Kernel" to "5.4.254",
            ),
            group = SystemInfoGroup.HARDWARE,
        )
        val copied = sectionForCopy(hardware, "cpu", socLabel = "Processor")
        assertNotNull(copied)
        assertTrue(copied!!.isFiltered)
        assertEquals(2, copied.copiedCount)
        assertEquals(3, copied.totalCount)
        val rendered = listOf(copied.section).renderSystemInfo()
        assertTrue(rendered.contains("Processor: QTI SM8350"))
        assertTrue(rendered.contains("CPU cores: 8"))
        assertFalse(rendered.contains("Kernel"))
    }

    private fun networkSection() = SystemInfoSection(
        title = "Network",
        fields = listOf(
            "Wi-Fi link" to "866 Mbps",
            "Wi-Fi bands & standards" to "2.4 / 5 GHz",
            "Bluetooth / NFC" to "On / On",
            "IP address" to REDACTED,
        ),
        group = SystemInfoGroup.NETWORK,
    )
}
