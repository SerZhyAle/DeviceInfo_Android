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
import com.sza.deviceinfo.core.util.rethrowIfCancellation
import com.sza.deviceinfo.data.local.snapshots.SnapshotStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/** The Save snapshot action (DEVINF-0111): proposes the date as the name and takes an optional short label. */
object SnapshotSaver {

    /** The longest label a snapshot keeps; Save and Rename both enforce it (DEVINF-0234). */
    internal const val MAX_LABEL_LENGTH = 60

    fun show(
        activity: AppCompatActivity,
        gatherReport: suspend () -> SystemInfoReport,
    ) {
        val store = SnapshotStore(activity)
        if (store.isFull()) {
            Toast.makeText(
                activity,
                activity.getString(R.string.snapshot_full, SnapshotStore.MAX_SNAPSHOTS),
                Toast.LENGTH_LONG,
            ).show()
            return
        }
        val previewNow = System.currentTimeMillis()
        val input = EditText(activity).apply {
            hint = activity.getString(R.string.snapshot_label_hint)
            filters = arrayOf(InputFilter.LengthFilter(MAX_LABEL_LENGTH))
            isSingleLine = true
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.snapshot_action_save)
            .setMessage(activity.getString(R.string.snapshot_save_message, SnapshotTexts.dateText(previewNow)))
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ -> save(activity, store, gatherReport, input.text.toString()) }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun save(
        activity: AppCompatActivity,
        store: SnapshotStore,
        gatherReport: suspend () -> SystemInfoReport,
        label: String,
    ) {
        // The language is read here, on the main thread, so the stored labels match what the user sees.
        val volatile = VolatileFields.labelsOf { activity.getString(it) }
        activity.lifecycleScope.launch {
            val saved = saveFreshSnapshot(
                store = store,
                label = label,
                volatile = volatile,
                androidRelease = Build.VERSION.RELEASE,
                gatherReport = gatherReport,
            )
            if (activity.isFinishing || activity.isDestroyed) return@launch
            val message = if (saved != null) R.string.snapshot_saved else R.string.snapshot_save_failed
            Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Re-gathers the report at save time (DEVINF-0257) so the persisted snapshot captures current device state
     * rather than the report loaded when the screen opened. [gatherReport] runs on the caller's dispatcher so UI
     * hosts may update on-screen state after the off-main read completes.
     */
    internal suspend fun saveFreshSnapshot(
        store: SnapshotStore,
        label: String,
        volatile: Set<String>,
        androidRelease: String,
        gatherReport: suspend () -> SystemInfoReport,
        nowMillis: () -> Long = System::currentTimeMillis,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    ): ReportSnapshot? = try {
        val freshReport = gatherReport()
        val createdAt = nowMillis()
        val sections = freshReport.sections.filter { it.fields.isNotEmpty() }
        withContext(ioDispatcher) {
            store.save(createdAt) { id ->
                ReportSnapshot(id, createdAt, label.trim(), androidRelease, volatile, sections)
            }
        }
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        e.rethrowIfCancellation()
        Timber.w(e, "SnapshotSaver: saving failed")
        null
    }
}
