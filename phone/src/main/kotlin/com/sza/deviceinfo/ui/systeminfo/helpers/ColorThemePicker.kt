package com.sza.deviceinfo.ui.systeminfo.helpers

import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sza.deviceinfo.R
import com.sza.deviceinfo.ui.common.ColorThemePrefs

/**
 * Single-choice color theme dialog in the System information overflow menu (DEVINF-0069).
 *
 * Persists the chosen mode, updates AppCompat night mode, and posts [AppCompatActivity.recreate] so both
 * day/night switches and same-night-mode overlay changes (e.g. Dark -> Dark Green) take effect cleanly
 * without double-recreating.
 */
object ColorThemePicker {

    fun show(activity: AppCompatActivity) {
        val current = ColorThemePrefs.getMode(activity)
        val labels = activity.resources.getStringArray(R.array.sysinfo_color_theme_options)
        val checked = ColorThemePrefs.MODES.indexOf(current).coerceAtLeast(0)
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.sysinfo_action_color_theme)
            .setSingleChoiceItems(labels, checked) { dialog, which ->
                dialog.dismiss()
                val chosen = ColorThemePrefs.MODES.getOrElse(which) { ColorThemePrefs.DEFAULT }
                if (chosen != current) {
                    ColorThemePrefs.setMode(activity, chosen)
                    ColorThemePrefs.applyMode(chosen)
                    activity.window.decorView.post {
                        if (!activity.isFinishing && !activity.isDestroyed) {
                            activity.recreate()
                        }
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
