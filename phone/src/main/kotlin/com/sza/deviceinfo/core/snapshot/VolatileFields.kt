package com.sza.deviceinfo.core.snapshot

import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection

/**
 * The rows of the report that change on their own between two reads (DEVINF-0111, DEVINF-0175, DEVINF-0258):
 * the clock, uptime, awake time, RAM and heap use, swap, the low-memory flag, Wi-Fi link and link bandwidth,
 * display brightness, live battery telemetry, thermal telemetry, environmental sensor readings, benchmark speeds,
 * process resources, and non-localized restricted uptime/step-counter rows. A comparison hides them by default so
 * that a real change (an update, a setting, battery aging) is not buried under them.
 *
 * A field is identified by its group key and its label, because two groups can share a label ("Current" is both
 * the locale and the time). Labels are localized, so [labelsOf] resolves them in the language the snapshot is saved
 * in and the snapshot keeps the result.
 */
object VolatileFields {

    /** Groups whose every row is live: the benchmark speeds and the process resources. */
    val WHOLE_GROUPS: Set<SystemInfoGroup> = setOf(SystemInfoGroup.BENCHMARKS, SystemInfoGroup.PROCESS_RESOURCES)

    /** Non-localized live rows emitted by the restricted diagnostics contributor. */
    private val LITERAL_ENTRIES: Set<String> = setOf(
        entry(SystemInfoGroup.OS_SECURITY, "System uptime"),
        entry(SystemInfoGroup.PERMISSIONS, "Step counter (since boot)"),
    )

    private val FIELD_RESOURCES: Map<SystemInfoGroup, List<Int>> = mapOf(
        SystemInfoGroup.TIME to listOf(
            R.string.sysinfo_field_time_current,
            R.string.sysinfo_field_uptime,
            R.string.sysinfo_field_awake_deep_sleep,
        ),
        SystemInfoGroup.MEMORY to listOf(
            R.string.sysinfo_field_ram_available,
            R.string.sysinfo_field_ram_used,
            R.string.sysinfo_field_ram_threshold,
            R.string.sysinfo_field_swap_zram,
            R.string.sysinfo_field_jvm_heap_used,
            R.string.sysinfo_field_native_heap,
        ),
        SystemInfoGroup.HARDWARE to listOf(
            R.string.sysinfo_field_thermal_status,
            R.string.sysinfo_field_thermal_headroom,
        ),
        SystemInfoGroup.SENSORS to listOf(
            R.string.sysinfo_field_env_light,
            R.string.sysinfo_field_env_pressure,
            R.string.sysinfo_field_env_magnetic,
        ),
        SystemInfoGroup.BATTERY to listOf(
            R.string.sysinfo_field_battery_level,
            R.string.sysinfo_field_battery_temperature,
            R.string.sysinfo_field_battery_voltage,
            R.string.sysinfo_field_battery_current,
            R.string.sysinfo_field_battery_power,
            R.string.sysinfo_field_battery_capacity_estimate,
            R.string.sysinfo_field_battery_charge_time,
            R.string.sysinfo_field_battery_discharge_time,
            R.string.sysinfo_field_battery_current_avg,
            R.string.sysinfo_field_battery_charge_counter,
        ),
        SystemInfoGroup.NETWORK to listOf(
            R.string.sysinfo_field_net_wifi_details,
            R.string.sysinfo_field_net_bandwidth,
        ),
        SystemInfoGroup.DISPLAY to listOf(
            R.string.sysinfo_field_brightness,
        ),
    )

    fun entry(group: SystemInfoGroup, label: String): String = "${group.key}:$label"

    /** The entries of the live rows, with the labels read in the current language through [getString]. */
    fun labelsOf(getString: (Int) -> String): Set<String> =
        FIELD_RESOURCES.flatMap { (group, resources) -> resources.map { entry(group, getString(it)) } }.toSet()

    fun isVolatile(section: SystemInfoSection, label: String, entries: Set<String>): Boolean {
        val group = section.group ?: return false
        val key = entry(group, label)
        return group in WHOLE_GROUPS || key in LITERAL_ENTRIES || key in entries
    }
}
