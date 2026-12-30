package com.sza.deviceinfo

import android.app.Application
import android.content.Intent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** DEVINF-0210: a repeated launcher start must not stack another report screen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MainActivityLauncherReentryTest {

    private fun launcherIntent(category: String = Intent.CATEGORY_LAUNCHER): Intent =
        Intent(Intent.ACTION_MAIN)
            .addCategory(category)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    @Test
    fun `a launcher start over an existing screen is a re-entry`() {
        assertTrue(MainActivity.isLauncherReentry(false, launcherIntent()))
        assertTrue(MainActivity.isLauncherReentry(false, launcherIntent(Intent.CATEGORY_LEANBACK_LAUNCHER)))
    }

    @Test
    fun `the first launch opens the report`() {
        assertFalse(MainActivity.isLauncherReentry(true, launcherIntent()))
    }

    @Test
    fun `a start inside the caller's task opens the report`() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

        assertFalse(MainActivity.isLauncherReentry(false, intent))
    }

    @Test
    fun `an explicit start without the launcher action opens the report`() {
        assertFalse(MainActivity.isLauncherReentry(false, Intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)))
    }
}
