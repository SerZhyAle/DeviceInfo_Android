package com.sza.deviceinfo.ui.snapshots

import android.content.Context
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.snapshot.DiffTextWords
import com.sza.deviceinfo.core.snapshot.ReportSnapshot
import java.text.DateFormat
import java.util.Date

/** Words and dates of the snapshot screens (DEVINF-0111); the screen and the shared text use the same ones. */
internal object SnapshotTexts {

    fun dateText(millis: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

    /** Trimmed custom label when present, otherwise [defaultName]. */
    internal fun resolveDisplayName(label: String, defaultName: () -> String): String =
        label.trim().ifEmpty(defaultName)

    /** The label the user typed, else the proposed default name with the date. */
    fun name(context: Context, snapshot: ReportSnapshot): String =
        resolveDisplayName(snapshot.label) {
            context.getString(R.string.snapshot_default_name, dateText(snapshot.createdAtMillis))
        }

    /** Confirmation prompt naming the snapshot that would be deleted. */
    fun deleteConfirmMessage(context: Context, snapshot: ReportSnapshot): String =
        context.getString(R.string.snapshot_delete_confirm, name(context, snapshot))

    /** Date and Android version, the second line of a row. */
    fun details(snapshot: ReportSnapshot): String =
        "${dateText(snapshot.createdAtMillis)}  ·  Android ${snapshot.androidRelease}"

    fun words(context: Context) = DiffTextWords(
        summary = { changes, sections -> context.getString(R.string.snapshot_summary, changes, sections) },
        noDifferences = context.getString(R.string.snapshot_no_differences),
        changed = { label, old, new -> context.getString(R.string.snapshot_change_changed, label, old, new) },
        added = { label, value -> context.getString(R.string.snapshot_change_added, label, value) },
        removed = { label, value -> context.getString(R.string.snapshot_change_removed, label, value) },
    )
}
