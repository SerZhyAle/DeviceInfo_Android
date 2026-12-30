package com.sza.deviceinfo.core.clipboard

import android.app.Application
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.core.content.getSystemService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.util.Locale

/** DEVINF-0140: clipboard copy toast locale resolution and API 33+ suppression. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ClipboardCopyTest {
    private lateinit var app: Context

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        ShadowToast.reset()
    }

    @Test
    fun `shouldShowCopyToast returns true below API 33 and false on API 33 and above`() {
        assertTrue(shouldShowCopyToast(Build.VERSION_CODES.R))
        assertTrue(shouldShowCopyToast(Build.VERSION_CODES.S_V2))
        assertFalse(shouldShowCopyToast(Build.VERSION_CODES.TIRAMISU))
        assertFalse(shouldShowCopyToast(35))
    }

    @Test
    fun `copyTextToClipboard below API 33 shows one localized Toast from receiver context`() {
        val previousDefault = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            val ruConfig = Configuration(app.resources.configuration).apply {
                setLocale(Locale.forLanguageTag("ru"))
            }
            val ruContext = app.createConfigurationContext(ruConfig)

            ruContext.copyTextToClipboard("SoC", "SoC: QTI SM8350", sdkInt = Build.VERSION_CODES.S_V2)

            val clip = app.getSystemService<ClipboardManager>()?.primaryClip
            assertNotNull(clip)
            assertEquals("SoC: QTI SM8350", clip!!.getItemAt(0).text.toString())
            assertEquals(1, ShadowToast.shownToastCount())
            assertEquals("Скопировано в буфер обмена", ShadowToast.getTextOfLatestToast())
        } finally {
            Locale.setDefault(previousDefault)
        }
    }

    @Test
    fun `copyTextToClipboard below API 33 shows custom toastMessage once`() {
        app.copyTextToClipboard(
            label = "SoC",
            text = "SoC: QTI SM8350",
            toastMessage = "SoC: QTI SM8350",
            sdkInt = Build.VERSION_CODES.R,
        )

        assertEquals(1, ShadowToast.shownToastCount())
        assertEquals("SoC: QTI SM8350", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun `copyTextToClipboard on API 33 and above skips app Toast and sets sensitive flag when requested`() {
        app.copyTextToClipboard(
            label = "System info",
            text = "SoC: QTI SM8350",
            sensitive = true,
            toastMessage = "SoC: QTI SM8350",
            sdkInt = Build.VERSION_CODES.TIRAMISU,
        )

        val clip = app.getSystemService<ClipboardManager>()?.primaryClip
        assertNotNull(clip)
        assertEquals("SoC: QTI SM8350", clip!!.getItemAt(0).text.toString())
        assertTrue(clip.description.extras?.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE) == true)
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test
    fun `copyTextToClipboard with showToast false suppresses Toast even below API 33`() {
        app.copyTextToClipboard(
            label = "Network (2/4)",
            text = "Network\n  Wi-Fi link: 866 Mbps",
            sdkInt = Build.VERSION_CODES.S_V2,
            showToast = false,
        )

        val clip = app.getSystemService<ClipboardManager>()?.primaryClip
        assertNotNull(clip)
        assertEquals("Network\n  Wi-Fi link: 866 Mbps", clip!!.getItemAt(0).text.toString())
        assertEquals(0, ShadowToast.shownToastCount())
    }
}
