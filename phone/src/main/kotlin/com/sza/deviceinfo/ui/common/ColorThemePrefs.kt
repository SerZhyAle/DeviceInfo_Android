package com.sza.deviceinfo.ui.common

import android.app.Activity
import android.content.Context
import androidx.annotation.StyleRes
import androidx.appcompat.app.AppCompatDelegate
import com.sza.deviceinfo.R
import timber.log.Timber
import java.util.Locale

/**
 * Persisted phone color theme selector ported from FastMediaSorter (`ColorThemePrefs`).
 *
 * `AUTO` (default), `LIGHT`, and `DARK` keep the DEVINF-0058 indigo identity tokens without an overlay;
 * the six tinted presets (`DARK_GREEN`, `DARK_BLUE`, `DARK_RED`, `LIGHT_GREEN`, `LIGHT_BLUE`, `LIGHT_RED`)
 * pin night mode and apply a [ThemeOverlay] before view inflation so the System information and Help screens
 * share the chosen palette.
 */
object ColorThemePrefs {
    private const val FILE_NAME = "color_theme_prefs"
    private const val KEY_COLOR_THEME = "color_theme"
    const val DEFAULT = "AUTO"

    val MODES: List<String> = listOf(
        "AUTO",
        "LIGHT",
        "DARK",
        "DARK_GREEN",
        "DARK_BLUE",
        "DARK_RED",
        "LIGHT_GREEN",
        "LIGHT_BLUE",
        "LIGHT_RED",
    )

    fun normalizeValue(value: String?): String {
        val candidate = value?.trim()?.uppercase(Locale.ROOT) ?: return DEFAULT
        return if (candidate in MODES) candidate else DEFAULT
    }

    fun toNightMode(value: String): Int = when (normalizeValue(value)) {
        "LIGHT", "LIGHT_GREEN", "LIGHT_BLUE", "LIGHT_RED" -> AppCompatDelegate.MODE_NIGHT_NO
        "DARK", "DARK_GREEN", "DARK_BLUE", "DARK_RED" -> AppCompatDelegate.MODE_NIGHT_YES
        else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    }

    @StyleRes
    fun overlayStyleRes(value: String): Int? = when (normalizeValue(value)) {
        "DARK_GREEN" -> R.style.ThemeOverlay_DeviceInfo_DarkGreen
        "DARK_BLUE" -> R.style.ThemeOverlay_DeviceInfo_DarkBlue
        "DARK_RED" -> R.style.ThemeOverlay_DeviceInfo_DarkRed
        "LIGHT_GREEN" -> R.style.ThemeOverlay_DeviceInfo_LightGreen
        "LIGHT_BLUE" -> R.style.ThemeOverlay_DeviceInfo_LightBlue
        "LIGHT_RED" -> R.style.ThemeOverlay_DeviceInfo_LightRed
        else -> null
    }

    fun getMode(context: Context): String = normalizeValue(
        context.applicationContext
            .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .getString(KEY_COLOR_THEME, DEFAULT)
    )

    fun setMode(context: Context, value: String) {
        val normalized = normalizeValue(value)
        context.applicationContext
            .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_COLOR_THEME, normalized)
            .apply()
    }

    fun applyMode(value: String) {
        AppCompatDelegate.setDefaultNightMode(toNightMode(normalizeValue(value)))
    }

    fun applySavedMode(context: Context) {
        val prefs = context.applicationContext.getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)
        val rawValue = prefs.getString(KEY_COLOR_THEME, DEFAULT)
        val value = normalizeValue(rawValue)
        if (rawValue != value) {
            prefs.edit().putString(KEY_COLOR_THEME, value).apply()
        }
        AppCompatDelegate.setDefaultNightMode(toNightMode(value))
        Timber.i("ColorThemePrefs: applied color theme mode=%s", value)
    }

    fun applyThemeOverlay(activity: Activity) {
        val overlayResId = overlayStyleRes(getMode(activity)) ?: return
        activity.theme.applyStyle(overlayResId, true)
    }
}
