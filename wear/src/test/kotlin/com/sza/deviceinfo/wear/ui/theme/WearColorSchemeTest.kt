package com.sza.deviceinfo.wear.ui.theme

import android.app.Application
import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.sza.deviceinfo.wear.domain.model.WearColorScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * DEVINF-0082: verifies the Wear OS colour schemes, palette contrast polarity, fallback handling,
 * and SharedPreferences persistence across launches.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class WearColorSchemeTest {

    private lateinit var context: Context

    @Before
    fun clearPreferences() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("wear_color_scheme", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun `all nine color schemes are present in phone-matching order`() {
        assertEquals(
            listOf(
                WearColorScheme.DEFAULT,
                WearColorScheme.LIGHT,
                WearColorScheme.DARK,
                WearColorScheme.DARK_GREEN,
                WearColorScheme.DARK_BLUE,
                WearColorScheme.DARK_RED,
                WearColorScheme.LIGHT_GREEN,
                WearColorScheme.LIGHT_BLUE,
                WearColorScheme.LIGHT_RED
            ),
            WearColorScheme.entries
        )
    }

    @Test
    fun `default scheme reproduces DEVINF-0058 indigo dark palette`() {
        val palette = paletteFor(WearColorScheme.DEFAULT)
        assertFalse(WearColorScheme.DEFAULT.isLight)
        assertEquals(DeviceInfoWearColors, palette)
        assertEquals(IdentityAccent, palette.primary)
        assertEquals(Color.Black, palette.background)
        assertEquals(IdentityOnSurface, palette.onBackground)
    }

    @Test
    fun `light schemes declare light polarity with near-black foregrounds on light backgrounds`() {
        val lightSchemes = WearColorScheme.entries.filter { it.isLight }
        assertEquals(
            listOf(
                WearColorScheme.LIGHT,
                WearColorScheme.LIGHT_GREEN,
                WearColorScheme.LIGHT_BLUE,
                WearColorScheme.LIGHT_RED
            ),
            lightSchemes
        )
        val expectedForeground = Color(0xFF1B1B1B)
        lightSchemes.forEach { scheme ->
            val palette = paletteFor(scheme)
            assertTrue("${scheme.name} background should be light", palette.background.luminance() > 0.5f)
            assertTrue("${scheme.name} surface should be light", palette.surface.luminance() > 0.5f)
            assertEquals("${scheme.name} onBackground", expectedForeground, palette.onBackground)
            assertEquals("${scheme.name} onSurface", expectedForeground, palette.onSurface)
        }
    }

    @Test
    fun `dark schemes declare dark polarity with light foregrounds on dark backgrounds`() {
        val darkSchemes = WearColorScheme.entries.filterNot { it.isLight }
        assertEquals(
            listOf(
                WearColorScheme.DEFAULT,
                WearColorScheme.DARK,
                WearColorScheme.DARK_GREEN,
                WearColorScheme.DARK_BLUE,
                WearColorScheme.DARK_RED
            ),
            darkSchemes
        )
        darkSchemes.forEach { scheme ->
            val palette = paletteFor(scheme)
            assertTrue("${scheme.name} background should be dark", palette.background.luminance() < 0.5f)
            assertTrue("${scheme.name} onBackground should be light", palette.onBackground.luminance() > 0.5f)
            assertTrue("${scheme.name} onSurface should be light", palette.onSurface.luminance() > 0.5f)
        }
    }

    @Test
    fun `fromNameOrDefault resolves known entries and falls back to DEFAULT`() {
        WearColorScheme.entries.forEach { scheme ->
            assertEquals(scheme, WearColorScheme.fromNameOrDefault(scheme.name))
        }
        listOf(null, "", "AUTO", "UNKNOWN", "light").forEach { raw ->
            assertEquals(WearColorScheme.DEFAULT, WearColorScheme.fromNameOrDefault(raw))
        }
    }

    @Test
    fun `next cycles through all nine schemes and wraps back to DEFAULT`() {
        var current = WearColorScheme.DEFAULT
        val visited = mutableListOf(current)
        repeat(WearColorScheme.entries.size) {
            current = WearColorScheme.next(current)
            visited += current
        }
        assertEquals(WearColorScheme.entries, visited.dropLast(1))
        assertEquals(WearColorScheme.DEFAULT, visited.last())
    }

    @Test
    fun `store defaults to indigo, persists selections across launches, and ignores corrupt values`() {
        assertEquals(WearColorScheme.DEFAULT, WearColorSchemeStore(context).scheme)

        val first = WearColorSchemeStore(context)
        first.cycle()
        assertEquals(WearColorScheme.LIGHT, first.scheme)
        first.select(WearColorScheme.DARK_GREEN)
        assertEquals(WearColorScheme.DARK_GREEN, WearColorSchemeStore(context).scheme)

        context.getSharedPreferences("wear_color_scheme", Context.MODE_PRIVATE)
            .edit()
            .putString("scheme", "NOT_A_SCHEME")
            .commit()
        assertEquals(WearColorScheme.DEFAULT, WearColorSchemeStore(context).scheme)
    }
}
