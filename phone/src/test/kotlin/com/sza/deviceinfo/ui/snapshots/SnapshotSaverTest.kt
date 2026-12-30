package com.sza.deviceinfo.ui.snapshots

import com.sza.deviceinfo.core.snapshot.ChangeKind
import com.sza.deviceinfo.core.snapshot.FieldChange
import com.sza.deviceinfo.core.snapshot.SnapshotComparer
import com.sza.deviceinfo.core.snapshot.VolatileFields
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.data.local.snapshots.SnapshotStore
import com.sza.deviceinfo.ui.systeminfo.helpers.SYSTEM_INFO_REFRESH_GROUPS
import com.sza.deviceinfo.ui.systeminfo.helpers.SystemInfoReportSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SnapshotSaverTest {

    private lateinit var dir: File
    private lateinit var store: SnapshotStore

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("snapshot-saver-test").toFile()
        store = SnapshotStore(File(dir, "snapshots"))
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun report(
        airplane: String,
        currentTime: String,
        uptime: String,
    ) = SystemInfoReport(
        sections = listOf(
            SystemInfoSection(
                title = "Network",
                fields = listOf("Airplane mode" to airplane),
                group = SystemInfoGroup.NETWORK,
            ),
            SystemInfoSection(
                title = "Time",
                fields = listOf(
                    "Current" to currentTime,
                    "Uptime" to uptime,
                ),
                group = SystemInfoGroup.TIME,
            ),
            SystemInfoSection(
                title = "Empty",
                fields = emptyList(),
                group = SystemInfoGroup.CAMERAS,
            ),
        ),
        maskedText = "",
        fullText = "",
        hasSensitive = false,
    )

    @Test
    fun `consecutive saves gather fresh state and compare detects non-volatile changes`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val reports = ArrayDeque(
            listOf(
                report(airplane = "off", currentTime = "2026-12-27 13:13:47", uptime = "0d 0h 2m"),
                report(airplane = "on", currentTime = "2026-12-27 13:15:02", uptime = "0d 0h 4m"),
            ),
        )
        val session = SystemInfoReportSession(
            read = { error("full read should not be called") },
            reread = { reports.removeFirst() },
            dispatcher = dispatcher,
        )
        val volatile = setOf(
            VolatileFields.entry(SystemInfoGroup.TIME, "Current"),
            VolatileFields.entry(SystemInfoGroup.TIME, "Uptime"),
        )

        val first = SnapshotSaver.saveFreshSnapshot(
            store = store,
            label = "  Baseline  ",
            volatile = volatile,
            androidRelease = "13",
            gatherReport = { session.refresh(SYSTEM_INFO_REFRESH_GROUPS) },
            nowMillis = { 1_000L },
            ioDispatcher = dispatcher,
        )
        val second = SnapshotSaver.saveFreshSnapshot(
            store = store,
            label = "After change",
            volatile = volatile,
            androidRelease = "13",
            gatherReport = { session.refresh(SYSTEM_INFO_REFRESH_GROUPS) },
            nowMillis = { 62_000L },
            ioDispatcher = dispatcher,
        )

        assertNotNull(first)
        assertNotNull(second)
        requireNotNull(first)
        requireNotNull(second)
        assertEquals(1_000L, first.createdAtMillis)
        assertEquals(62_000L, second.createdAtMillis)
        assertEquals("Baseline", first.label)
        assertEquals("After change", second.label)
        assertEquals(2, first.sections.size)
        assertEquals(2, second.sections.size)
        assertEquals("off", first.sections.first().fields.single().second)
        assertEquals("on", second.sections.first().fields.single().second)
        assertEquals("2026-12-27 13:13:47", first.sections[1].fields[0].second)
        assertEquals("2026-12-27 13:15:02", second.sections[1].fields[0].second)

        val diff = SnapshotComparer.compare(first.sections, second.sections, volatile, hideLive = true)
        assertFalse(diff.isEmpty)
        assertEquals(1, diff.changeCount)
        assertEquals(2, diff.hiddenLive)
        assertEquals(
            FieldChange("Airplane mode", ChangeKind.CHANGED, "off", "on"),
            diff.sections.single().changes.single(),
        )
    }

    @Test
    fun `gather failure returns null and writes nothing to store`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val saved = SnapshotSaver.saveFreshSnapshot(
            store = store,
            label = "Broken",
            volatile = emptySet(),
            androidRelease = "13",
            gatherReport = { throw IllegalStateException("boom") },
            nowMillis = { 1_000L },
            ioDispatcher = dispatcher,
        )
        assertNull(saved)
        assertEquals(0, store.count())
    }

    @Test
    fun `cancellation exception from gather propagates`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var caught: CancellationException? = null
        try {
            SnapshotSaver.saveFreshSnapshot(
                store = store,
                label = "Cancelled",
                volatile = emptySet(),
                androidRelease = "13",
                gatherReport = { throw CancellationException("cancelled") },
                nowMillis = { 1_000L },
                ioDispatcher = dispatcher,
            )
        } catch (e: CancellationException) {
            caught = e
        }
        assertNotNull(caught)
        assertEquals(0, store.count())
    }

    @Test
    fun `snapshot refresh groups cover state groups and omit benchmarks`() {
        assertTrue(SystemInfoGroup.NETWORK in SYSTEM_INFO_REFRESH_GROUPS)
        assertTrue(SystemInfoGroup.TIME in SYSTEM_INFO_REFRESH_GROUPS)
        assertTrue(SystemInfoGroup.BATTERY in SYSTEM_INFO_REFRESH_GROUPS)
        assertTrue(SystemInfoGroup.SYSTEM in SYSTEM_INFO_REFRESH_GROUPS)
        assertFalse(SystemInfoGroup.BENCHMARKS in SYSTEM_INFO_REFRESH_GROUPS)
    }
}
