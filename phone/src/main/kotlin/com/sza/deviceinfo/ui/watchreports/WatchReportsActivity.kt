package com.sza.deviceinfo.ui.watchreports

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.view.KeyEvent
import android.view.Menu
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.FileProvider
import androidx.core.view.children
import com.google.android.material.color.MaterialColors
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.clipboard.copyTextToClipboard
import com.sza.deviceinfo.core.systeminfo.WatchReport
import com.sza.deviceinfo.core.systeminfo.WatchReportParser
import com.sza.deviceinfo.core.systeminfo.WatchReportSection
import com.sza.deviceinfo.databinding.ActivityWatchReportsBinding
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.RemoteAction
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.ui.common.widget.CollapsibleSectionHeader
import com.sza.deviceinfo.util.applySystemBarInsetPadding
import timber.log.Timber
import java.io.File
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

/**
 * Reads the reports the watch sent with Send to phone (DEVINF-0109). Without [EXTRA_FILE] it lists the stored
 * reports newest first; with it, it shows one report in collapsible sections with search, copy, save, share and
 * delete. A report that is not in the known layout is shown as plain text.
 *
 * Phone only: the watch is the sender, so there is nothing to show on the watch (PARITY_MATRIX).
 */
class WatchReportsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityWatchReportsBinding
    private var file: File? = null
    private var report: WatchReport? = null
    private var query: String = ""
    private val searchCollapsed = mutableSetOf<String>()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(InterfaceScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ColorThemePrefs.applyThemeOverlay(this)
        binding = ActivityWatchReportsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (TvDevice.isTelevision(this)) {
            val h = resources.getDimensionPixelSize(R.dimen.tv_overscan_horizontal)
            val v = resources.getDimensionPixelSize(R.dimen.tv_overscan_vertical)
            binding.root.setPadding(h, v, h, v)
        }
        binding.root.applySystemBarInsetPadding()
        binding.watchReportsToolbar.setUpNavigation(this)
        binding.watchReportsToolbar.applyFocusHighlights()
        binding.watchReportsToolbar.inflateMenu(R.menu.menu_watch_reports)
        binding.watchReportsToolbar.setOnMenuItemClickListener { item -> onAction(item.itemId) }
        val search = binding.watchReportsToolbar.menu.findItem(R.id.action_watch_reports_search)
            ?.actionView as? SearchView
        search?.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(text: String?) = true

            override fun onQueryTextChange(text: String?): Boolean {
                val next = text.orEmpty().trim()
                if (next != query) searchCollapsed.clear()
                query = next
                showReport()
                return true
            }
        })
        search?.queryHint = getString(R.string.watch_reports_search)
        query = savedInstanceState?.getString(STATE_QUERY).orEmpty()
    }

    override fun onResume() {
        super.onResume()
        val name = intent.getStringExtra(EXTRA_FILE)
        file = WatchReportFiles.resolve(this, name)
        report = file?.let { f -> runCatching { WatchReportParser.parse(f.readText()) }.getOrNull() }
        if (name != null && report == null) {
            // The report was deleted meanwhile (or never readable): back to the list.
            intent.removeExtra(EXTRA_FILE)
        }
        refresh()
        restoreViewport()
    }

    override fun onPause() {
        saveViewport()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_QUERY, query)
    }

    private fun refresh() {
        val detail = report != null
        binding.watchReportsToolbar.title = getString(R.string.watch_reports_title)
        updateMenu(detail)
        if (detail) showReport() else showList()
    }

    private fun updateMenu(detail: Boolean) {
        val menu: Menu = binding.watchReportsToolbar.menu
        listOf(
            R.id.action_watch_reports_search,
            R.id.action_watch_reports_copy,
            R.id.action_watch_reports_save,
            R.id.action_watch_reports_share,
            R.id.action_watch_reports_delete
        ).forEach { menu.findItem(it)?.isVisible = detail }
        menu.findItem(R.id.action_watch_reports_clear)?.isVisible =
            !detail && WatchReportFiles.list(this).isNotEmpty()
    }

    private fun showList() {
        val content = binding.watchReportsContent
        content.removeAllViews()
        val files = WatchReportFiles.list(this)
        if (files.isEmpty()) {
            content.addView(label(getString(R.string.watch_reports_empty), bold = false))
            return
        }
        files.forEach { f ->
            val parsed = runCatching { WatchReportParser.parse(f.readText()) }.getOrNull()
            val title = parsed?.device ?: f.name
            val sub = listOfNotNull(parsed?.captured, parsed?.watchApp).joinToString("  ")
            val row = label(if (sub.isEmpty()) title else "$title\n$sub", bold = false)
            row.isFocusable = true
            row.isClickable = true
            row.setOnClickListener { startActivity(createIntent(this, f.name)) }
            content.addView(row)
        }
    }

    private fun showReport() {
        val parsed = report ?: return
        val content = binding.watchReportsContent
        content.removeAllViews()
        val header = listOfNotNull(parsed.device, parsed.watchApp, parsed.captured).joinToString("\n")
        if (header.isNotEmpty()) content.addView(label(header, bold = false))
        if (parsed.sections.isEmpty()) {
            val lines = filter(parsed.body.lines())
            content.addView(label(lines.joinToString("\n").ifEmpty { getString(R.string.watch_reports_no_match) }, false))
            return
        }
        var shown = 0
        parsed.sections.forEach { section ->
            val lines = filter(section.lines)
            if (lines.isEmpty()) return@forEach
            shown++
            addSection(content, section, lines)
        }
        if (shown == 0) content.addView(label(getString(R.string.watch_reports_no_match), bold = false))
    }

    /**
     * One report section as a collapsible group. While a search is active every match starts open and a collapse
     * lasts for that search only; otherwise the choice is remembered by section title, shared by all reports.
     */
    private fun addSection(content: LinearLayout, section: WatchReportSection, lines: List<String>) {
        val searching = query.isNotEmpty()
        val open = if (searching) section.title !in searchCollapsed else section.title in expandedTitles()
        val body = label(lines.joinToString("\n"), bold = false)
        body.visibility = if (open) View.VISIBLE else View.GONE
        val header = CollapsibleSectionHeader(this)
        header.tag = section.title
        header.setTitle(section.title)
        header.setTitleUnbounded()
        header.setExpanded(open, notify = false)
        header.setOnExpandedChangeListener { expanded ->
            body.visibility = if (expanded) View.VISIBLE else View.GONE
            if (searching) {
                if (expanded) searchCollapsed.remove(section.title) else searchCollapsed.add(section.title)
            } else {
                val titles = expandedTitles().toMutableSet()
                if (expanded) titles.add(section.title) else titles.remove(section.title)
                preferences().edit().putStringSet(KEY_EXPANDED, titles).apply()
            }
        }
        header.findViewById<View>(R.id.csh_toggleRow).setOnLongClickListener {
            copyTextToClipboard(section.title, (listOf(section.title) + section.lines).joinToString("\n"))
            true
        }
        if (content.childCount > 0) content.addView(rule())
        content.addView(header)
        content.addView(body)
    }

    /** The rule above a header that follows content (COLLAPSIBLE-GROUP section 10 item I). */
    private fun rule(): View = View(this).apply {
        setBackgroundColor(MaterialColors.getColor(this, MaterialR.attr.colorOutlineVariant))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            resources.displayMetrics.density.roundToInt().coerceAtLeast(1)
        )
    }

    private fun preferences() = getSharedPreferences(PREFERENCES, MODE_PRIVATE)

    private fun expandedTitles(): Set<String> = preferences().getStringSet(KEY_EXPANDED, null).orEmpty()

    /** The viewport as the topmost header at or above the scroll position and the offset below it. */
    private fun saveViewport() {
        if (report == null || query.isNotEmpty()) return
        val content = binding.watchReportsContent
        val scrollY = (content.parent as View).scrollY
        val anchor = content.children.filter { it is CollapsibleSectionHeader && it.top <= scrollY }.lastOrNull()
        preferences().edit()
            .putString(KEY_ANCHOR, anchor?.tag as? String)
            .putInt(KEY_OFFSET, scrollY - (anchor?.top ?: 0))
            .apply()
    }

    private fun restoreViewport() {
        if (report == null || query.isNotEmpty()) return
        val content = binding.watchReportsContent
        val title = preferences().getString(KEY_ANCHOR, null)
        val offset = preferences().getInt(KEY_OFFSET, 0)
        content.post {
            // A retired or renamed section leaves the report at its top.
            val top = if (title == null) 0 else content.children.firstOrNull { it.tag == title }?.top ?: return@post
            (content.parent as View).scrollTo(0, top + offset)
        }
    }

    private fun focusSearch(): Boolean {
        val item = binding.watchReportsToolbar.menu.findItem(R.id.action_watch_reports_search)
        if (item == null || !item.isVisible) return false
        val search = item.actionView as? SearchView ?: return false
        val kept = query
        item.expandActionView()
        search.isIconified = false
        if (kept.isNotEmpty()) search.setQuery(kept, false)
        search.requestFocus()
        return true
    }

    override fun dispatchKeyShortcutEvent(event: KeyEvent): Boolean {
        val find = event.action == KeyEvent.ACTION_DOWN && event.hasModifiers(KeyEvent.META_CTRL_ON) &&
            event.keyCode == KeyEvent.KEYCODE_F
        if (find && focusSearch()) return true
        return super.dispatchKeyShortcutEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val action = TvDevice.resolveRemoteAction(keyCode, event?.repeatCount ?: 0)
        if (action == RemoteAction.FOCUS_SEARCH && focusSearch()) return true
        return super.onKeyDown(keyCode, event)
    }

    private fun filter(lines: List<String>): List<String> =
        if (query.isEmpty()) lines else lines.filter { it.contains(query, ignoreCase = true) }

    private fun label(text: String, bold: Boolean): TextView = TextView(this).apply {
        this.text = text
        setTextIsSelectable(false)
        textSize = if (bold) 18f else 15f
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        val pad = (8 * resources.displayMetrics.density).toInt()
        setPadding(0, pad, 0, pad)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
    }

    private fun onAction(itemId: Int): Boolean {
        val f = file
        val text = f?.let { runCatching { it.readText() }.getOrNull() }
        when (itemId) {
            R.id.action_watch_reports_copy -> text?.let { copyTextToClipboard(getString(R.string.watch_reports_title), it) }
            R.id.action_watch_reports_save -> if (f != null && text != null) save(f.name, text)
            R.id.action_watch_reports_share -> f?.let(::share)
            R.id.action_watch_reports_delete -> f?.let { confirm(R.string.watch_reports_delete_confirm) { delete(it) } }
            R.id.action_watch_reports_clear -> confirm(R.string.watch_reports_clear_confirm) {
                WatchReportFiles.list(this).forEach { it.delete() }
                refresh()
            }
            else -> return false
        }
        return true
    }

    private fun confirm(messageRes: Int, onYes: () -> Unit) {
        AlertDialog.Builder(this)
            .setMessage(messageRes)
            .setPositiveButton(android.R.string.ok) { _, _ -> onYes() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun delete(target: File) {
        target.delete()
        finish()
    }

    private fun share(target: File) {
        val uri = runCatching {
            FileProvider.getUriForFile(this, "$packageName.fileprovider", target)
        }.onFailure { Timber.w(it, "WatchReportsActivity: no shareable URI") }.getOrNull() ?: return
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, getString(R.string.wear_system_info_share_subject))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, getString(R.string.wear_system_info_share_subject)))
    }

    private fun save(name: String, text: String) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, "text/plain")
                }
                val uri = checkNotNull(contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
                checkNotNull(contentResolver.openOutputStream(uri)).use { it.write(text.toByteArray()) }
            } else {
                @Suppress("DEPRECATION")
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name)
                    .writeText(text)
            }
            Toast.makeText(this, getString(R.string.s0116_toast_saved_to_downloads, name), Toast.LENGTH_SHORT).show()
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            Timber.w(e, "WatchReportsActivity: saving to Downloads failed")
            Toast.makeText(this, R.string.system_info_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    companion object {
        const val EXTRA_FILE = "watch_report_file"
        private const val STATE_QUERY = "query"
        private const val PREFERENCES = "watch_report_viewer"
        private const val KEY_EXPANDED = "expanded_sections"
        private const val KEY_ANCHOR = "viewport_anchor"
        private const val KEY_OFFSET = "viewport_offset"

        /** [fileName] null opens the list; otherwise the named stored report. */
        fun createIntent(context: Context, fileName: String? = null): Intent =
            Intent(context, WatchReportsActivity::class.java).apply {
                if (fileName != null) putExtra(EXTRA_FILE, fileName)
            }
    }
}
