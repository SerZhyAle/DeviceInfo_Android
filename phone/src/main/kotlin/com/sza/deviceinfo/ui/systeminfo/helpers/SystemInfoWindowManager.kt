package com.sza.deviceinfo.ui.systeminfo.helpers

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.TextPaint
import android.view.View
import android.view.ViewTreeObserver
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
import com.google.android.material.snackbar.Snackbar
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.clipboard.copyTextToClipboard
import com.sza.deviceinfo.core.clipboard.shouldShowCopyToast
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.core.systeminfo.renderSystemInfo
import com.sza.deviceinfo.core.util.rethrowIfCancellation
import com.sza.deviceinfo.databinding.ActivitySystemInfoBinding
import com.sza.deviceinfo.di.IoDispatcher
import com.sza.deviceinfo.domain.repository.SystemInfoGroupStateRepository
import com.sza.deviceinfo.ui.common.ColorThemePrefs
import com.sza.deviceinfo.ui.common.ReportDocumentSaver
import com.sza.deviceinfo.ui.common.TvDevice
import com.sza.deviceinfo.ui.common.widget.TvOverflowSubmenuController
import com.sza.deviceinfo.ui.common.writeReportToDownloads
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
 * DEVINF-0146 deliberate difference from upstream: secondary overflow actions are grouped into native AppCompat
 * submenus (`Copy & share`, `Tools`, `Appearance`) so the portrait overflow popup stays compact (7 normally visible
 * entries, 8 when notifications are off); [Toolbar.setOnMenuItemClickListener] receives submenu leaf clicks while
 * returning `false` for submenu parent items so AppCompat opens the submenu.
 * DEVINF-0150 deliberate difference from upstream: below Android 10 (API 29), Save opens the system document creator
 * (`ACTION_CREATE_DOCUMENT`) via [ReportDocumentSaver] instead of writing directly to Downloads with
 * `WRITE_EXTERNAL_STORAGE`, so the manifest declares no storage permission.
 * DEVINF-0236 deliberate difference from upstream: persists the viewport when scrolling settles, after a
 * non-search expand/collapse layout, and on pause (skipping until the initial restore is handed off), and
 * measures header/item offsets with `getDecoratedTop` so force-stop after scrolling keeps the latest position
 * without margin drift.
 * DEVINF-0235 deliberate difference from upstream: copying a section narrowed by an active search copies only its
 * matching visible rows (keeping redaction) and confirms with a Snackbar showing `copied of total` counts plus a
 * one-tap `Copy all` action; full-section copies during search also show a Snackbar on API 33+.
 * DEVINF-0257 deliberate difference from upstream: Tools - Save snapshot re-reads [SYSTEM_INFO_REFRESH_GROUPS] through
 * [SystemInfoReportSession.refresh] at save time and updates the screen before persisting, so snapshots capture
 * current device state instead of the initial loaded report.
 * DEVINF-0261 deliberate difference from upstream: mirrors descendant focus inside [SearchView] onto its activated
 * state so the outer 2 dp focus ring renders under Android TV D-pad, KEYCODE_SEARCH, and Ctrl+F navigation.
 * DEVINF-0262 deliberate difference from upstream: on Android TV, nested overflow submenus are opened via
 * [TvOverflowSubmenuController] using a [androidx.core.view.GravityCompat.END] [androidx.appcompat.widget.PopupMenu]
 * anchored to the toolbar overflow button with `actionOverflowMenuStyle`, working around AppCompat
 * `StandardMenuPopup.onSubMenuSelected` dropping `mDropDownGravity` and clipping past the 48 dp TV overscan inset.
 * DEVINF-0217 deliberate difference from upstream: Live updates ([SYSTEM_INFO_LIVE_GROUPS]) includes
 * [SystemInfoGroup.TIME] alongside Battery, Memory, Network, and Sensors so the Time section stays in sync on each
 * live tick.
 * DEVINF-0215 deliberate difference from upstream: [scrollPage] keeps TV/D-pad focus on a visible [RecyclerView] item
 * before scrolling, before detaching a focused recycled item, during scroll movement, and on settle so repeated
 * Page/Channel presses never jump focus onto the toolbar Back arrow.
 */
class SystemInfoWindowManager @Inject constructor(
    private val systemInfoDialogManager: SystemInfoDialogManager,
    private val notificationPermission: NotificationPermissionCoordinator,
    @ApplicationContext private val appContext: Context,
    groupStateRepository: SystemInfoGroupStateRepository,
    private val viewportStore: SystemInfoViewportStore,
    @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
    private val reportSession: SystemInfoReportSession,
) {
    private var currentReport: SystemInfoReport? = null
    private var systemInfoAdapter: SystemInfoAdapter? = null
    private val expansionState = SystemInfoExpansionState(groupStateRepository)
    private val documentSaver = ReportDocumentSaver(
        registryKey = "system_info_report_save",
        cacheFileName = "pending_system_info_save.txt",
        ioDispatcher = ioDispatcher,
    )
    private var currentQuery: String = ""

    private var recyclerView: RecyclerView? = null
    private var searchView: SearchView? = null
    private var pageScrollFocusDirection: Int = 0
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
    private var savedViewportAnchor: SystemInfoViewportAnchor? = null
    private var sawScrollMovement = false
    private var pendingViewportSave = false

    /** Header key to re-focus after expand/collapse reflows the grid under D-pad/keyboard navigation (DEVINF-0097). */
    private var pendingFocusStateKey: String? = null

    /** Places initial focus on the first list item on Android TV once the report renders (DEVINF-0097). */
    private var initialFocusPending = false

    /** Routes nested overflow submenus through a GravityCompat.END PopupMenu on Android TV (DEVINF-0262). */
    private var tvSubmenuController: TvOverflowSubmenuController? = null

    /**
     * Puts the report on screen and then raises the one-time notification explanation. The first read shows the
     * progress spinner. After a recreation the retained report is rendered at once and re-read quietly, without the
     * benchmarks, so values the configuration change altered (display, density) catch up (DEVINF-0171).
     * The saved viewport is also read here, off the main thread, so the first list can restore it without disk I/O.
     */
    fun loadReport(activity: AppCompatActivity, binding: ActivitySystemInfoBinding) {
        val languages = activity.resources.configuration.locales.toLanguageTags()
        activity.lifecycleScope.launch {
            val swipe = binding.systemInfoSwipeRefresh
            val retained = reportSession.retained(languages)
            if (retained == null) {
                swipe.isEnabled = false
                swipe.isRefreshing = true
            }
            savedViewportAnchor = viewportStore.load()
            val report = retained ?: reportSession.load(languages)
            if (activity.isFinishing || activity.isDestroyed) return@launch
            swipe.isRefreshing = false
            swipe.isEnabled = true
            render(binding, report)
            notificationPermission.onScreenShown(activity)
            if (retained != null) refreshGroups(activity, binding, SYSTEM_INFO_REFRESH_GROUPS, showIndicator = false)
        }
    }

    /**
     * Re-reads whether notifications are on, so the menu entry follows a return from the system settings, and
     * resumes the live updates the user switched on (DEVINF-0108).
     */
    fun onResume(activity: AppCompatActivity, binding: ActivitySystemInfoBinding) {
        notificationPermission.refreshMenu(binding)
        if (liveEnabled) startLive(activity, binding)
    }

    /** Live updates never run while the screen is not in the foreground (DEVINF-0108). */
    fun onPause() {
        pageScrollFocusDirection = 0
        stopLive()
        tvSubmenuController?.dismiss()
    }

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
                refreshGroups(activity, binding, SYSTEM_INFO_LIVE_GROUPS, showIndicator = false)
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
        // Before the first report the spinner belongs to loadReport, so a refresh shortcut must not hide it.
        if (currentReport == null) return
        if (refreshing) {
            binding.systemInfoSwipeRefresh.isRefreshing = false
            return
        }
        refreshing = true
        if (showIndicator) binding.systemInfoSwipeRefresh.isRefreshing = true
        try {
            val report = reportSession.refresh(groups)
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
        refreshNow(activity, binding, SYSTEM_INFO_REFRESH_GROUPS)

    /**
     * Re-reads all non-benchmark groups for a snapshot save (DEVINF-0257) without being skipped by an in-flight
     * live refresh, updates the visible report if the screen is still alive, and returns the fresh report.
     */
    private suspend fun refreshForSnapshot(
        activity: AppCompatActivity,
        binding: ActivitySystemInfoBinding,
    ): SystemInfoReport {
        val fresh = reportSession.refresh(SYSTEM_INFO_REFRESH_GROUPS)
        if (!activity.isFinishing && !activity.isDestroyed) render(binding, fresh)
        return fresh
    }

    fun bind(activity: AppCompatActivity, binding: ActivitySystemInfoBinding) {
        notificationPermission.bind(activity, binding)
        documentSaver.bind(activity)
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
        tvSubmenuController = if (isTv) {
            TvOverflowSubmenuController.attach(
                toolbar = binding.systemInfoToolbar,
                onLeafAction = { itemId -> onAction(activity, binding, itemId) },
            )
        } else {
            null
        }
        TooltipCompat.setTooltipText(binding.systemInfoSearchView, activity.getString(R.string.sysinfo_search_shortcut_tooltip))
        searchView = binding.systemInfoSearchView
        bindSearchViewFocusRing(binding.systemInfoSearchView)

        systemInfoAdapter = SystemInfoAdapter(
            onToggleSection = { stateKey -> onToggleSection(binding, stateKey) },
            onCopySection = { stateKey -> onCopySection(activity, binding, stateKey) },
            onCopyField = { label, value -> onCopyField(activity, label, value) },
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
        }.apply {
            isSpanIndexCacheEnabled = true
            isSpanGroupIndexCacheEnabled = true
        }
        var lastLayoutWidth = -1
        var lastLayoutWordPx = -1
        list.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            var spanChanged = false
            val width = usableWidthPx(list)
            if (width > 0 && (width != lastLayoutWidth || longestCaptionWordPx != lastLayoutWordPx)) {
                lastLayoutWidth = width
                lastLayoutWordPx = longestCaptionWordPx
                val minWidth = minCollapsedTileWidthPx(resources, longestCaptionWordPx)
                val count = SystemInfoGridColumns.spanCountFor(width, minWidth, isLandscape)
                if (manager.spanCount != count) {
                    manager.spanCount = count
                    manager.spanSizeLookup.invalidateSpanIndexCache()
                    manager.spanSizeLookup.invalidateSpanGroupIndexCache()
                    spanChanged = true
                }
            }
            if (pendingViewportSave && !spanChanged) {
                pendingViewportSave = false
                saveViewport()
            }
        }
        list.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) = Unit

            override fun onChildViewDetachedFromWindow(view: View) {
                // Runs synchronously before ViewGroup.removeViewInternal clears focus to the toolbar Back arrow.
                if (pageScrollFocusDirection != 0 && view.hasFocus()) {
                    SystemInfoPageScrollFocus.focusVisibleItem(
                        list = list,
                        preferBottom = pageScrollFocusDirection > 0,
                        requireCompletelyVisible = false,
                        excludeItemView = view,
                    )
                }
            }
        })
        list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (pageScrollFocusDirection == 0 || dy == 0) return
                if (searchView?.hasFocus() == true) {
                    pageScrollFocusDirection = 0
                    return
                }
                keepPageScrollFocusInList(recyclerView, pageScrollFocusDirection, isSettled = false)
            }

            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                when (newState) {
                    RecyclerView.SCROLL_STATE_DRAGGING -> {
                        sawScrollMovement = true
                        pageScrollFocusDirection = 0
                    }
                    RecyclerView.SCROLL_STATE_SETTLING -> sawScrollMovement = true
                    RecyclerView.SCROLL_STATE_IDLE -> {
                        if (pageScrollFocusDirection != 0) {
                            val direction = pageScrollFocusDirection
                            pageScrollFocusDirection = 0
                            if (searchView?.hasFocus() != true) {
                                keepPageScrollFocusInList(recyclerView, direction, isSettled = true)
                            }
                        }
                        if (sawScrollMovement) {
                            sawScrollMovement = false
                            saveViewport()
                        }
                    }
                }
            }
        })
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

    /**
     * Mirrors focus of any [SearchView] descendant (such as `search_src_text` or `search_close_btn`) onto the
     * container's activated state so `@drawable/focus_button_background` draws the outer 2 dp focus ring (DEVINF-0261).
     */
    private fun bindSearchViewFocusRing(searchView: SearchView) {
        val syncFromCurrentFocus = {
            val focused = searchView.hasFocus()
            if (searchView.isActivated != focused) {
                searchView.isActivated = focused
            }
        }
        searchView.setOnQueryTextFocusChangeListener { _, hasFocus ->
            val focused = hasFocus || searchView.hasFocus()
            if (searchView.isActivated != focused) {
                searchView.isActivated = focused
            }
        }
        val globalFocusListener = ViewTreeObserver.OnGlobalFocusChangeListener { _, newFocus ->
            val focused = isViewDescendantOrSelf(searchView, newFocus)
            if (searchView.isActivated != focused) {
                searchView.isActivated = focused
            }
        }
        searchView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                v.viewTreeObserver.addOnGlobalFocusChangeListener(globalFocusListener)
                syncFromCurrentFocus()
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (v.viewTreeObserver.isAlive) {
                    v.viewTreeObserver.removeOnGlobalFocusChangeListener(globalFocusListener)
                }
            }
        })
        if (searchView.isAttachedToWindow) {
            searchView.viewTreeObserver.addOnGlobalFocusChangeListener(globalFocusListener)
            syncFromCurrentFocus()
        }
    }

    private fun onAction(activity: AppCompatActivity, binding: ActivitySystemInfoBinding, itemId: Int): Boolean {
        pageScrollFocusDirection = 0
        val report = currentReport
        when (itemId) {
            R.id.action_system_info_refresh -> refreshReport(activity, binding)
            R.id.action_system_info_live -> setLive(activity, binding, !liveEnabled)
            R.id.action_system_info_rerun_benchmarks -> refreshNow(activity, binding, setOf(SystemInfoGroup.BENCHMARKS))
            R.id.action_system_info_copy -> report?.let { copyReport(activity, it) }
            R.id.action_system_info_copy_full ->
                report?.takeIf { it.hasSensitive }?.let {
                    systemInfoDialogManager.confirmAndCopyFullReport(activity, it.fullText)
                }
            R.id.action_system_info_save -> report?.let { activity.lifecycleScope.launch { saveReport(activity, it) } }
            R.id.action_system_info_share -> report?.let { share(activity, it.maskedText) }
            R.id.action_system_info_expand_collapse -> toggleExpandCollapseAll(binding)
            R.id.action_system_info_notifications -> notificationPermission.onMenuAction(activity)
            R.id.action_system_info_interface_size -> InterfaceScalePicker.show(activity)
            R.id.action_system_info_color_theme -> ColorThemePicker.show(activity)
            R.id.action_system_info_save_snapshot ->
                report?.let {
                    com.sza.deviceinfo.ui.snapshots.SnapshotSaver.show(activity) {
                        refreshForSnapshot(activity, binding)
                    }
                }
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
            else -> return tvSubmenuController?.openSubmenu(itemId) == true
        }
        return true
    }

    fun render(binding: ActivitySystemInfoBinding, report: SystemInfoReport) {
        currentReport = report
        applySpanCount(binding.root.resources, report)
        val tvSubmenus = tvSubmenuController
        if (tvSubmenus != null) {
            tvSubmenus.setItemVisible(R.id.action_system_info_copy_full, report.hasSensitive)
        } else {
            binding.systemInfoToolbar.menu.findItem(R.id.action_system_info_copy_full)?.isVisible = report.hasSensitive
        }
        updateExpandCollapseIcon(binding)
        filterAndSubmit(currentQuery)
    }

    private fun toggleExpandCollapseAll(binding: ActivitySystemInfoBinding) {
        val sections = nonEmptySections() ?: return
        expansionState.setAll(sections, expanded = !expansionState.allExpanded(sections))
        searchCollapsed.clear()
        updateExpandCollapseIcon(binding)
        filterAndSubmit(currentQuery, persistViewport = !currentQuery.isSearching())
    }

    /**
     * Activating a header opens or closes its group. While a search is showing the groups that hold matches are
     * open, so the activation only closes or reopens that group for this search and leaves the remembered state
     * alone. Either way the activated header stays the viewport anchor.
     */
    /**
     * Scrolls the report list by one page (75% of viewport height) for TV remote Channel/Page Up/Down keys
     * (DEVINF-0097) while keeping D-pad focus on a visible list item so recycling never jumps focus to the
     * toolbar Back arrow (DEVINF-0215).
     */
    fun scrollPage(up: Boolean): Boolean {
        val list = recyclerView ?: return false
        val step = TvDevice.pageScrollStepPx(list.height)
        if (step <= 0) return false
        val dy = if (up) -step else step
        val listFocused = list.findFocus() != null || pageScrollFocusDirection != 0
        if (!list.canScrollVertically(dy)) {
            pageScrollFocusDirection = 0
            if (listFocused) {
                val currentItemView = list.findFocus()?.let { list.findContainingItemView(it) }
                return SystemInfoPageScrollFocus.focusVisibleItem(
                    list = list,
                    preferBottom = !up,
                    requireCompletelyVisible = false,
                    onlyIfDifferentFromItemView = currentItemView,
                )
            }
            return false
        }
        if (listFocused) {
            pageScrollFocusDirection = if (up) -1 else 1
            SystemInfoPageScrollFocus.focusVisibleItem(
                list = list,
                preferBottom = !up,
                requireCompletelyVisible = true,
            )
        }
        list.smoothScrollBy(0, dy)
        return true
    }

    private fun keepPageScrollFocusInList(list: RecyclerView, direction: Int, isSettled: Boolean) {
        val manager = list.layoutManager ?: return
        val focused = list.findFocus()
        val viewportTop = list.paddingTop
        val viewportBottom = (list.height - list.paddingBottom).coerceAtLeast(viewportTop)
        if (focused != null && focused !== list) {
            val itemView = list.findContainingItemView(focused)
            if (
                itemView != null &&
                SystemInfoPageScrollFocus.isCompletelyVisible(
                    manager.getDecoratedTop(itemView),
                    manager.getDecoratedBottom(itemView),
                    viewportTop,
                    viewportBottom,
                )
            ) {
                return
            }
            if (!isSettled) {
                // Mid-scroll, move focus only to a completely visible item so requestChildRectangleOnScreen cannot cancel smoothScrollBy.
                SystemInfoPageScrollFocus.focusVisibleItem(
                    list = list,
                    preferBottom = direction > 0,
                    requireCompletelyVisible = true,
                )
                return
            }
        }
        val preferBottom = if (isSettled) direction < 0 else direction > 0
        SystemInfoPageScrollFocus.focusVisibleItem(
            list = list,
            preferBottom = preferBottom,
            requireCompletelyVisible = false,
        )
    }

    private fun onToggleSection(binding: ActivitySystemInfoBinding, stateKey: String) {
        pageScrollFocusDirection = 0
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
        filterAndSubmit(currentQuery, anchor, persistViewport = !currentQuery.isSearching())
    }

    private fun String.isSearching(): Boolean = trim().isNotEmpty()

    private fun usableWidthPx(list: RecyclerView): Int = list.width - list.paddingLeft - list.paddingRight

    /** Where the activated header sits now, so it can be put back at the same height after the list reflows. */
    private fun captureHeaderAnchor(stateKey: String): SystemInfoViewportAnchor? {
        val list = recyclerView ?: return null
        val manager = list.layoutManager ?: return null
        val position = systemInfoAdapter?.currentList
            ?.indexOfFirst { it is SystemInfoListItem.SectionHeader && it.stateKey == stateKey }
            ?: return null
        if (position < 0) return null
        val view = manager.findViewByPosition(position) ?: return null
        return SystemInfoViewportAnchor("h:$stateKey", manager.getDecoratedTop(view) - list.paddingTop)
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
     * Remembers the first visible item and its decorated offset (COLLAPSIBLE-GROUP 1.2 section 4 rule 7).
     * Saved when scrolling settles, after a non-search toggle layout, and on pause; skipped while the initial
     * restore is still pending or while a search is showing.
     */
    fun saveViewport() {
        val list = recyclerView ?: return
        val manager = gridLayoutManager ?: return
        if (viewportPending || currentQuery.isSearching()) return
        val position = manager.findFirstVisibleItemPosition()
        if (position == RecyclerView.NO_POSITION) return
        val key = systemInfoAdapter?.currentList?.getOrNull(position)?.anchorKey() ?: return
        val view = manager.findViewByPosition(position) ?: return
        viewportStore.save(SystemInfoViewportAnchor(key, manager.getDecoratedTop(view) - list.paddingTop))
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

    private fun filterAndSubmit(
        query: String,
        anchor: SystemInfoViewportAnchor? = null,
        persistViewport: Boolean = false,
    ) {
        val report = currentReport ?: return
        val items = mutableListOf<SystemInfoListItem>()
        val trimmedQuery = query.trim()
        val isSearch = trimmedQuery.isNotEmpty()
        if (isSearch) {
            pageScrollFocusDirection = 0
        }
        if (trimmedQuery != searchedText) {
            searchedText = trimmedQuery
            searchCollapsed.clear()
        }

        val normalizedQuery = normalizeSystemInfoSearch(trimmedQuery)
        val socLabel = if (isSearch) (recyclerView?.context ?: appContext).getString(R.string.sysinfo_field_soc) else ""
        report.sections.filter { it.fields.isNotEmpty() }.forEach { section ->
            val matchingFields = matchingSectionFields(section, trimmedQuery, socLabel)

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
                        summaryRes = if (isExpanded) null else collapsedGroupSummaryRes(section.group),
                        isFiltered = isSearch && matchingFields.size < section.fields.size,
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
            if (persistViewport && !isSearch && !viewportPending) {
                pendingViewportSave = true
            }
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
        return savedViewportAnchor.also { savedViewportAnchor = null }
    }

    private fun onCopySection(
        activity: AppCompatActivity,
        binding: ActivitySystemInfoBinding,
        stateKey: String,
    ) {
        val section = currentReport?.sections?.firstOrNull { it.stateKey == stateKey } ?: return
        val copied = sectionForCopy(
            section = section,
            query = currentQuery,
            socLabel = activity.getString(R.string.sysinfo_field_soc),
        ) ?: return
        if (copied.isFiltered) {
            val text = listOf(copied.section).renderSystemInfo()
            val label = "System info ${copied.section.title} (${copied.copiedCount}/${copied.totalCount})"
            activity.copyTextToClipboard(label, text, showToast = false)
            if (!activity.isFinishing && !activity.isDestroyed) {
                val message = activity.getString(
                    R.string.sysinfo_toast_section_matching_copied,
                    copied.section.title,
                    copied.copiedCount,
                    copied.totalCount,
                )
                Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
                    .setAction(R.string.sysinfo_action_copy_full_section) {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            copyFullSection(activity, binding, section, showSnackbarOnModernApi = true)
                        }
                    }
                    .show()
            }
        } else {
            copyFullSection(activity, binding, section, showSnackbarOnModernApi = currentQuery.isSearching())
        }
    }

    private fun copyFullSection(
        activity: AppCompatActivity,
        binding: ActivitySystemInfoBinding,
        section: SystemInfoSection,
        showSnackbarOnModernApi: Boolean,
    ) {
        val text = listOf(section).renderSystemInfo()
        val message = activity.getString(R.string.sysinfo_toast_section_copied, section.title)
        if (showSnackbarOnModernApi && !shouldShowCopyToast()) {
            activity.copyTextToClipboard("System info ${section.title}", text, showToast = false)
            if (!activity.isFinishing && !activity.isDestroyed) {
                Snackbar.make(binding.root, message, Snackbar.LENGTH_SHORT).show()
            }
        } else {
            activity.copyTextToClipboard("System info ${section.title}", text, toastMessage = message)
        }
    }

    private fun onCopyField(activity: AppCompatActivity, label: String, value: String) {
        val textToCopy = "$label: $value"
        activity.copyTextToClipboard(label, textToCopy, toastMessage = textToCopy)
    }

    private fun copyReport(activity: AppCompatActivity, report: SystemInfoReport) =
        activity.copyTextToClipboard("System info", report.maskedText)

    private fun share(activity: AppCompatActivity, text: String) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        if (activity.packageManager.queryIntentActivitiesCompat(shareIntent, 0).isEmpty()) {
            currentReport?.let { copyReport(activity, it) }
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

    private suspend fun saveReport(activity: AppCompatActivity, report: SystemInfoReport) {
        val name = "device_info_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.txt"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                withContext(ioDispatcher) { writeReportToDownloads(appContext.contentResolver, name, report.maskedText) }
                if (!activity.isFinishing && !activity.isDestroyed) {
                    val message = activity.getString(R.string.s0116_toast_saved_to_downloads, name)
                    Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
                }
            } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                e.rethrowIfCancellation()
                Timber.w(e, "SystemInfoWindowManager: saving the report to Downloads failed")
                if (!activity.isFinishing && !activity.isDestroyed) {
                    Toast.makeText(activity, R.string.system_info_save_failed, Toast.LENGTH_LONG).show()
                }
            }
        } else {
            documentSaver.launch(name, report.maskedText)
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
        if (grid.spanCount != spanCount) {
            grid.spanCount = spanCount
            grid.spanSizeLookup.invalidateSpanIndexCache()
            grid.spanSizeLookup.invalidateSpanGroupIndexCache()
        }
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
                isLandscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE,
            )

    private companion object {
        val WHITESPACE = Regex("\\s+")

        /** DEVINF-0108: the default live interval, counted from the end of one read to the start of the next. */
        const val LIVE_INTERVAL_MS = 2_000L
    }
}

/**
 * The fast-changing readings refreshed on each live tick: battery, memory, network, ambient sensors,
 * and time (DEVINF-0108, DEVINF-0217).
 */
internal val SYSTEM_INFO_LIVE_GROUPS: Set<SystemInfoGroup> = setOf(
    SystemInfoGroup.BATTERY,
    SystemInfoGroup.MEMORY,
    SystemInfoGroup.NETWORK,
    SystemInfoGroup.SENSORS,
    SystemInfoGroup.TIME,
)

/** A manual refresh and snapshot save re-read every group except the benchmarks, which only the Re-run action repeats. */
internal val SYSTEM_INFO_REFRESH_GROUPS: Set<SystemInfoGroup> =
    SystemInfoGroup.entries.toSet() - SystemInfoGroup.BENCHMARKS

internal fun collapsedGroupSummaryRes(group: SystemInfoGroup?): Int? = when (group) {
    SystemInfoGroup.HARDWARE -> R.string.sysinfo_field_soc
    SystemInfoGroup.MEMORY -> R.string.sysinfo_section_memory_summary
    else -> null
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

private val SOC_SEARCH_ALIASES: List<String> = listOf(
    "soc",
    "cpu",
    "processor",
    "chipset",
    "chip",
    "процессор",
    "процесор",
    "цпу",
    "цп",
    "prozessor",
    "procesador",
    "processeur",
    "processore",
    "processador",
    "معالج",
    "المعالج",
    "处理器",
    "芯片",
    "प्रोसेसर",
    "প্রসেসর",
    "پروسیسر",
)

private fun isSocFieldLabel(label: String, socLabel: String): Boolean =
    label.equals("SoC", ignoreCase = true) ||
        (socLabel.isNotEmpty() && label.equals(socLabel, ignoreCase = true))

internal fun matchesSystemInfoField(
    label: String,
    value: String,
    trimmedQuery: String,
    normalizedQuery: String = normalizeSystemInfoSearch(trimmedQuery),
    socLabel: String = "SoC",
): Boolean {
    if (
        matchesSystemInfoSearch(label, trimmedQuery, normalizedQuery) ||
        matchesSystemInfoSearch(value, trimmedQuery, normalizedQuery)
    ) {
        return true
    }
    if (
        normalizedQuery.isNotEmpty() &&
        matchesSystemInfoSearch("$label: $value", trimmedQuery, normalizedQuery)
    ) {
        return true
    }
    return normalizedQuery.length >= 2 &&
        isSocFieldLabel(label, socLabel) &&
        SOC_SEARCH_ALIASES.any { alias -> alias.startsWith(normalizedQuery) }
}

internal data class FilteredSectionCopy(
    val section: SystemInfoSection,
    val totalCount: Int,
) {
    val copiedCount: Int get() = section.fields.size
    val isFiltered: Boolean get() = copiedCount < totalCount
}

internal fun matchingSectionFields(
    section: SystemInfoSection,
    query: String,
    socLabel: String,
): List<Pair<String, String>> {
    val trimmedQuery = query.trim()
    if (trimmedQuery.isEmpty()) return section.fields
    val normalizedQuery = normalizeSystemInfoSearch(trimmedQuery)
    if (matchesSystemInfoSearch(section.title, trimmedQuery, normalizedQuery)) {
        return section.fields
    }
    return section.fields.filter { (label, value) ->
        matchesSystemInfoField(
            label = label,
            value = value,
            trimmedQuery = trimmedQuery,
            normalizedQuery = normalizedQuery,
            socLabel = socLabel,
        )
    }
}

internal fun sectionForCopy(
    section: SystemInfoSection,
    query: String,
    socLabel: String,
): FilteredSectionCopy? {
    val fields = matchingSectionFields(section, query, socLabel)
    if (fields.isEmpty()) return null
    return FilteredSectionCopy(
        section = if (fields.size == section.fields.size) section else section.copy(fields = fields),
        totalCount = section.fields.size,
    )
}

private const val MAX_FOCUS_ANCESTOR_DEPTH = 64

internal fun <T : Any> isDescendantOrSelf(
    ancestor: T,
    target: T?,
    parentOf: (T) -> T?,
): Boolean {
    var current: T? = target
    var steps = 0
    while (current != null && steps < MAX_FOCUS_ANCESTOR_DEPTH) {
        if (current === ancestor) return true
        current = parentOf(current)
        steps++
    }
    return false
}

internal fun isViewDescendantOrSelf(ancestor: View, target: View?): Boolean =
    isDescendantOrSelf(ancestor, target) { it.parent as? View }
