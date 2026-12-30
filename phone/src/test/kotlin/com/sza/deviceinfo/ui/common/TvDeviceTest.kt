package com.sza.deviceinfo.ui.common

import android.content.res.Configuration
import android.os.Build
import android.view.KeyEvent
import com.sza.deviceinfo.ui.systeminfo.helpers.NotificationPromptPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TvDeviceTest {

    @Test
    fun `isTelevision returns true for UI_MODE_TYPE_TELEVISION even without Leanback feature`() {
        val uiMode = Configuration.UI_MODE_TYPE_TELEVISION or Configuration.UI_MODE_NIGHT_YES
        assertTrue(TvDevice.isTelevision(uiMode = uiMode, hasLeanbackFeature = false))
    }

    @Test
    fun `isTelevision returns true when Leanback system feature is present`() {
        val uiMode = Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_NO
        assertTrue(TvDevice.isTelevision(uiMode = uiMode, hasLeanbackFeature = true))
    }

    @Test
    fun `isTelevision returns false on ordinary phone or tablet configuration`() {
        val uiMode = Configuration.UI_MODE_TYPE_NORMAL or Configuration.UI_MODE_NIGHT_YES
        assertFalse(TvDevice.isTelevision(uiMode = uiMode, hasLeanbackFeature = false))
    }

    @Test
    fun `resolveRemoteAction maps one-shot remote buttons on initial press only`() {
        assertEquals(RemoteAction.OPEN_MENU, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_MENU, repeatCount = 0))
        assertNull(TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_MENU, repeatCount = 1))

        assertEquals(RemoteAction.OPEN_HELP, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_F1, repeatCount = 0))
        assertEquals(RemoteAction.OPEN_HELP, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_HELP, repeatCount = 0))
        assertEquals(RemoteAction.OPEN_HELP, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_INFO, repeatCount = 0))
        assertNull(TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_INFO, repeatCount = 2))

        assertEquals(RemoteAction.FOCUS_SEARCH, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_SEARCH, repeatCount = 0))
        assertNull(TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_SEARCH, repeatCount = 1))
    }

    @Test
    fun `resolveRemoteAction maps page and channel keys including held repeats`() {
        assertEquals(RemoteAction.PAGE_UP, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_PAGE_UP, repeatCount = 0))
        assertEquals(RemoteAction.PAGE_UP, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_CHANNEL_UP, repeatCount = 3))
        assertEquals(RemoteAction.PAGE_DOWN, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_PAGE_DOWN, repeatCount = 0))
        assertEquals(RemoteAction.PAGE_DOWN, TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_CHANNEL_DOWN, repeatCount = 4))
    }

    @Test
    fun `resolveRemoteAction returns null for unhandled keys`() {
        assertNull(TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_DPAD_CENTER, repeatCount = 0))
        assertNull(TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_BACK, repeatCount = 0))
        assertNull(TvDevice.resolveRemoteAction(KeyEvent.KEYCODE_VOLUME_UP, repeatCount = 0))
    }

    @Test
    fun `pageScrollStepPx returns 75 percent of positive height with 1px floor and 0 when unmeasured`() {
        assertEquals(0, TvDevice.pageScrollStepPx(0))
        assertEquals(0, TvDevice.pageScrollStepPx(-100))
        assertEquals(1, TvDevice.pageScrollStepPx(1))
        assertEquals(750, TvDevice.pageScrollStepPx(1000))
    }

    @Test
    fun `notification prompt policy suppresses unsolicited first-open prompt on TV`() {
        assertTrue(
            NotificationPromptPolicy.shouldExplainOnOpen(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                notificationsEnabled = false,
                explained = false,
                systemPromptAnswered = false,
                isTelevision = false,
            )
        )
        assertFalse(
            NotificationPromptPolicy.shouldExplainOnOpen(
                sdkInt = Build.VERSION_CODES.TIRAMISU,
                notificationsEnabled = false,
                explained = false,
                systemPromptAnswered = false,
                isTelevision = true,
            )
        )
    }
}
