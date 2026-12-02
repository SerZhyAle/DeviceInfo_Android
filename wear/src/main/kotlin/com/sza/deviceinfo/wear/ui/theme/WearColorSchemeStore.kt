package com.sza.deviceinfo.wear.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.sza.deviceinfo.wear.domain.model.WearColorScheme
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the watch's chosen [WearColorScheme] across launches. The state is observable, so
 * selecting a scheme re-composes the watch interface immediately.
 */
@Singleton
class WearColorSchemeStore @Inject constructor(@ApplicationContext context: Context) {

    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var scheme: WearColorScheme by mutableStateOf(
        WearColorScheme.fromNameOrDefault(preferences.getString(KEY_SCHEME, null))
    )
        private set

    fun select(requested: WearColorScheme) {
        Timber.d("DEVINF-0082: wear color scheme selected=%s", requested.name)
        scheme = requested
        preferences.edit().putString(KEY_SCHEME, requested.name).apply()
    }

    /** Cycles to the next colour scheme in [WearColorScheme.entries], wrapping back to DEFAULT. */
    fun cycle() = select(WearColorScheme.next(scheme))

    private companion object {
        const val PREFS_NAME = "wear_color_scheme"
        const val KEY_SCHEME = "scheme"
    }
}

/** The colour scheme store as seen from composition. Null means no selector is offered. */
val LocalWearColorScheme = staticCompositionLocalOf<WearColorSchemeStore?> { null }
