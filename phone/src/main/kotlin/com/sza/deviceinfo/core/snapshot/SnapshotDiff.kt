package com.sza.deviceinfo.core.snapshot

import com.sza.deviceinfo.core.systeminfo.SystemInfoSection

enum class ChangeKind { CHANGED, ADDED, REMOVED }

/** One row that differs: [oldValue] is null for an added row and [newValue] is null for a removed one. */
data class FieldChange(
    val label: String,
    val kind: ChangeKind,
    val oldValue: String?,
    val newValue: String?,
)

/** The changed rows of one section; sections without a change are not listed. */
data class SectionChange(val title: String, val changes: List<FieldChange>)

/**
 * What differs between two reports (DEVINF-0111): the changed sections and the number of live-changing rows the
 * filter left out ([hiddenLive]).
 */
data class SnapshotDiff(val sections: List<SectionChange>, val hiddenLive: Int) {
    val changeCount: Int get() = sections.sumOf { it.changes.size }
    val sectionCount: Int get() = sections.size
    val isEmpty: Boolean get() = sections.isEmpty()
}

object SnapshotComparer {

    /**
     * Compares [old] with [new]. Sections pair up by their locale-independent key (the group, else the title) and
     * rows by their label; a key that occurs twice pairs in order of appearance. With [hideLive] the rows that
     * [VolatileFields.isVolatile] names through [volatileEntries] are counted in [SnapshotDiff.hiddenLive] and left
     * out.
     */
    fun compare(
        old: List<SystemInfoSection>,
        new: List<SystemInfoSection>,
        volatileEntries: Set<String>,
        hideLive: Boolean,
    ): SnapshotDiff {
        val oldByKey = keyed(old, SystemInfoSection::stateKey)
        val newByKey = keyed(new, SystemInfoSection::stateKey)
        val result = mutableListOf<SectionChange>()
        var hidden = 0

        fun add(title: String, rows: List<FieldChange>, volatileRows: Int) {
            hidden += volatileRows
            if (rows.isNotEmpty()) result += SectionChange(title, rows)
        }

        newByKey.forEach { (key, section) ->
            val before = oldByKey[key]
            val (rows, live) = diffFields(before, section, volatileEntries, hideLive)
            add(section.title, rows, live)
        }
        oldByKey.forEach { (key, section) ->
            if (key !in newByKey) {
                val (rows, live) = diffFields(section, null, volatileEntries, hideLive)
                add(section.title, rows, live)
            }
        }
        return SnapshotDiff(result, hidden)
    }

    private fun diffFields(
        before: SystemInfoSection?,
        after: SystemInfoSection?,
        volatileEntries: Set<String>,
        hideLive: Boolean,
    ): Pair<List<FieldChange>, Int> {
        val section = after ?: before ?: return emptyList<FieldChange>() to 0
        val oldFields = keyed(before?.fields.orEmpty()) { it.first }
        val newFields = keyed(after?.fields.orEmpty()) { it.first }
        val rows = mutableListOf<FieldChange>()
        var live = 0

        fun emit(change: FieldChange) {
            if (hideLive && VolatileFields.isVolatile(section, change.label, volatileEntries)) live++ else rows += change
        }

        newFields.forEach { (key, field) ->
            val was = oldFields[key]
            when {
                was == null -> emit(FieldChange(field.first, ChangeKind.ADDED, null, field.second))
                was.second != field.second ->
                    emit(FieldChange(field.first, ChangeKind.CHANGED, was.second, field.second))
            }
        }
        oldFields.forEach { (key, field) ->
            if (key !in newFields) emit(FieldChange(field.first, ChangeKind.REMOVED, field.second, null))
        }
        return rows to live
    }

    /** Insertion-ordered map from "key#n" (n-th occurrence of the key) to the item. */
    private fun <T> keyed(items: List<T>, key: (T) -> String): Map<String, T> {
        val seen = HashMap<String, Int>()
        val map = LinkedHashMap<String, T>()
        items.forEach { item ->
            val base = key(item)
            val n = seen.merge(base, 1, Int::plus) ?: 1
            map["$base#$n"] = item
        }
        return map
    }
}

/** The words a plain-text comparison is written with; the Android side fills them from string resources. */
data class DiffTextWords(
    val summary: (changes: Int, sections: Int) -> String,
    val noDifferences: String,
    val changed: (label: String, old: String, new: String) -> String,
    val added: (label: String, value: String) -> String,
    val removed: (label: String, value: String) -> String,
)

object SnapshotDiffText {

    /** Header lines, then the summary and one block per changed section; ends without a trailing newline. */
    fun render(header: List<String>, diff: SnapshotDiff, words: DiffTextWords): String = buildString {
        header.forEach { appendLine(it) }
        appendLine(if (diff.isEmpty) words.noDifferences else words.summary(diff.changeCount, diff.sectionCount))
        diff.sections.forEach { section ->
            appendLine()
            appendLine(section.title)
            section.changes.forEach { change ->
                val line = when (change.kind) {
                    ChangeKind.CHANGED -> words.changed(change.label, change.oldValue.orEmpty(), change.newValue.orEmpty())
                    ChangeKind.ADDED -> words.added(change.label, change.newValue.orEmpty())
                    ChangeKind.REMOVED -> words.removed(change.label, change.oldValue.orEmpty())
                }
                appendLine("  $line")
            }
        }
    }.trimEnd()
}
