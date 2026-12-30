package com.sza.deviceinfo.ui.watchreports

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.Menu
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.content.FileProvider
import androidx.core.view.children
import androidx.lifecycle.lifecycleScope
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.clipboard.copyTextToClipboard
import com.sza.deviceinfo.core.clipboard.shouldShowCopyToast
import com.sza.deviceinfo.core.systeminfo.WatchReport
import com.sza.deviceinfo.core.systeminfo.WatchReportParser
import com.sza.deviceinfo.core.systeminfo.WatchReportSection
import com.sza.deviceinfo.core.util.rethrowIfCancellation
import com.sza.deviceinfo.databinding.ActivityWatchReportsBinding
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.InterfaceScale
import com.sza.deviceinfo.ui.common.RemoteAction
import com.sza.deviceinfo.ui.common.ReportDocumentSaver
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.ui.common.widget.CollapsibleSectionHeader
import com.sza.deviceinfo.ui.common.writeReportToDownloads
import com.sza.deviceinfo.util.applySystemBarInsetPadding
import com.sza.deviceinfo.util.queryIntentActivitiesCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    private val documentSaver = ReportDocumentSaver(
        registryKey = "watch_report_save",
        cacheFileName = null,
        ioDispatcher = Dispatchers.IO,
        fallbackTextProvider = {
            val resolved = file ?: WatchReportFiles.resolve(this, intent.getStringExtra(EXTRA_FILE))
            resolved?.let { runCatching { it.readText() }.getOrNull() }
        },
    )

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(InterfaceScale.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ColorThemePrefs.applyThemeOverlay(this)
        binding = ActivityWatchReportsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        documentSaver.bind(this)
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
        files.forEachIndexed { index, f ->
            val parsed = runCatching { WatchReportParser.parse(f.readText()) }.getOrNull()
            // One value per line, so a long watch app version never leaves its build number alone on a line.
            val lines = listOfNotNull(parsed?.device, capturedText(parsed, f), parsed?.watchApp)
            if (index > 0) content.addView(rule())
            content.addView(reportRow(lines.joinToString("\n").ifEmpty { f.name }, f.name))
        }
    }

    private fun capturedText(parsed: WatchReport?, source: File): String? =
        (parsed?.captured ?: WatchReportDates.stampOf(source.name))?.let { WatchReportDates.display(it) }

    private fun reportRow(text: String, fileName: String): View = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        )
        minimumHeight = (48 * resources.displayMetrics.density).toInt()
        isFocusable = true
        isClickable = true
        val ripple = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true)
        setBackgroundResource(ripple.resourceId)
        addView(
            label(text, bold = false).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
        )
        addView(
            ImageView(context).apply {
                setImageResource(R.drawable.ic_chevron_right)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        )
        setOnClickListener { startActivity(createIntent(context, fileName)) }
    }

    private fun showReport() {
        val parsed = report ?: return
        val content = binding.watchReportsContent
        content.removeAllViews()
        val captured = parsed.captured?.let { WatchReportDates.display(it) }
        val header = listOfNotNull(parsed.device, captured, parsed.watchApp).joinToString("\n")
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
            val isFiltered = searching && lines.size < section.lines.size
            val fullMessage = getString(R.string.sysinfo_toast_section_copied, section.title)
            if (isFiltered) {
                copyTextToClipboard(
                    label = "${section.title} (${lines.size}/${section.lines.size})",
                    text = (listOf(section.title) + lines).joinToString("\n"),
                    showToast = false,
                )
                if (!isFinishing && !isDestroyed) {
                    val message = getString(
                        R.string.sysinfo_toast_section_matching_copied,
                        section.title,
                        lines.size,
                        section.lines.size,
                    )
                    Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
                        .setAction(R.string.sysinfo_action_copy_full_section) {
                            if (!isFinishing && !isDestroyed) {
                                val fullText = (listOf(section.title) + section.lines).joinToString("\n")
                                if (!shouldShowCopyToast()) {
                                    copyTextToClipboard(section.title, fullText, showToast = false)
                                    Snackbar.make(binding.root, fullMessage, Snackbar.LENGTH_SHORT).show()
                                } else {
                                    copyTextToClipboard(section.title, fullText, toastMessage = fullMessage)
                                }
                            }
                        }
                        .show()
                }
            } else {
                val fullText = (listOf(section.title) + section.lines).joinToString("\n")
                if (searching && !shouldShowCopyToast()) {
                    copyTextToClipboard(section.title, fullText, showToast = false)
                    if (!isFinishing && !isDestroyed) {
                        Snackbar.make(binding.root, fullMessage, Snackbar.LENGTH_SHORT).show()
                    }
                } else {
                    copyTextToClipboard(section.title, fullText, toastMessage = fullMessage)
                }
            }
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
        when (TvDevice.resolveRemoteAction(keyCode, event?.repeatCount ?: 0)) {
            RemoteAction.OPEN_MENU -> {
                if (TvDevice.showOverflowMenu(binding.watchReportsToolbar)) return true
            }
            RemoteAction.FOCUS_SEARCH -> {
                if (focusSearch()) return true
            }
            RemoteAction.PAGE_UP -> {
                if (TvDevice.scrollPage(binding.watchReportsContent.parent as? ScrollView, up = true)) return true
            }
            RemoteAction.PAGE_DOWN -> {
                if (TvDevice.scrollPage(binding.watchReportsContent.parent as? ScrollView, up = false)) return true
            }
            else -> Unit
        }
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
            R.id.action_watch_reports_delete -> f?.let { confirm(deleteMessage(it)) { delete(it) } }
            R.id.action_watch_reports_clear -> confirm(getString(R.string.watch_reports_clear_confirm)) {
                WatchReportFiles.list(this).forEach { it.delete() }
                refresh()
            }
            else -> return false
        }
        return true
    }

    /** The confirmation sentence followed by the watch and the moment of the report about to be deleted. */
    private fun deleteMessage(target: File): String {
        val which = listOfNotNull(report?.device, capturedText(report, target)).joinToString("\n")
        val question = getString(R.string.watch_reports_delete_confirm)
        return if (which.isEmpty()) question else "$question\n\n$which"
    }

    private fun confirm(message: String, onYes: () -> Unit) {
        MaterialAlertDialogBuilder(this)
            .setMessage(message)
            .setPositiveButton(R.string.snapshot_action_delete) { _, _ -> onYes() }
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
        if (packageManager.queryIntentActivitiesCompat(send, 0).isEmpty()) {
            Toast.makeText(this, R.string.export_logs_no_share_target, Toast.LENGTH_LONG).show()
            return
        }
        try {
            startActivity(Intent.createChooser(send, getString(R.string.wear_system_info_share_subject)))
        } catch (e: ActivityNotFoundException) {
            Timber.w(e, "WatchReportsActivity: no share target")
            Toast.makeText(this, R.string.export_logs_no_share_target, Toast.LENGTH_LONG).show()
        }
    }

    private fun save(name: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) { writeReportToDownloads(contentResolver, name, text) }
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(
                            this@WatchReportsActivity,
                            getString(R.string.s0116_toast_saved_to_downloads, name),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                    e.rethrowIfCancellation()
                    Timber.w(e, "WatchReportsActivity: saving to Downloads failed")
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this@WatchReportsActivity, R.string.system_info_save_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        } else {
            documentSaver.launch(name, text)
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
