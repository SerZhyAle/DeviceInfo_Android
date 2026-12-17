package com.sza.deviceinfo.core.snapshot

import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotDiffTest {

    private val live = setOf(VolatileFields.entry(SystemInfoGroup.TIME, "Current"))

    private fun section(title: String, group: SystemInfoGroup?, vararg fields: Pair<String, String>) =
        SystemInfoSection(title, fields.toList(), group)

    private fun compare(old: List<SystemInfoSection>, new: List<SystemInfoSection>, hide: Boolean = true) =
        SnapshotComparer.compare(old, new, live, hide)

    @Test
    fun `equal reports have no differences`() {
        val report = listOf(section("OS", SystemInfoGroup.OS, "Android" to "15"))
        val diff = compare(report, report)
        assertTrue(diff.isEmpty)
        assertEquals(0, diff.changeCount)
    }

    @Test
    fun `changed, added and removed rows are told apart`() {
        val old = listOf(section("OS", SystemInfoGroup.OS, "Android" to "14", "Patch" to "2026-01", "Gone" to "x"))
        val new = listOf(section("OS", SystemInfoGroup.OS, "Android" to "15", "Patch" to "2026-01", "Fresh" to "y"))
        val diff = compare(old, new)
        assertEquals(1, diff.sectionCount)
        assertEquals(
            listOf(
                FieldChange("Android", ChangeKind.CHANGED, "14", "15"),
                FieldChange("Fresh", ChangeKind.ADDED, null, "y"),
                FieldChange("Gone", ChangeKind.REMOVED, "x", null),
            ),
            diff.sections.single().changes,
        )
        assertEquals(3, diff.changeCount)
    }

    @Test
    fun `a section pairs by its group, so a renamed title is not a removal`() {
        val old = listOf(section("Betriebssystem", SystemInfoGroup.OS, "Android" to "14"))
        val new = listOf(section("OS", SystemInfoGroup.OS, "Android" to "15"))
        val diff = compare(old, new)
        assertEquals(1, diff.sectionCount)
        assertEquals(ChangeKind.CHANGED, diff.sections.single().changes.single().kind)
    }

    @Test
    fun `a new section lists all its rows as added and a gone section as removed`() {
        val old = listOf(section("Mounts", SystemInfoGroup.MOUNTS, "/data" to "rw"))
        val new = listOf(section("Cameras", SystemInfoGroup.CAMERAS, "Count" to "3"))
        val diff = compare(old, new)
        assertEquals(listOf("Cameras", "Mounts"), diff.sections.map { it.title })
        assertEquals(ChangeKind.ADDED, diff.sections[0].changes.single().kind)
        assertEquals(ChangeKind.REMOVED, diff.sections[1].changes.single().kind)
    }

    @Test
    fun `live rows are hidden by label, counted, and shown when the filter is off`() {
        val old = listOf(
            section("Time", SystemInfoGroup.TIME, "Current" to "10:00", "Timezone" to "UTC"),
            section("Locale", SystemInfoGroup.LOCALE, "Current" to "en"),
        )
        val new = listOf(
            section("Time", SystemInfoGroup.TIME, "Current" to "10:05", "Timezone" to "CET"),
            section("Locale", SystemInfoGroup.LOCALE, "Current" to "de"),
        )
        val hidden = compare(old, new, hide = true)
        assertEquals(1, hidden.hiddenLive)
        assertEquals(listOf("Timezone", "Current"), hidden.sections.flatMap { s -> s.changes.map { it.label } })
        val shown = compare(old, new, hide = false)
        assertEquals(0, shown.hiddenLive)
        assertEquals(3, shown.changeCount)
    }

    @Test
    fun `benchmark and process groups are live as a whole`() {
        val old = listOf(section("Benchmarks", SystemInfoGroup.BENCHMARKS, "CPU" to "100"))
        val new = listOf(section("Benchmarks", SystemInfoGroup.BENCHMARKS, "CPU" to "120", "RAM" to "9"))
        val diff = compare(old, new)
        assertTrue(diff.isEmpty)
        assertEquals(2, diff.hiddenLive)
    }

    @Test
    fun `a repeated label pairs in order of appearance`() {
        val old = listOf(section("Cameras", SystemInfoGroup.CAMERAS, "Lens" to "a", "Lens" to "b"))
        val new = listOf(section("Cameras", SystemInfoGroup.CAMERAS, "Lens" to "a", "Lens" to "c"))
        val change = compare(old, new).sections.single().changes.single()
        assertEquals(FieldChange("Lens", ChangeKind.CHANGED, "b", "c"), change)
    }

    @Test
    fun `plain text carries the header, the summary and the changed rows only`() {
        val old = listOf(section("OS", SystemInfoGroup.OS, "Android" to "14", "Same" to "1"))
        val new = listOf(section("OS", SystemInfoGroup.OS, "Android" to "15", "Same" to "1"))
        val words = DiffTextWords(
            summary = { c, s -> "Changes: $c, sections: $s" },
            noDifferences = "No differences found",
            changed = { l, o, n -> "$l: $o -> $n" },
            added = { l, v -> "Added - $l: $v" },
            removed = { l, v -> "Removed - $l: $v" },
        )
        val text = SnapshotDiffText.render(listOf("Earlier: A", "Later: B"), compare(old, new), words)
        assertEquals("Earlier: A\nLater: B\nChanges: 1, sections: 1\n\nOS\n  Android: 14 -> 15", text)
        val same = SnapshotDiffText.render(listOf("H"), compare(old, old), words)
        assertEquals("H\nNo differences found", same)
        assertNull(SnapshotDiffText.render(emptyList(), compare(old, old), words).lines().firstOrNull { it.contains("Same") })
    }
}
