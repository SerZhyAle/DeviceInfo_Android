package com.sza.deviceinfo.ui.systeminfo.helpers

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.MenuItemCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.clipboard.copyTextToClipboard
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.core.systeminfo.renderSystemInfo
import com.sza.deviceinfo.core.util.rethrowIfCancellation
import com.sza.deviceinfo.databinding.ActivitySystemInfoBinding
import com.sza.deviceinfo.di.IoDispatcher
import com.sza.deviceinfo.domain.repository.SystemInfoGroupStateRepository
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.ui.help.HelpLauncher
import com.sza.deviceinfo.ui.help.HelpSurfaces
import com.sza.deviceinfo.ui.systeminfo.adapter.SystemInfoAdapter
import com.sza.deviceinfo.ui.systeminfo.model.SystemInfoListItem
import com.sza.deviceinfo.util.applySystemBarInsetPadding
import com.sza.deviceinfo.util.dimenIgnoringFontScale
import com.sza.deviceinfo.util.keepHintOnOneLine
import com.sza.deviceinfo.util.queryIntentActivitiesCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import kotlin.math.ceil

/**
 * Keeps report gathering, rendering and export behaviour out of the screen host.
 *
 * S0024 deliberate difference from upstream: the Help action opens the in-app help through [HelpLauncher] and carries
 * the accessible name and tooltip "Help (F1)"; upstream left its branch empty.
 * DEVINF-0077 deliberate difference from upstream: the overflow menu offers About DeviceInfo ([AboutDialog.show],
 * `ABOUT-PAGE` 1.1 rules 1 to 7).
 * DEVINF-0069 deliberate differences: uses the responsive equal-width collapsed grid under `CANONR-0181` (two columns
 * portrait, four landscape, stepping down when width or text/interface scale cannot fit both 48 dp controls and a
 * readable caption), adds the phone [ColorThemePicker] in overflow, and keeps viewport restoration, search-collapse
 * state, notification recovery, and [InterfaceScalePicker].
 */
class SystemInfoWindowManager @Inject constructor(
    private val systemInfoDialogManager: SystemInfoDialogManager,
    private val notificationPermission: NotificationPermissionCoordinator,
    @ApplicationContext private val appContext: Context,
    groupStateRepository: SystemInfoGroupStateRepository,
    private val viewportStore: SystemInfoViewportStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    private var currentReport: SystemInfoReport? = null
    private var systemInfoAdapter: SystemInfoAdapter? = null
    private val expansionState = SystemInfoExpansionState(groupStateRepository)
    private var currentQuery: String = ""

    private var recyclerView: RecyclerView? = null
    private var gridLayoutManager: GridLayoutManager? = null
    private var longestCaptionWordPx: Int = 0

    /**
     * Groups the user closed while a search is showing (COLLAPSIBLE-GROUP 1.2 section 4 rule 2: a search expands the
     * groups that hold matches, but activating a header still toggles it). It belongs to one search text and is
     * dropped when the text changes. Nothing here is remembered across launches: a search is a view of the report,
     * not a change to the groups' own state.
     */
    private val searchCollapsed = mutableSetOf<String>()
    private var searchedText: String = ""

    /** The saved viewport is applied once per screen instance, after the first list is on screen. */
    private var viewportPending = true

    /** Header key to re-focus after expand/collapse reflows the grid under D-pad/keyboard navigation (DEVINF-0097). */
    private var pendingFocusStateKey: String? = null

    /** Places initial focus on the first list item on Android TV once the report renders (DEVINF-0097). */
    private var initialFocusPending = false

    suspend fun gather(context: Context): SystemInfoReport = systemInfoDialogManager.gather(context)

    /** Raises the one-time notification explanation once the report is on screen. */
    fun onScreenShown(activity: AppCompatActivity) = notificationPermission.onScreenShown(activity)

    /**
     * Re-reads whether notifications are on, so the menu entry follows a return from the system settings, and
     * resumes the live updates the user switched on (DEVINF-0108).
     */
    fun onResume(activity: AppCompatActivity, binding: ActivitySystemInfoBinding) {
        notificationPermission.refreshMenu(binding)
        if (liveEnabled) startLive(activity, binding)
    }

    /** Live updates never run while the screen is not in the foreground (DEVINF-0108). */
    fun onPause() = stopLive()

    /** DEVINF-0108: whether the user switched Live updates on; it lasts for this screen instance only. */
    private var liveEnabled = false
    private var liveJob: Job? = null
    private var refreshing = false

    private fun startLive(activity: AppCompatActivity, binding: ActivitySystemInfoBinding) {
        if (liveJob?.isActive == true) return
        binding.systemInfoToolbar.subtitle = activity.getString(R.string.sysinfo_live_updates_active)
        liveJob = activity.lifecycleScope.launch {
            while (isActive) {
                delay(LIVE_INTERVAL_MS)
                refreshGroups(activity, binding, LIVE_GROUPS, showIndicator = false)
            }
        }
    }

    private fun stopLive() {
        liveJob?.cancel()
        liveJob = null
    }

    private fun setLive(activity: AppCompatActivity, binding: ActivitySystemInfoBinding, enabled: Boolean) {
        liveEnabled = enabled
        binding.systemInfoToolbar.menu.findItem(R.id.action_system_info_live)?.isChecked = enabled
        if (enabled) {
            startLive(activity, binding)
        } else {
            stopLive()
            binding.systemInfoToolbar.subtitle = null
        }
    }

    /**
     * Re-reads [groups] off the main thread and renders the result in place: the list is diffed, so the scroll
     * position, the open groups and the focus stay. A read still running is not doubled up.
     */
    private suspend fun refreshGroups(
        activity: AppCompatActivity,
        binding: ActivitySystemInfoBinding,
        groups: Set<SystemInfoGroup>,
        showIndicator: Boolean,
    ) {
        if (refreshing || currentReport == null) {
            binding.systemInfoSwipeRefresh.isRefreshing = false
            return
        }
        refreshing = true
        if (showIndicator) binding.systemInfoSwipeRefresh.isRefreshing = true
        try {
            val report = systemInfoDialogManager.refresh(groups)
            if (!activity.isFinishing && !activity.isDestroyed) render(binding, report)
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            e.rethrowIfCancellation()
            Timber.w(e, "SystemInfoWindowManager: refreshing the report failed")
        } finally {
            refreshing = false
            binding.systemInfoSwipeRefresh.isRefreshing = false
        }
    }

    private fun refreshNow(activity: AppCompatActivity, binding: ActivitySystemInfoBinding, groups: Set<SystemInfoGroup>) {
        activity.lifecycleScope.launch { refreshGroups(activity, binding, groups, showIndicator = true) }
    }

    /** The Refresh action and its shortcuts (menu, Ctrl+R, F5, pull-down): everything except the benchmarks. */
    fun refreshReport(activity: AppCompatActivity, binding: ActivitySystemInfoBinding) =
        refreshNow(activity, binding, REFRESH_GROUPS)

    fun bind(activity: AppCompatActivity, binding: ActivitySystemInfoBinding) {
        notificationPermission.bind(activity, binding)
        val isTv = TvDevice.isTelevision(activity)
        initialFocusPending = isTv
        if (isTv) {
            val h = activity.resources.getDimensionPixelSize(R.dimen.tv_overscan_horizontal)
            val v = activity.resources.getDimensionPixelSize(R.dimen.tv_overscan_vertical)
            binding.root.setPadding(h, v, h, v)
        }
        binding.root.applySystemBarInsetPadding()
        binding.systemInfoToolbar.setUpNavigation(activity)
        binding.systemInfoToolbar.applyFocusHighlights()
        binding.systemInfoToolbar.menu.setQwertyMode(true)
        binding.systemInfoToolbar.setOnMenuItemClickListener { item -> onAction(activity, binding, item.itemId) }
        binding.systemInfoSwipeRefresh.setOnRefreshListener { refreshReport(activity, binding) }
        // FMS_A S5045: at a large font scale the title wraps and the search hint shrinks, so neither is cut.
        val fitFloorPx = activity.resources.dimenIgnoringFontScale(R.dimen.text_size_small)
        binding.systemInfoToolbar.wrapTitle(maxLines = 2)
        binding.systemInfoSearchView.findViewById<TextView>(androidx.appcompat.R.id.search_src_text)
            ?.keepHintOnOneLine(fitFloorPx)
        binding.systemInfoToolbar.menu.findItem(R.id.action_system_info_save)?.let {
            MenuItemCompat.setTooltipText(it, activity.getString(R.string.sysinfo_save_shortcut_tooltip))
        }
        // CONTEXT-HELP rule 2: the Help action is named "Help (F1)" for the eye and for a screen reader.
        binding.systemInfoToolbar.menu.findItem(R.id.action_help)?.let {
            val name = activity.getString(R.string.sysinfo_help_shortcut_tooltip)
            MenuItemCompat.setTooltipText(it, name)
            MenuItemCompat.setContentDescription(it, name)
        }
        TooltipCompat.setTooltipText(binding.systemInfoSearchView, activity.getString(R.string.sysinfo_search_shortcut_tooltip))

        systemInfoAdapter = SystemInfoAdapter(
            onToggleSection = { stateKey -> onToggleSection(binding, stateKey) },
            onCopySection = { stateKey -> onCopySection(stateKey) },
            onCopyField = { label, value -> onCopyField(label, value) },
        )

        val list = binding.systemInfoRecyclerView
        val resources = activity.resources
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val initialMinTileWidthPx = minCollapsedTileWidthPx(resources, longestCaptionWordPx)
        val initialUsableWidth = (resources.configuration.screenWidthDp * resources.displayMetrics.density).toInt()
        val initialSpans = SystemInfoGridColumns.spanCountFor(initialUsableWidth, initialMinTileWidthPx, isLandscape)
        val manager = GridLayoutManager(activity, initialSpans)
        manager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val spanCount = manager.spanCount
                val item = systemInfoAdapter?.currentList?.getOrNull(position) ?: return spanCount
                return when (item) {
                    is SystemInfoListItem.SectionHeader -> if (item.isExpanded) spanCount else 1
                    is SystemInfoListItem.Field -> spanCount
                    is SystemInfoListItem.EmptyState -> spanCount
                }
            }
        }
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val width = usableWidthPx(list)
            if (width > 0) {
                val minWidth = minCollapsedTileWidthPx(resources, longestCaptionWordPx)
                val count = SystemInfoGridColumns.spanCountFor(width, minWidth, isLandscape)
                if (manager.spanCount != count) manager.spanCount = count
            }
        }
        recyclerView = list
        gridLayoutManager = manager

        list.apply {
            layoutManager = manager
            addItemDecoration(SystemInfoHeaderRule(context))
            adapter = systemInfoAdapter
        }

        binding.systemInfoSearchView.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?): Boolean {
                currentQuery = query.orEmpty()
                filterAndSubmit(currentQuery)
                return true
            }

            override fun onQueryTextChange(newText: String?): Boolean {
                currentQuery = newText.orEmpty()
                filterAndSubmit(currentQuery)
                return true
            }
        })
    }

    private fun onAction(activity: AppCompatActivity, binding: ActivitySystemInfoBinding, itemId: Int): Boolean {
        val report = currentReport
        when (itemId) {
            R.id.action_system_info_refresh -> refreshReport(activity, binding)
            R.id.action_system_info_live -> setLive(activity, binding, !liveEnabled)
            R.id.action_system_info_rerun_benchmarks -> refreshNow(activity, binding, setOf(SystemInfoGroup.BENCHMARKS))
            R.id.action_system_info_copy -> report?.let(::copyReport)
            R.id.action_system_info_copy_full ->
                report?.takeIf { it.hasSensitive }?.let {
                    systemInfoDialogManager.confirmAndCopyFullReport(activity, it.fullText)
                }
            R.id.action_system_info_save -> report?.let { activity.lifecycleScope.launch { saveReport(it) } }
            R.id.action_system_info_share -> report?.let { share(activity, it.maskedText) }
            R.id.action_system_info_expand_collapse -> toggleExpandCollapseAll(binding)
            R.id.action_system_info_notifications -> notificationPermission.onMenuAction(activity)
            R.id.action_system_info_interface_size -> InterfaceScalePicker.show(activity)
            R.id.action_system_info_color_theme -> ColorThemePicker.show(activity)
            R.id.action_system_info_save_snapshot ->
                report?.let { com.sza.deviceinfo.ui.snapshots.SnapshotSaver.show(activity, it) }
            R.id.action_system_info_snapshots ->
                activity.startActivity(com.sza.deviceinfo.ui.snapshots.SnapshotsActivity.createIntent(activity))
            R.id.action_system_info_watch_reports ->
                activity.startActivity(com.sza.deviceinfo.ui.watchreports.WatchReportsActivity.createIntent(activity))
            R.id.action_system_info_display_check ->
                activity.startActivity(
                    com.sza.deviceinfo.ui.displaycheck.DisplayTouchCheckActivity.createIntent(activity),
                )
            R.id.action_system_info_about -> AboutDialog.show(activity)
            R.id.action_help -> HelpLauncher.open(activity, HelpSurfaces.SYSTEM_INFO)
            else -> return false
        }
        return true
    }

    fun render(binding: ActivitySystemInfoBinding, report: SystemInfoReport) {
        currentReport = report
        applySpanCount(binding.root.resources, report)
        binding.systemInfoToolbar.menu.findItem(R.id.action_system_info_copy_full)?.isVisible = report.hasSensitive
        updateExpandCollapseIcon(binding)
        filterAndSubmit(currentQuery)
    }

    private fun toggleExpandCollapseAll(binding: ActivitySystemInfoBinding) {
        val sections = nonEmptySections() ?: return
        expansionState.setAll(sections, expanded = !expansionState.allExpanded(sections))
        searchCollapsed.clear()
        updateExpandCollapseIcon(binding)
        filterAndSubmit(currentQuery)
    }

    /**
     * Activating a header opens or closes its group. While a search is showing the groups that hold matches are
     * open, so the activation only closes or reopens that group for this search and leaves the remembered state
     * alone. Either way the activated header stays the viewport anchor.
     */
    /**
     * Scrolls the report list by one page (75% of viewport height) for TV remote Channel/Page Up/Down keys (DEVINF-0097).
     */
    fun scrollPage(up: Boolean): Boolean {
        val list = recyclerView ?: return false
        val step = (list.height * PAGE_SCROLL_FRACTION).toInt().coerceAtLeast(1)
        val dy = if (up) -step else step
        if (!list.canScrollVertically(dy)) return false
        list.smoothScrollBy(0, dy)
        return true
    }

    private fun onToggleSection(binding: ActivitySystemInfoBinding, stateKey: String) {
        val anchor = captureHeaderAnchor(stateKey)
        if (!binding.root.isInTouchMode || recyclerView?.findFocus() != null) {
            pendingFocusStateKey = stateKey
        }
        if (currentQuery.isSearching()) {
            if (!searchCollapsed.add(stateKey)) searchCollapsed.remove(stateKey)
        } else {
            expansionState.toggle(stateKey)
        }
        updateExpandCollapseIcon(binding)
        filterAndSubmit(currentQuery, anchor)
    }

    private fun String.isSearching(): Boolean = trim().isNotEmpty()

    private fun usableWidthPx(list: RecyclerView): Int = list.width - list.paddingLeft - list.paddingRight

    /** Where the activated header sits now, so it can be put back at the same height after the list reflows. */
    private fun captureHeaderAnchor(stateKey: String): SystemInfoViewportAnchor? {
        val list = recyclerView ?: return null
        val position = systemInfoAdapter?.currentList
            ?.indexOfFirst { it is SystemInfoListItem.SectionHeader && it.stateKey == stateKey }
            ?: return null
        if (position < 0) return null
        val view = list.layoutManager?.findViewByPosition(position) ?: return null
        return SystemInfoViewportAnchor("h:$stateKey", view.top - list.paddingTop)
    }

    /**
     * Puts the anchor's item back at its offset once, after the list that holds it is committed. The activity does
     * not scroll to the first child, the top or the end of the group; a boundary keeps the closest feasible position
     * because the layout manager clamps the offset instead of retrying.
     */
    private fun restoreAnchor(items: List<SystemInfoListItem>, anchor: SystemInfoViewportAnchor) {
        val position = items.indexOfAnchor(anchor.key)
        if (position >= 0) gridLayoutManager?.scrollToPositionWithOffset(position, anchor.offsetPx)
    }

    /**
     * Remembers the first visible item and its offset (COLLAPSIBLE-GROUP 1.2 section 4 rule 7). A search is only a
     * view of the report, so its scroll position is not remembered, and nothing is saved before a list is shown.
     */
    fun saveViewport() {
        val list = recyclerView ?: return
        val manager = gridLayoutManager ?: return
        if (currentQuery.isSearching()) return
        val position = manager.findFirstVisibleItemPosition()
        if (position == RecyclerView.NO_POSITION) return
        val key = systemInfoAdapter?.currentList?.getOrNull(position)?.anchorKey() ?: return
        val view = manager.findViewByPosition(position) ?: return
        viewportStore.save(SystemInfoViewportAnchor(key, view.top - list.paddingTop))
    }

    private fun nonEmptySections(): List<SystemInfoSection>? =
        currentReport?.sections?.filter { it.fields.isNotEmpty() }

    private fun updateExpandCollapseIcon(binding: ActivitySystemInfoBinding) {
        val sections = nonEmptySections() ?: return
        val item = binding.systemInfoToolbar.menu.findItem(R.id.action_system_info_expand_collapse) ?: return
        if (expansionState.allExpanded(sections)) {
            item.setIcon(R.drawable.ic_expand_less)
            item.setTitle(R.string.sysinfo_action_collapse_all)
        } else {
            item.setIcon(R.drawable.ic_expand_more)
            item.setTitle(R.string.sysinfo_action_expand_all)
        }
    }

    private fun filterAndSubmit(query: String, anchor: SystemInfoViewportAnchor? = null) {
        val report = currentReport ?: return
        val items = mutableListOf<SystemInfoListItem>()
        val trimmedQuery = query.trim()
        val isSearch = trimmedQuery.isNotEmpty()
        if (trimmedQuery != searchedText) {
            searchedText = trimmedQuery
            searchCollapsed.clear()
        }

        val normalizedQuery = normalizeSystemInfoSearch(trimmedQuery)
        report.sections.filter { it.fields.isNotEmpty() }.forEach { section ->
            val sectionTitleMatches = isSearch && matchesSystemInfoSearch(section.title, trimmedQuery, normalizedQuery)
            val matchingFields = if (isSearch) {
                if (sectionTitleMatches) {
                    section.fields
                } else {
                    section.fields.filter { (label, value) ->
                        matchesSystemInfoSearch(label, trimmedQuery, normalizedQuery) ||
                            matchesSystemInfoSearch(value, trimmedQuery, normalizedQuery)
                    }
                }
            } else {
                section.fields
            }

            if (matchingFields.isNotEmpty()) {
                val isExpanded = if (isSearch) {
                    section.stateKey !in searchCollapsed
                } else {
                    expansionState.isExpanded(section.stateKey)
                }
                items.add(
                    SystemInfoListItem.SectionHeader(
                        title = section.title,
                        stateKey = section.stateKey,
                        count = matchingFields.size,
                        isExpanded = isExpanded,
                        iconRes = SystemInfoGroupIcons.iconFor(section.group),
                    )
                )
                if (isExpanded) {
                    matchingFields.forEachIndexed { index, (label, value) ->
                        items.add(
                            SystemInfoListItem.Field(
                                sectionKey = section.stateKey,
                                label = label,
                                value = value,
                                isShaded = index % 2 == 1,
                            )
                        )
                    }
                }
            }
        }

        if (items.isEmpty() && isSearch) {
            items.add(
                SystemInfoListItem.EmptyState(
                    message = appContext.getString(R.string.sysinfo_search_empty),
                )
            )
        }

        systemInfoAdapter?.submitList(items) {
            val restore = anchor ?: savedViewportOnce(isSearch)
            if (restore != null) restoreAnchor(items, restore)
            val focusKey = pendingFocusStateKey
            pendingFocusStateKey = null
            if (focusKey != null) {
                restoreSectionFocus(items, focusKey)
            } else if (initialFocusPending && items.isNotEmpty()) {
                initialFocusPending = false
                focusFirstListItem()
            }
        }
    }

    private fun restoreSectionFocus(items: List<SystemInfoListItem>, stateKey: String) {
        val list = recyclerView ?: return
        val position = items.indexOfFirst { it is SystemInfoListItem.SectionHeader && it.stateKey == stateKey }
        if (position < 0) return
        list.post {
            val holder = list.findViewHolderForAdapterPosition(position) ?: return@post
            val toggle = holder.itemView.findViewById<View>(R.id.csh_toggleRow)
            (toggle ?: holder.itemView).requestFocus()
        }
    }

    private fun focusFirstListItem() {
        val list = recyclerView ?: return
        list.post {
            // the platform's default focus is the toolbar's Back arrow, where a remote's first OK closes the app
            val focused = list.rootView?.findFocus()
            if (focused != null && focused.parent !is Toolbar) return@post
            val holder = list.findViewHolderForAdapterPosition(0) ?: return@post
            val toggle = holder.itemView.findViewById<View>(R.id.csh_toggleRow)
            (toggle ?: holder.itemView).requestFocus()
        }
    }

    /** The remembered viewport, handed out once per screen instance and never while a search is showing. */
    private fun savedViewportOnce(isSearch: Boolean): SystemInfoViewportAnchor? {
        if (!viewportPending || isSearch) return null
        viewportPending = false
        return viewportStore.load()
    }

    private fun onCopySection(stateKey: String) {
        val section = currentReport?.sections?.firstOrNull { it.stateKey == stateKey } ?: return
        val text = listOf(section).renderSystemInfo()
        appContext.copyTextToClipboard("System info ${section.title}", text)
        val message = appContext.getString(R.string.sysinfo_toast_section_copied, section.title)
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }

    private fun onCopyField(label: String, value: String) {
        val textToCopy = "$label: $value"
        appContext.copyTextToClipboard(label, textToCopy)
        Toast.makeText(appContext, textToCopy, Toast.LENGTH_SHORT).show()
    }

    private fun copyReport(report: SystemInfoReport) =
        appContext.copyTextToClipboard("System info", report.maskedText)

    private fun share(activity: AppCompatActivity, text: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        if (activity.packageManager.queryIntentActivitiesCompat(shareIntent, 0).isEmpty()) {
            currentReport?.let(::copyReport)
            Toast.makeText(activity, R.string.export_logs_no_share_target, Toast.LENGTH_LONG).show()
        } else {
            activity.startActivity(
                Intent.createChooser(
                    shareIntent,
                    activity.getString(R.string.share)
                )
            )
        }
    }

    private suspend fun saveReport(report: SystemInfoReport) {
        val name = "device_info_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.txt"
        try {
            withContext(ioDispatcher) { writeReport(name, report.maskedText) }
            val message = appContext.getString(R.string.s0116_toast_saved_to_downloads, name)
            Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
        } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
            e.rethrowIfCancellation()
            Timber.w(e, "SystemInfoWindowManager: saving the report to Downloads failed")
            Toast.makeText(appContext, R.string.system_info_save_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun writeReport(name: String, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            }
            val resolver = appContext.contentResolver
            val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)) {
                "MediaStore refused the Downloads entry"
            }
            checkNotNull(resolver.openOutputStream(uri)) { "No output stream for $uri" }
                .use { it.write(text.toByteArray()) }
        } else {
            @Suppress("DEPRECATION")
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), name)
                .writeText(text)
        }
    }

    private fun applySpanCount(resources: Resources, report: SystemInfoReport) {
        longestCaptionWordPx = longestCaptionWordPx(resources, report)
        val grid = gridLayoutManager ?: return
        val isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val listWidth = recyclerView?.let(::usableWidthPx)?.takeIf { it > 0 }
            ?: (resources.configuration.screenWidthDp * resources.displayMetrics.density).toInt()
        val minWidth = minCollapsedTileWidthPx(resources, longestCaptionWordPx)
        val spanCount = SystemInfoGridColumns.spanCountFor(listWidth, minWidth, isLandscape)
        if (grid.spanCount != spanCount) grid.spanCount = spanCount
    }

    /**
     * The caption column cannot be a fixed width: the system text scale is non-linear above the default, so
     * a dimension in sp stops tracking the 14 sp caption and words broke mid-word at the largest scale. The
     * longest word of the real titles, measured at the caption's own size and weight, sets the column's floor
     * (carried from FMS_A S5045; [SystemInfoGridColumns.captionFloorPx] takes two thirds of it, DEVINF-0096).
     */
    private fun longestCaptionWordPx(resources: Resources, report: SystemInfoReport): Int {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = resources.getDimension(R.dimen.system_info_group_title_text_size)
            typeface = Typeface.DEFAULT_BOLD
        }
        val longest = report.sections
            .filter { it.fields.isNotEmpty() }
            .flatMap { it.title.split(WHITESPACE) }
            .maxOfOrNull { paint.measureText(it) } ?: 0f
        return ceil(longest).toInt()
    }

    private fun minCollapsedTileWidthPx(resources: Resources, longestWordPx: Int): Int =
        2 * resources.getDimensionPixelSize(R.dimen.margin_tiny) +
            2 * resources.getDimensionPixelSize(R.dimen.system_info_group_padding_horizontal) +
            resources.getDimensionPixelSize(R.dimen.system_info_group_marker_size) +
            resources.getDimensionPixelSize(R.dimen.system_info_group_leading_spacing) +
            resources.getDimensionPixelSize(R.dimen.settings_help_icon_size) +
            resources.getDimensionPixelSize(R.dimen.system_info_group_leading_spacing) +
            resources.getDimensionPixelSize(R.dimen.system_info_group_copy_button_width) +
            SystemInfoGridColumns.captionFloorPx(
                captionMinPx = resources.getDimensionPixelSize(R.dimen.system_info_group_caption_min_width),
                longestWordPx = longestWordPx,
            )

    private companion object {
        val WHITESPACE = Regex("\\s+")
        const val PAGE_SCROLL_FRACTION = 0.75f

        /** DEVINF-0108: the default live interval, counted from the end of one read to the start of the next. */
        const val LIVE_INTERVAL_MS = 2_000L

        /** The fast-changing readings: battery, memory, network and the ambient sensors. */
        val LIVE_GROUPS = setOf(
            SystemInfoGroup.BATTERY,
            SystemInfoGroup.MEMORY,
            SystemInfoGroup.NETWORK,
            SystemInfoGroup.SENSORS,
        )

        /** A manual refresh re-reads every group but the benchmarks, which only the Re-run action repeats. */
        val REFRESH_GROUPS = SystemInfoGroup.entries.toSet() - SystemInfoGroup.BENCHMARKS
    }
}

internal fun normalizeSystemInfoSearch(text: String): String =
    text.filter { it.isLetterOrDigit() }.lowercase(Locale.ROOT)

internal fun matchesSystemInfoSearch(
    text: String,
    trimmedQuery: String,
    normalizedQuery: String = normalizeSystemInfoSearch(trimmedQuery),
): Boolean =
    text.contains(trimmedQuery, ignoreCase = true) ||
        (normalizedQuery.isNotEmpty() && normalizeSystemInfoSearch(text).contains(normalizedQuery))
