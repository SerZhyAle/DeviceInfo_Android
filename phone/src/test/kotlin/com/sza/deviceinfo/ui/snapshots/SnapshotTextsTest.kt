package com.sza.deviceinfo.ui.snapshots

import android.app.Application
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.snapshot.ReportSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SnapshotTextsTest {

    private fun snapshot(label: String, createdAtMillis: Long = 1_700_000_000_000L) = ReportSnapshot(
        id = "snap_1700000000000",
        createdAtMillis = createdAtMillis,
        label = label,
        androidRelease = "14",
        volatileFields = emptySet(),
        sections = emptyList(),
    )

    @Test
    fun `resolveDisplayName returns trimmed label or falls back to default for blank labels`() {
        assertEquals("Before Android update", SnapshotTexts.resolveDisplayName("Before Android update") { "Default" })
        assertEquals("Trimmed", SnapshotTexts.resolveDisplayName("  Trimmed  ") { "Default" })
        assertEquals("Default", SnapshotTexts.resolveDisplayName("") { "Default" })
        assertEquals("Default", SnapshotTexts.resolveDisplayName("   ") { "Default" })
    }

    @Test
    fun `deleteConfirmMessage includes custom snapshot label`() {
        val app = RuntimeEnvironment.getApplication()
        val message = SnapshotTexts.deleteConfirmMessage(app, snapshot("Before Android update"))
        assertEquals("Delete \"Before Android update\"?", message)
    }

    @Test
    fun `deleteConfirmMessage falls back to dated default name when label is blank`() {
        val app = RuntimeEnvironment.getApplication()
        val item = snapshot("")
        val expectedName = SnapshotTexts.name(app, item)
        val message = SnapshotTexts.deleteConfirmMessage(app, item)
        assertEquals(app.getString(R.string.snapshot_delete_confirm, expectedName), message)
        assertTrue(message.contains(SnapshotTexts.dateText(item.createdAtMillis)))
    }
}
