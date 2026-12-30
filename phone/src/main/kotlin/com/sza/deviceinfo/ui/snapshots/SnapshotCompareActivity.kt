package com.sza.deviceinfo.ui.snapshots

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.clipboard.copyTextToClipboard
import com.sza.deviceinfo.core.snapshot.ChangeKind
import com.sza.deviceinfo.core.snapshot.SnapshotComparer
import com.sza.deviceinfo.core.snapshot.SnapshotDiff
import com.sza.deviceinfo.core.snapshot.SnapshotDiffText
import com.sza.deviceinfo.core.snapshot.VolatileFields
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.data.local.snapshots.SnapshotStore
import com.sza.deviceinfo.databinding.ActivitySnapshotsBinding
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.RemoteAction
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.ui.systeminfo.helpers.SystemInfoDialogManager
import com.sza.deviceinfo.util.applySystemBarInsetPadding
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The before-and-after view of two reports (DEVINF-0111): a saved snapshot against the current report, or two
 * saved snapshots. It lists only the changed, added and removed rows, grouped by section, with a summary and the
 * "Hide live-changing values" switch (on by default). Copy and share carry the same masked text.
 */
@AndroidEntryPoint
class SnapshotCompareActivity : AppCompatActivity() {

    @Inject lateinit var systemInfoDialogManager: SystemInfoDialogManager

    private lateinit var binding: ActivitySnapshotsBinding
    private var hideLive = true
    private var sides: Sides? = null

    /** Both sides resolved: names, sections and the live-row entries of either side. */
    private class Sides(
        val fromName: String,
        val toName: String,
        val from: List<SystemInfoSection>,
        val to: List<SystemInfoSection>,
        val volatileEntries: Set<String>,
    )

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
        hideLive = savedInstanceState?.getBoolean(STATE_HIDE_LIVE, true) ?: true
        binding.snapshotsToolbar.setUpNavigation(this)
        binding.snapshotsToolbar.applyFocusHighlights()
        binding.snapshotsToolbar.title = getString(R.string.snapshot_compare_title)
        binding.snapshotsToolbar.inflateMenu(R.menu.menu_snapshot_compare)
        binding.snapshotsToolbar.setOnMenuItemClickListener { item -> onAction(item.itemId) }
        load()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_HIDE_LIVE, hideLive)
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

    private fun load() {
        val store = SnapshotStore(this)
        val from = intent.getStringExtra(EXTRA_FROM)?.let(store::load)
        if (from == null) {
            finish()
            return
        }
        val toId = intent.getStringExtra(EXTRA_TO)
        val to = toId?.let(store::load)
        if (toId != null && to == null) {
            finish()
            return
        }
        if (to != null) {
            sides = Sides(
                SnapshotTexts.name(this, from), SnapshotTexts.name(this, to),
                from.sections, to.sections,
                // The current list covers rows that a snapshot saved by an earlier build did not record as live.
                from.volatileFields + to.volatileFields + VolatileFields.labelsOf { getString(it) },
            )
            render()
            return
        }
        lifecycleScope.launch {
            val report = systemInfoDialogManager.gather(this@SnapshotCompareActivity)
            if (isFinishing || isDestroyed) return@launch
            sides = Sides(
                SnapshotTexts.name(this@SnapshotCompareActivity, from),
                getString(R.string.snapshot_current_name),
                from.sections, report.sections.filter { it.fields.isNotEmpty() },
                from.volatileFields + VolatileFields.labelsOf { getString(it) },
            )
            render()
        }
    }

    private fun diff(shown: Sides): SnapshotDiff =
        SnapshotComparer.compare(shown.from, shown.to, shown.volatileEntries, hideLive)

    private fun render() {
        val shown = sides ?: return
        val result = diff(shown)
        val content = binding.snapshotsContent
        content.removeAllViews()
        content.addView(
            label(
                getString(R.string.snapshot_compare_from, shown.fromName) + "\n" +
                    getString(R.string.snapshot_compare_to, shown.toName),
                bold = false,
            ),
        )
        content.addView(
            CheckBox(this).apply {
                text = getString(R.string.snapshot_hide_live)
                isChecked = hideLive
                setOnCheckedChangeListener { _, checked ->
                    hideLive = checked
                    render()
                }
            },
        )
        val words = SnapshotTexts.words(this)
        content.addView(
            label(if (result.isEmpty) words.noDifferences else words.summary(result.changeCount, result.sectionCount), bold = true),
        )
        if (hideLive && result.hiddenLive > 0) {
            content.addView(label(getString(R.string.snapshot_hidden_live, result.hiddenLive), bold = false))
        }
        result.sections.forEach { section ->
            content.addView(label(section.title, bold = true))
            section.changes.forEach { change ->
                val line = when (change.kind) {
                    ChangeKind.CHANGED -> words.changed(change.label, change.oldValue.orEmpty(), change.newValue.orEmpty())
                    ChangeKind.ADDED -> words.added(change.label, change.newValue.orEmpty())
                    ChangeKind.REMOVED -> words.removed(change.label, change.oldValue.orEmpty())
                }
                content.addView(label(line, bold = false))
            }
        }
    }

    private fun text(): String? {
        val shown = sides ?: return null
        val header = listOf(
            getString(R.string.snapshot_compare_from, shown.fromName),
            getString(R.string.snapshot_compare_to, shown.toName),
        )
        return SnapshotDiffText.render(header, diff(shown), SnapshotTexts.words(this))
    }

    private fun onAction(itemId: Int): Boolean {
        val text = text() ?: return false
        when (itemId) {
            R.id.action_snapshot_compare_copy -> copyTextToClipboard(getString(R.string.snapshot_compare_title), text)
            R.id.action_snapshot_compare_share -> {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, getString(R.string.snapshot_compare_title))
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                startActivity(Intent.createChooser(send, getString(R.string.share)))
            }
            else -> return false
        }
        return true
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
        const val EXTRA_FROM = "snapshot_from"
        const val EXTRA_TO = "snapshot_to"
        private const val STATE_HIDE_LIVE = "hide_live"

        /** [toId] null compares [fromId] with the current report. */
        fun createIntent(context: Context, fromId: String, toId: String?): Intent =
            Intent(context, SnapshotCompareActivity::class.java).apply {
                putExtra(EXTRA_FROM, fromId)
                if (toId != null) putExtra(EXTRA_TO, toId)
            }
    }
}
