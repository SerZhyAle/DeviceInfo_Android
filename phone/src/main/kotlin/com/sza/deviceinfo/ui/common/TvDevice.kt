package com.sza.deviceinfo.ui.common

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.view.KeyEvent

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
}
