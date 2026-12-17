package com.sza.deviceinfo.data.local.snapshots

import com.sza.deviceinfo.core.snapshot.ReportSnapshot
import com.sza.deviceinfo.core.snapshot.SnapshotCodec
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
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

class SnapshotStoreTest {

    private lateinit var dir: File
    private lateinit var store: SnapshotStore

    private val sections = listOf(
        SystemInfoSection("OS", listOf("Android" to "15", "Name" to "[REDACTED]"), SystemInfoGroup.OS),
        SystemInfoSection("Custom", listOf("a" to "b"), null),
    )

    @Before
    fun setUp() {
        dir = Files.createTempDirectory("snapshots").toFile()
        store = SnapshotStore(File(dir, "snapshots"))
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun save(at: Long, label: String = "") =
        store.save(at) { id -> ReportSnapshot(id, at, label, "15", setOf("time:Current"), sections) }

    @Test
    fun `codec round trip keeps sections, groups and live entries`() {
        val snapshot = ReportSnapshot("snap_1", 1L, "Before", "15", setOf("time:Current"), sections)
        assertEquals(snapshot, SnapshotCodec.decode(SnapshotCodec.encode(snapshot)))
    }

    @Test
    fun `codec refuses damaged text and unknown versions without throwing`() {
        assertNull(SnapshotCodec.decode("not json"))
        assertNull(SnapshotCodec.decode("{\"version\":99}"))
        assertNull(SnapshotCodec.decode(""))
    }

    @Test
    fun `save lists newest first and loads by id`() {
        val first = save(100, "one")!!
        val second = save(200, "two")!!
        assertEquals(listOf(second.id, first.id), store.list().map { it.id })
        assertEquals("one", store.load(first.id)?.label)
    }

    @Test
    fun `the stored text holds the masked value as given`() {
        val saved = save(100)!!
        val raw = File(dir, "snapshots/${saved.id}.json").readText()
        assertTrue(raw.contains("[REDACTED]"))
    }

    @Test
    fun `the twenty-first save is refused and nothing is deleted`() {
        repeat(SnapshotStore.MAX_SNAPSHOTS) { assertNotNull(save(1000L + it)) }
        assertTrue(store.isFull())
        assertNull(save(5000))
        assertEquals(SnapshotStore.MAX_SNAPSHOTS, store.list().size)
    }

    @Test
    fun `two saves in the same millisecond get two ids`() {
        val a = save(100)!!
        val b = save(100)!!
        assertFalse(a.id == b.id)
        assertEquals(2, store.count())
    }

    @Test
    fun `rename rewrites the label and delete removes the file`() {
        val saved = save(100, "old")!!
        assertTrue(store.rename(saved.id, "  new  "))
        assertEquals("new", store.load(saved.id)?.label)
        assertTrue(store.delete(saved.id))
        assertNull(store.load(saved.id))
        assertFalse(store.delete(saved.id))
    }

    @Test
    fun `an id that is not one of ours never reaches a file`() {
        assertFalse(SnapshotStore.isValidId("../x"))
        assertFalse(SnapshotStore.isValidId("snap_1/../../x"))
        assertNull(store.load("../snapshots/snap_1"))
        assertFalse(store.delete("..\\x"))
    }

    @Test
    fun `a damaged file is skipped by the list`() {
        save(100)
        File(dir, "snapshots/snap_999.json").writeText("garbage")
        assertEquals(1, store.list().size)
    }
}
