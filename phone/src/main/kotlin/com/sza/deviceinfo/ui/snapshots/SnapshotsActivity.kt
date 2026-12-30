package com.sza.deviceinfo.ui.snapshots

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.view.KeyEvent
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.snapshot.ReportSnapshot
import com.sza.deviceinfo.core.systeminfo.renderSystemInfo
import com.sza.deviceinfo.data.local.snapshots.SnapshotStore
import com.sza.deviceinfo.databinding.ActivitySnapshotsBinding
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.RemoteAction
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.util.applySystemBarInsetPadding

/**
 * The saved snapshots (DEVINF-0111). Without [EXTRA_ID] it lists them newest first; with it, it shows one snapshot
 * with the actions compare with the current report, compare with another snapshot, rename and delete.
 *
 * Phone only: the watch screen is too small for a before-and-after list (PARITY_MATRIX).
 */
class SnapshotsActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySnapshotsBinding
    private lateinit var store: SnapshotStore
    private var snapshot: ReportSnapshot? = null

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(InterfaceScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ColorThemePrefs.applyThemeOverlay(this)
        binding = ActivitySnapshotsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (TvDevice.isTelevision(this)) {
            val h = resources.getDimensionPixelSize(R.dimen.tv_overscan_horizontal)
            val v = resources.getDimensionPixelSize(R.dimen.tv_overscan_vertical)
            binding.root.setPadding(h, v, h, v)
        }
        binding.root.applySystemBarInsetPadding()
        store = SnapshotStore(this)
        binding.snapshotsToolbar.setUpNavigation(this)
        binding.snapshotsToolbar.applyFocusHighlights()
        binding.snapshotsToolbar.inflateMenu(R.menu.menu_snapshots)
        binding.snapshotsToolbar.setOnMenuItemClickListener { item -> onAction(item.itemId) }
    }

    override fun onResume() {
        super.onResume()
        val id = intent.getStringExtra(EXTRA_ID)
        snapshot = id?.let(store::load)
        // The snapshot was deleted meanwhile: back to the list.
        if (id != null && snapshot == null) intent.removeExtra(EXTRA_ID)
        refresh()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        when (TvDevice.resolveRemoteAction(keyCode, event?.repeatCount ?: 0)) {
            RemoteAction.OPEN_MENU -> {
                if (TvDevice.showOverflowMenu(binding.snapshotsToolbar)) return true
            }
            RemoteAction.PAGE_UP -> {
                if (TvDevice.scrollPage(binding.snapshotsContent.parent as? ScrollView, up = true)) return true
            }
            RemoteAction.PAGE_DOWN -> {
                if (TvDevice.scrollPage(binding.snapshotsContent.parent as? ScrollView, up = false)) return true
            }
            else -> Unit
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun refresh() {
        val shown = snapshot
        val menu = binding.snapshotsToolbar.menu
        listOf(
            R.id.action_snapshots_compare_current,
            R.id.action_snapshots_compare_other,
            R.id.action_snapshots_rename,
            R.id.action_snapshots_delete,
        ).forEach { menu.findItem(it)?.isVisible = shown != null }
        binding.snapshotsToolbar.title =
            if (shown != null) SnapshotTexts.name(this, shown) else getString(R.string.snapshot_action_list)
        if (shown != null) showSnapshot(shown) else showList()
    }

    private fun showList() {
        val content = binding.snapshotsContent
        content.removeAllViews()
        val all = store.list()
        if (all.isEmpty()) {
            content.addView(label(getString(R.string.snapshot_list_empty), bold = false))
            return
        }
        all.forEach { item ->
            val row = label("${SnapshotTexts.name(this, item)}\n${SnapshotTexts.details(item)}", bold = false)
            row.isFocusable = true
            row.isClickable = true
            row.setOnClickListener { startActivity(createIntent(this, item.id)) }
            content.addView(row)
        }
    }

    private fun showSnapshot(shown: ReportSnapshot) {
        val content = binding.snapshotsContent
        content.removeAllViews()
        content.addView(label(SnapshotTexts.details(shown), bold = false))
        shown.sections.filter { it.fields.isNotEmpty() }.forEach { section ->
            content.addView(label(section.title, bold = true))
            content.addView(label(listOf(section).renderSystemInfo().substringAfter('\n'), bold = false))
        }
    }

    private fun onAction(itemId: Int): Boolean {
        val shown = snapshot ?: return false
        when (itemId) {
            R.id.action_snapshots_compare_current ->
                startActivity(SnapshotCompareActivity.createIntent(this, shown.id, null))
            R.id.action_snapshots_compare_other -> pickOther(shown)
            R.id.action_snapshots_rename -> rename(shown)
            R.id.action_snapshots_delete -> MaterialAlertDialogBuilder(this)
                .setMessage(SnapshotTexts.deleteConfirmMessage(this, shown))
                .setPositiveButton(R.string.snapshot_action_delete) { _, _ ->
                    store.delete(shown.id)
                    finish()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            else -> return false
        }
        return true
    }

    private fun pickOther(shown: ReportSnapshot) {
        val others = store.list().filter { it.id != shown.id }
        if (others.isEmpty()) {
            Toast.makeText(this, R.string.snapshot_no_other, Toast.LENGTH_LONG).show()
            return
        }
        val names = others.map { "${SnapshotTexts.name(this, it)}\n${SnapshotTexts.details(it)}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.snapshot_action_compare_other)
            .setItems(names) { _, which ->
                // The earlier snapshot is the "from" side, whichever one was opened.
                val (from, to) = listOf(shown, others[which]).sortedBy { it.createdAtMillis }
                startActivity(SnapshotCompareActivity.createIntent(this, from.id, to.id))
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun rename(shown: ReportSnapshot) {
        val input = EditText(this).apply {
            setText(shown.label)
            hint = getString(R.string.snapshot_label_hint)
            filters = arrayOf(InputFilter.LengthFilter(SnapshotSaver.MAX_LABEL_LENGTH))
            isSingleLine = true
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
        }
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.snapshot_action_rename)
            .setView(input)
            .setPositiveButton(R.string.save) { _, _ ->
                store.rename(shown.id, input.text.toString())
                onResume()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun label(text: String, bold: Boolean): TextView = TextView(this).apply {
        this.text = text
        textSize = if (bold) 18f else 15f
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        val pad = (8 * resources.displayMetrics.density).toInt()
        setPadding(0, pad, 0, pad)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    companion object {
        const val EXTRA_ID = "snapshot_id"

        /** [snapshotId] null opens the list; otherwise the named snapshot. */
        fun createIntent(context: Context, snapshotId: String? = null): Intent =
            Intent(context, SnapshotsActivity::class.java).apply {
                if (snapshotId != null) putExtra(EXTRA_ID, snapshotId)
            }
    }
}
