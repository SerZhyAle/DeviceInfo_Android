package com.sza.deviceinfo.ui.common

import android.app.Application
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ScrollView
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.logging.LoggingHelper
import com.sza.deviceinfo.core.snapshot.ReportSnapshot
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.data.local.snapshots.SnapshotStore
import com.sza.deviceinfo.ui.common.widget.StandardToolbar
import com.sza.deviceinfo.ui.snapshots.SnapshotsActivity
import com.sza.deviceinfo.ui.watchreports.WatchReportsActivity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Verifies Android TV remote Menu overflow and Page/Channel scroll handling in [SnapshotsActivity],
 * [WatchReportsActivity], and shared [TvDevice] helpers (DEVINF-0214).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TvRemoteMenuKeyTest {

    private fun themedContext(): ContextThemeWrapper =
        ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.Theme_DeviceInfo)

    private fun keyDownEvent(keyCode: Int, repeatCount: Int = 0): KeyEvent =
        KeyEvent(0L, 0L, KeyEvent.ACTION_DOWN, keyCode, repeatCount)

    @Test
    fun `snapshots detail view handles initial KEYCODE_MENU and ignores held repeat while list view ignores menu`() {
        val app = RuntimeEnvironment.getApplication()
        val saved = SnapshotStore(app).save(1_000L) { id ->
            ReportSnapshot(
                id = id,
                createdAtMillis = 1_000L,
                label = "TV",
                androidRelease = "16",
                volatileFields = emptySet(),
                sections = listOf(SystemInfoSection("Device", listOf("Model" to "TV"), SystemInfoGroup.DEVICE)),
            )
        }!!

        val detail = Robolectric.buildActivity(
            SnapshotsActivity::class.java,
            SnapshotsActivity.createIntent(app, saved.id),
        ).setup().get()
        assertTrue(detail.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 0)))
        assertFalse(detail.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 1)))

        val list = Robolectric.buildActivity(
            SnapshotsActivity::class.java,
            SnapshotsActivity.createIntent(app, null),
        ).setup().get()
        assertFalse(list.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 0)))
    }

    @Test
    fun `watch reports detail view handles KEYCODE_MENU, ignores repeats and expanded search, and list handles clear-all only when non-empty`() {
        val app = RuntimeEnvironment.getApplication()
        val logsDir = LoggingHelper.getLogsDirectory(app)
        logsDir.deleteRecursively()

        val emptyList = Robolectric.buildActivity(
            WatchReportsActivity::class.java,
            WatchReportsActivity.createIntent(app, null),
        ).setup().get()
        assertFalse(emptyList.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 0)))

        logsDir.mkdirs()
        val file = File(
            logsDir,
            "${LoggingHelper.WATCH_SYSTEM_INFO_PREFIX}20261230_000000${LoggingHelper.WATCH_SYSTEM_INFO_SUFFIX}",
        )
        file.writeText("Device: Watch\n\n[Battery]\nLevel: 80%\n")

        val nonEmptyList = Robolectric.buildActivity(
            WatchReportsActivity::class.java,
            WatchReportsActivity.createIntent(app, null),
        ).setup().get()
        assertTrue(nonEmptyList.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 0)))

        val detail = Robolectric.buildActivity(
            WatchReportsActivity::class.java,
            WatchReportsActivity.createIntent(app, file.name),
        ).setup().get()
        assertTrue(detail.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 0)))
        assertFalse(detail.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 1)))
        assertTrue(detail.onKeyDown(KeyEvent.KEYCODE_SEARCH, keyDownEvent(KeyEvent.KEYCODE_SEARCH, 0)))
        assertFalse(detail.onKeyDown(KeyEvent.KEYCODE_MENU, keyDownEvent(KeyEvent.KEYCODE_MENU, 0)))
    }

    @Test
    fun `showOverflowMenu opens visible snapshot compare menu and returns false when all items hidden`() {
        val toolbar = StandardToolbar(themedContext())
        toolbar.inflateMenu(R.menu.menu_snapshot_compare)
        assertTrue(TvDevice.showOverflowMenu(toolbar))

        toolbar.menu.findItem(R.id.action_snapshot_compare_copy)?.isVisible = false
        toolbar.menu.findItem(R.id.action_snapshot_compare_share)?.isVisible = false
        assertFalse(TvDevice.showOverflowMenu(toolbar))
    }

    @Test
    fun `scrollPage scrolls measured tall ScrollView by page and returns false at bounds or when null or unmeasured`() {
        val context = themedContext()
        assertFalse(TvDevice.scrollPage(null, up = false))

        val unmeasured = ScrollView(context)
        assertFalse(TvDevice.scrollPage(unmeasured, up = false))

        val scrollView = ScrollView(context)
        val child = View(context).apply {
            layoutParams = FrameLayout.LayoutParams(400, 2000)
            // ScrollView measures its child with UNSPECIFIED height, which ignores the layout params height.
            minimumHeight = 2000
        }
        scrollView.addView(child)
        scrollView.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
        )
        scrollView.layout(0, 0, 400, 600)

        assertFalse(TvDevice.scrollPage(scrollView, up = true))
        assertTrue(TvDevice.scrollPage(scrollView, up = false))

        scrollView.scrollTo(0, 400)
        assertTrue(TvDevice.scrollPage(scrollView, up = true))
    }
}
