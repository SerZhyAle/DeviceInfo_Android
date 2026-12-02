package com.sza.deviceinfo.ui.common

import androidx.appcompat.app.AppCompatDelegate
import com.sza.deviceinfo.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorThemePrefsTest {

    @Test
    fun `supported mode list holds all nine FMS_A themes starting with AUTO`() {
        assertEquals(9, ColorThemePrefs.MODES.size)
        assertEquals("AUTO", ColorThemePrefs.MODES.first())
        assertTrue("DARK_GREEN" in ColorThemePrefs.MODES)
    }

    @Test
    fun `normalizeValue trims uppercases and falls back to AUTO`() {
        assertEquals("DARK_GREEN", ColorThemePrefs.normalizeValue(" dark_green "))
        assertEquals("LIGHT_BLUE", ColorThemePrefs.normalizeValue("light_blue"))
        assertEquals("AUTO", ColorThemePrefs.normalizeValue(null))
        assertEquals("AUTO", ColorThemePrefs.normalizeValue("UNKNOWN_THEME"))
    }

    @Test
    fun `toNightMode maps light dark and auto presets`() {
        assertEquals(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM, ColorThemePrefs.toNightMode("AUTO"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ColorThemePrefs.toNightMode("LIGHT"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ColorThemePrefs.toNightMode("LIGHT_GREEN"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ColorThemePrefs.toNightMode("LIGHT_BLUE"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_NO, ColorThemePrefs.toNightMode("LIGHT_RED"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ColorThemePrefs.toNightMode("DARK"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ColorThemePrefs.toNightMode("DARK_GREEN"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ColorThemePrefs.toNightMode("DARK_BLUE"))
        assertEquals(AppCompatDelegate.MODE_NIGHT_YES, ColorThemePrefs.toNightMode("DARK_RED"))
    }

    @Test
    fun `overlayStyleRes keeps base modes unoverlaid and maps six distinct overlays`() {
        assertNull(ColorThemePrefs.overlayStyleRes("AUTO"))
        assertNull(ColorThemePrefs.overlayStyleRes("LIGHT"))
        assertNull(ColorThemePrefs.overlayStyleRes("DARK"))

        assertEquals(R.style.ThemeOverlay_DeviceInfo_DarkGreen, ColorThemePrefs.overlayStyleRes("DARK_GREEN"))
        assertEquals(R.style.ThemeOverlay_DeviceInfo_DarkBlue, ColorThemePrefs.overlayStyleRes("DARK_BLUE"))
        assertEquals(R.style.ThemeOverlay_DeviceInfo_DarkRed, ColorThemePrefs.overlayStyleRes("DARK_RED"))
        assertEquals(R.style.ThemeOverlay_DeviceInfo_LightGreen, ColorThemePrefs.overlayStyleRes("LIGHT_GREEN"))
        assertEquals(R.style.ThemeOverlay_DeviceInfo_LightBlue, ColorThemePrefs.overlayStyleRes("LIGHT_BLUE"))
        assertEquals(R.style.ThemeOverlay_DeviceInfo_LightRed, ColorThemePrefs.overlayStyleRes("LIGHT_RED"))
    }
}
