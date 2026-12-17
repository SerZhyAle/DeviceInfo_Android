package com.sza.deviceinfo.ui.systeminfo.helpers

import org.junit.Assert.assertFalse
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
}
