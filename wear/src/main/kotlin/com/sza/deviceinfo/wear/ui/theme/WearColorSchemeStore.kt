package com.sza.deviceinfo.wear.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.wear.tiles.TileService
import com.sza.deviceinfo.wear.domain.model.WearColorScheme
import com.sza.deviceinfo.wear.tile.StatusTileService
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Persists the watch's chosen [WearColorScheme] across launches. The state is observable, so
 * selecting a scheme re-composes the watch interface immediately.
 */
@Singleton
class WearColorSchemeStore @Inject constructor(@ApplicationContext private val context: Context) {

    private val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var scheme: WearColorScheme by mutableStateOf(
        WearColorScheme.fromNameOrDefault(storedScheme())
    )
        private set

    fun select(requested: WearColorScheme) {
        scheme = requested
        preferences.edit().putString(KEY_SCHEME, requested.name).apply()
        requestStatusTileRedraw()
    }

    /**
     * The watch caches the Status tile, so without this request it keeps the previous palette until Refresh.
     * Asking the tile host for an update repaints it in the new palette (DEVINF-0228). A failure is logged and
     * never breaks the selection (JVM and Robolectric runs have no tile host).
     */
    private fun requestStatusTileRedraw() {
        runCatching {
            TileService.getUpdater(context).requestUpdate(StatusTileService::class.java)
        }.onFailure { error -> Timber.w(error, "Status tile: update request failed") }
    }

    /** Cycles to the next colour scheme in [WearColorScheme.entries], wrapping back to DEFAULT. */
    fun cycle() = select(WearColorScheme.next(scheme))

    /** A value of another type under the key (tampered or damaged data) reads as no stored name, so DEFAULT. */
    private fun storedScheme(): String? = try {
        preferences.getString(KEY_SCHEME, null)
    } catch (ignored: ClassCastException) {
        null
    }

    private companion object {
        const val PREFS_NAME = "wear_color_scheme"
        const val KEY_SCHEME = "scheme"
    }
}

/** The colour scheme store as seen from composition. Null means no selector is offered. */
val LocalWearColorScheme = staticCompositionLocalOf<WearColorSchemeStore?> { null }
