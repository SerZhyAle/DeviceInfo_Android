package com.sza.deviceinfo.ui.common

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.KeyEvent
import android.widget.ScrollView
import androidx.appcompat.widget.Toolbar

/**
 * High-level remote control / hardware key actions shared across phone and Android TV screens (DEVINF-0097,
 * `INPUT-PARITY` 0.9 section 4 TV remote / D-pad column).
 */
enum class RemoteAction {
    OPEN_MENU,
    OPEN_HELP,
    FOCUS_SEARCH,
    PAGE_UP,
    PAGE_DOWN,
}

/**
 * Android TV detection and TV remote key mapping.
 *
 * Pure helpers take primitive inputs so detection and key-routing rules are unit-tested without a device.
 */
object TvDevice {

    /**
     * Returns true when running on Android TV / Google TV / Leanback hardware or when the configuration reports
     * [Configuration.UI_MODE_TYPE_TELEVISION].
     */
    fun isTelevision(uiMode: Int, hasLeanbackFeature: Boolean): Boolean {
        val isTvUiMode = (uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
        return hasLeanbackFeature || isTvUiMode
    }

    fun isTelevision(context: Context): Boolean {
        val uiMode = context.resources.configuration.uiMode
        val hasLeanback = context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        return isTelevision(uiMode = uiMode, hasLeanbackFeature = hasLeanback)
    }

    /**
     * Resolves a remote or keyboard [keyCode] to a [RemoteAction], suppressing held-key repeats for one-shot
     * triggers (`Menu`, `Help`/`Info`/`F1`, `Search`) while allowing repeats for page/channel scrolling.
     */
    fun resolveRemoteAction(keyCode: Int, repeatCount: Int): RemoteAction? = when (keyCode) {
        KeyEvent.KEYCODE_MENU -> if (repeatCount == 0) RemoteAction.OPEN_MENU else null
        KeyEvent.KEYCODE_F1,
        KeyEvent.KEYCODE_HELP,
        KeyEvent.KEYCODE_INFO,
        -> if (repeatCount == 0) RemoteAction.OPEN_HELP else null
        KeyEvent.KEYCODE_SEARCH -> if (repeatCount == 0) RemoteAction.FOCUS_SEARCH else null
        KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_CHANNEL_UP,
        -> RemoteAction.PAGE_UP
        KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_CHANNEL_DOWN,
        -> RemoteAction.PAGE_DOWN
        else -> null
    }

    private const val PAGE_SCROLL_FRACTION = 0.75f

    /**
     * Opens [toolbar]'s overflow menu when no collapsible action view is currently hiding the menu bar
     * (DEVINF-0214). Returns true when an overflow menu open was scheduled, false when there are no visible
     * overflow items or an action view is expanded.
     */
    fun showOverflowMenu(toolbar: Toolbar): Boolean {
        if (toolbar.hasExpandedActionView()) return false
        return toolbar.showOverflowMenu()
    }

    /**
     * Computes one page-scroll step in pixels (75% of [viewportHeightPx], at least 1 px) for TV remote
     * Page/Channel Up/Down keys, or `0` when the viewport has not been measured.
     */
    fun pageScrollStepPx(viewportHeightPx: Int): Int {
        if (viewportHeightPx <= 0) return 0
        return (viewportHeightPx * PAGE_SCROLL_FRACTION).toInt().coerceAtLeast(1)
    }

    /**
     * Scrolls [scrollView] vertically by one page (75% of viewport height) when it can still scroll in that
     * direction. Returns true when a scroll was triggered, false at the scroll boundary or when unmeasured.
     */
    fun scrollPage(scrollView: ScrollView?, up: Boolean): Boolean {
        if (scrollView == null) return false
        val step = pageScrollStepPx(scrollView.height)
        if (step <= 0) return false
        val dy = if (up) -step else step
        if (!scrollView.canScrollVertically(dy)) return false
        scrollView.smoothScrollBy(0, dy)
        return true
    }
}
