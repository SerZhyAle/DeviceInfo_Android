package com.sza.deviceinfo.core.systeminfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class NetworkFormattersTest {

    private val estimateTemplate = "%1\$s (OS estimate)"

    private fun signalLabel(strength: WifiSignalStrength): String = when (strength) {
        WifiSignalStrength.EXCELLENT -> "excellent signal"
        WifiSignalStrength.GOOD -> "good signal"
        WifiSignalStrength.FAIR -> "fair signal"
        WifiSignalStrength.WEAK -> "weak signal"
    }

    @Test
    fun `bandwidth at or above 1000 kbps formats in Mbps with trailing zero trimmed`() {
        assertEquals(
            "95.5 / 16.3\u00A0Mbps (OS estimate)",
            formatLinkBandwidth(95_507, 16_307, estimateTemplate),
        )
        assertEquals(
            "10 / 5\u00A0Mbps (OS estimate)",
            formatLinkBandwidth(10_000, 5_000, estimateTemplate),
        )
    }

    @Test
    fun `bandwidth below 1000 kbps stays in kbps and mixed pairs carry each unit`() {
        assertEquals(
            "512 / 256\u00A0kbps (OS estimate)",
            formatLinkBandwidth(512, 256, estimateTemplate),
        )
        assertEquals(
            "1.5\u00A0Mbps / 512\u00A0kbps (OS estimate)",
            formatLinkBandwidth(1_500, 512, estimateTemplate),
        )
        assertEquals(
            "0\u00A0kbps / 1\u00A0Mbps (OS estimate)",
            formatLinkBandwidth(-5, 1_000, estimateTemplate),
        )
    }

    @Test
    fun `bandwidth returns null when both speeds are zero or negative`() {
        assertNull(formatLinkBandwidth(0, 0, estimateTemplate))
        assertNull(formatLinkBandwidth(-1, 0, estimateTemplate))
    }

    @Test
    fun `bandwidth keeps Western ASCII digits under Arabic default locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar-EG"))
            assertEquals(
                "95.5 / 16.3\u00A0Mbps (OS estimate)",
                formatLinkBandwidth(95_507, 16_307, estimateTemplate),
            )
        } finally {
            Locale.setDefault(previous)
        }
    }

    @Test
    fun `wifiBandLabel maps standard Wi-Fi frequency ranges and rejects unknown ones`() {
        assertEquals("2.4\u00A0GHz", wifiBandLabel(2437))
        assertEquals("5\u00A0GHz", wifiBandLabel(5240))
        assertEquals("6\u00A0GHz", wifiBandLabel(6175))
        assertEquals("60\u00A0GHz", wifiBandLabel(60480))
        assertNull(wifiBandLabel(0))
        assertNull(wifiBandLabel(900))
    }

    @Test
    fun `classifyWifiSignal follows boundary values and rejects invalid RSSI`() {
        assertEquals(WifiSignalStrength.EXCELLENT, classifyWifiSignal(-55))
        assertEquals(WifiSignalStrength.GOOD, classifyWifiSignal(-56))
        assertEquals(WifiSignalStrength.GOOD, classifyWifiSignal(-62))
        assertEquals(WifiSignalStrength.GOOD, classifyWifiSignal(-67))
        assertEquals(WifiSignalStrength.FAIR, classifyWifiSignal(-68))
        assertEquals(WifiSignalStrength.FAIR, classifyWifiSignal(-77))
        assertEquals(WifiSignalStrength.WEAK, classifyWifiSignal(-78))
        assertNull(classifyWifiSignal(0))
        assertNull(classifyWifiSignal(-127))
    }

    @Test
    fun `formatWifiLink formats full link, unknown frequency fallback, partial reads, and invalid RSSI`() {
        assertEquals(
            "520\u00A0Mbps, 5\u00A0GHz, good signal (-62\u00A0dBm)",
            formatWifiLink(520, 5240, -62, ::signalLabel),
        )
        assertEquals(
            "150\u00A0Mbps, 900\u00A0MHz, fair signal (-70\u00A0dBm)",
            formatWifiLink(150, 900, -70, ::signalLabel),
        )
        assertEquals(
            "866\u00A0Mbps, 5\u00A0GHz",
            formatWifiLink(866, 5180, -127, ::signalLabel),
        )
        assertEquals(
            "433\u00A0Mbps",
            formatWifiLink(433, 0, 0, ::signalLabel),
        )
        assertEquals(
            "2.4\u00A0GHz, weak signal (-82\u00A0dBm)",
            formatWifiLink(0, 2412, -82, ::signalLabel),
        )
        assertNull(formatWifiLink(0, 0, -127, ::signalLabel))
    }

    @Test
    fun `classifyNetworkAccess covers all four validated and captive portal pairs`() {
        assertEquals(NetworkAccessState.REACHABLE_NO_PORTAL, classifyNetworkAccess(validated = true, captivePortal = false))
        assertEquals(NetworkAccessState.SIGNIN_REQUIRED, classifyNetworkAccess(validated = false, captivePortal = true))
        assertEquals(NetworkAccessState.REACHABLE_WITH_PORTAL, classifyNetworkAccess(validated = true, captivePortal = true))
        assertEquals(NetworkAccessState.NO_INTERNET_NO_PORTAL, classifyNetworkAccess(validated = false, captivePortal = false))
    }
}
