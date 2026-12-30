package com.sza.deviceinfo.core.snapshot

import com.sza.deviceinfo.R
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
    fun `every self-changing memory row is hidden and the total stays comparable`() {
        val names = mapOf(
            R.string.sysinfo_field_ram_available to "Available",
            R.string.sysinfo_field_ram_used to "Used",
            R.string.sysinfo_field_ram_threshold to "Threshold",
            R.string.sysinfo_field_swap_zram to "Swap",
            R.string.sysinfo_field_jvm_heap_used to "JVM heap",
            R.string.sysinfo_field_native_heap to "Native heap",
        )
        val entries = VolatileFields.labelsOf { names[it] ?: "other $it" }
        fun memory(value: String) = listOf(
            section("Memory", SystemInfoGroup.MEMORY, *(names.values + "Total").map { it to value }.toTypedArray()),
        )
        val diff = SnapshotComparer.compare(memory("1"), memory("2"), entries, true)
        assertEquals(names.size, diff.hiddenLive)
        assertEquals(listOf("Total"), diff.sections.single().changes.map { it.label })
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

    @Test
    fun `wifi link and link bandwidth are hidden while stable network rows stay comparable`() {
        val names = mapOf(
            R.string.sysinfo_field_net_wifi_details to "Wi-Fi link",
            R.string.sysinfo_field_net_bandwidth to "Link bandwidth (down / up)",
        )
        val entries = VolatileFields.labelsOf { names[it] ?: "other $it" }
        val old = listOf(
            section(
                "Network",
                SystemInfoGroup.NETWORK,
                "Wi-Fi link" to "6 Mbps, 2437 MHz (-50 dBm)",
                "Link bandwidth (down / up)" to "10000 / 5000 kbps",
                "Transport" to "Wi-Fi",
            ),
        )
        val new = listOf(
            section(
                "Network",
                SystemInfoGroup.NETWORK,
                "Wi-Fi link" to "2 Mbps, 2437 MHz (-50 dBm)",
                "Link bandwidth (down / up)" to "8000 / 4000 kbps",
                "Transport" to "Cellular",
            ),
        )
        val hidden = SnapshotComparer.compare(old, new, entries, true)
        assertEquals(2, hidden.hiddenLive)
        assertEquals(listOf("Transport"), hidden.sections.single().changes.map { it.label })
        val shown = SnapshotComparer.compare(old, new, entries, false)
        assertEquals(0, shown.hiddenLive)
        assertEquals(3, shown.changeCount)
    }

    @Test
    fun `display brightness is hidden while stable display rows stay comparable`() {
        val names = mapOf(
            R.string.sysinfo_field_brightness to "Brightness",
        )
        val entries = VolatileFields.labelsOf { names[it] ?: "other $it" }
        val old = listOf(
            section(
                "Display",
                SystemInfoGroup.DISPLAY,
                "Brightness" to "128 / 255 (manual)",
                "Resolution" to "1080x2400 px",
                "Dark mode" to "no",
            ),
        )
        val new = listOf(
            section(
                "Display",
                SystemInfoGroup.DISPLAY,
                "Brightness" to "200 / 255 (auto)",
                "Resolution" to "1440x3200 px",
                "Dark mode" to "yes",
            ),
        )
        val diff = SnapshotComparer.compare(old, new, entries, true)
        assertEquals(1, diff.hiddenLive)
        assertEquals(listOf("Resolution", "Dark mode"), diff.sections.single().changes.map { it.label })
    }

    @Test
    fun `live battery readings are hidden while stable battery properties stay comparable`() {
        val names = mapOf(
            R.string.sysinfo_field_battery_level to "Level",
            R.string.sysinfo_field_battery_temperature to "Temperature",
            R.string.sysinfo_field_battery_voltage to "Voltage",
            R.string.sysinfo_field_battery_current to "Battery current",
            R.string.sysinfo_field_battery_power to "Battery power",
            R.string.sysinfo_field_battery_capacity_estimate to "Estimated capacity",
            R.string.sysinfo_field_battery_charge_time to "Time to full charge",
            R.string.sysinfo_field_battery_discharge_time to "Estimated time remaining",
            R.string.sysinfo_field_battery_current_avg to "Average current",
            R.string.sysinfo_field_battery_charge_counter to "Charge counter",
        )
        val stable = listOf(
            "Status",
            "Power source",
            "Health",
            "Technology",
            "Battery saver",
            "Cycle count",
            "Charging mode",
        )
        val entries = VolatileFields.labelsOf { names[it] ?: "other $it" }
        fun battery(value: String) = listOf(
            section("Battery", SystemInfoGroup.BATTERY, *(names.values + stable).map { it to value }.toTypedArray()),
        )
        val diff = SnapshotComparer.compare(battery("1"), battery("2"), entries, true)
        assertEquals(names.size, diff.hiddenLive)
        assertEquals(stable, diff.sections.single().changes.map { it.label })
    }

    @Test
    fun `thermal telemetry and environmental sensor readings are hidden while static rows stay comparable`() {
        val names = mapOf(
            R.string.sysinfo_field_thermal_status to "Thermal status",
            R.string.sysinfo_field_thermal_headroom to "Thermal headroom",
            R.string.sysinfo_field_env_light to "Ambient light",
            R.string.sysinfo_field_env_pressure to "Atmospheric pressure",
            R.string.sysinfo_field_env_magnetic to "Magnetic field",
        )
        val entries = VolatileFields.labelsOf { names[it] ?: "other $it" }
        fun report(value: String) = listOf(
            section(
                "Hardware",
                SystemInfoGroup.HARDWARE,
                "Thermal status" to value,
                "Thermal headroom" to value,
                "SoC" to value,
            ),
            section(
                "Sensors",
                SystemInfoGroup.SENSORS,
                "Ambient light" to value,
                "Atmospheric pressure" to value,
                "Magnetic field" to value,
                "Sensors count" to value,
            ),
        )
        val diff = SnapshotComparer.compare(report("1"), report("2"), entries, true)
        assertEquals(names.size, diff.hiddenLive)
        assertEquals(listOf("SoC", "Sensors count"), diff.sections.flatMap { s -> s.changes.map { it.label } })
    }

    @Test
    fun `restricted literal live rows are hidden without localized entries`() {
        val old = listOf(
            section("OS & security", SystemInfoGroup.OS_SECURITY, "System uptime" to "1h 0m", "SELinux" to "Enforcing"),
            section("Permissions", SystemInfoGroup.PERMISSIONS, "Step counter (since boot)" to "10", "Root markers" to "none"),
        )
        val new = listOf(
            section("OS & security", SystemInfoGroup.OS_SECURITY, "System uptime" to "1h 5m", "SELinux" to "Permissive"),
            section("Permissions", SystemInfoGroup.PERMISSIONS, "Step counter (since boot)" to "25", "Root markers" to "su"),
        )
        val hidden = SnapshotComparer.compare(old, new, emptySet(), true)
        assertEquals(2, hidden.hiddenLive)
        assertEquals(listOf("SELinux", "Root markers"), hidden.sections.flatMap { s -> s.changes.map { it.label } })
        val shown = SnapshotComparer.compare(old, new, emptySet(), false)
        assertEquals(0, shown.hiddenLive)
        assertEquals(4, shown.changeCount)
    }
}
