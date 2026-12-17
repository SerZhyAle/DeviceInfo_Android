package com.sza.deviceinfo.core.snapshot

import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection

/**
 * The rows of the report that change on their own between two reads (DEVINF-0111): the clock, uptime, awake time,
 * RAM in use and available, the benchmark speeds and the process resources. A comparison hides them by default so
 * that a real change (an update, a setting, battery aging) is not buried under them.
 *
 * A field is identified by its group key and its label, because two groups can share a label ("Current" is both
 * the locale and the time). Labels are localized, so [labelsOf] resolves them in the language the snapshot is saved
 * in and the snapshot keeps the result.
 */
object VolatileFields {

    /** Groups whose every row is live: the benchmark speeds and the process resources. */
    val WHOLE_GROUPS: Set<SystemInfoGroup> = setOf(SystemInfoGroup.BENCHMARKS, SystemInfoGroup.PROCESS_RESOURCES)

    private val FIELD_RESOURCES: Map<SystemInfoGroup, List<Int>> = mapOf(
        SystemInfoGroup.TIME to listOf(
            R.string.sysinfo_field_time_current,
            R.string.sysinfo_field_uptime,
            R.string.sysinfo_field_awake_deep_sleep,
        ),
        SystemInfoGroup.MEMORY to listOf(
            R.string.sysinfo_field_ram_available,
            R.string.sysinfo_field_ram_used,
        ),
    )

    fun entry(group: SystemInfoGroup, label: String): String = "${group.key}:$label"

    /** The entries of the live rows, with the labels read in the current language through [getString]. */
    fun labelsOf(getString: (Int) -> String): Set<String> =
        FIELD_RESOURCES.flatMap { (group, resources) -> resources.map { entry(group, getString(it)) } }.toSet()

    fun isVolatile(section: SystemInfoSection, label: String, entries: Set<String>): Boolean {
        val group = section.group ?: return false
        return group in WHOLE_GROUPS || entry(group, label) in entries
    }
}
