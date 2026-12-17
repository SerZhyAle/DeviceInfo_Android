package com.sza.deviceinfo.ui.snapshots

import android.os.Build
import android.text.InputFilter
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.snapshot.ReportSnapshot
import com.sza.deviceinfo.core.snapshot.VolatileFields
import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import com.sza.deviceinfo.data.local.snapshots.SnapshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** The Save snapshot action (DEVINF-0111): proposes the date as the name and takes an optional short label. */
object SnapshotSaver {

    private const val MAX_LABEL_LENGTH = 60

    fun show(activity: AppCompatActivity, report: SystemInfoReport) {
        val store = SnapshotStore(activity)
        if (store.isFull()) {
            Toast.makeText(
                activity,
                activity.getString(R.string.snapshot_full, SnapshotStore.MAX_SNAPSHOTS),
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val now = System.currentTimeMillis()
        val input = EditText(activity).apply {
            hint = activity.getString(R.string.snapshot_label_hint)
            filters = arrayOf(InputFilter.LengthFilter(MAX_LABEL_LENGTH))
            isSingleLine = true
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.snapshot_action_save)
            .setMessage(activity.getString(R.string.snapshot_save_message, SnapshotTexts.dateText(now)))
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ -> save(activity, store, report, now, input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun save(
        activity: AppCompatActivity,
        store: SnapshotStore,
        report: SystemInfoReport,
        createdAt: Long,
        label: String,
    ) {
        // The language is read here, on the main thread, so the stored labels match what the user sees.
        val volatile = VolatileFields.labelsOf { activity.getString(it) }
        val sections = report.sections.filter { it.fields.isNotEmpty() }
        activity.lifecycleScope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    store.save(createdAt) { id ->
                        ReportSnapshot(id, createdAt, label.trim(), Build.VERSION.RELEASE, volatile, sections)
                    }
                }.onFailure { Timber.w(it, "SnapshotSaver: saving failed") }.getOrNull()
            }
            val message = if (saved != null) R.string.snapshot_saved else R.string.snapshot_save_failed
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        }
    }
}
