package com.sza.deviceinfo.wear.tile

import androidx.compose.ui.graphics.toArgb
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.sza.deviceinfo.wear.MainActivity
import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.domain.repository.WearThermalState
import com.sza.deviceinfo.wear.ui.theme.WearColorSchemeStore
import com.sza.deviceinfo.wear.ui.theme.paletteFor
import dagger.hilt.android.AndroidEntryPoint
import timber.log.Timber
import javax.inject.Inject

/** The tile has no images, so its resource set is empty under one constant version. */
private const val RESOURCES_VERSION = "1"

/**
 * The Wear OS status tile (DEVINF-0110): battery level and temperature, thermal state, free memory and free
 * storage, with a Refresh button and a tap that opens the full watch screen.
 *
 * Readings are gathered when the system asks for the tile (on swipe-in, after a Refresh tap), never on a timer:
 * the tile sets no freshness interval and the service starts no background work. No permission, no network, no
 * stored data. The palette follows the watch colour scheme chosen in the app ([WearColorSchemeStore]).
 */
@AndroidEntryPoint
class StatusTileService : TileService() {

    @Inject internal lateinit var reader: StatusTileReader
    @Inject lateinit var colorScheme: WearColorSchemeStore

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest
    ): ListenableFuture<TileBuilders.Tile> = CallbackToFutureAdapter.getFuture { completer ->
        runCatching {
            val device = requestParams.deviceConfiguration
            Timber.d("DEVINF-0224: tile shape %d, fontScale %.2f", device.screenShape, device.fontScale)
            val layout = StatusTileLayout.build(
                model = model(reader.read()),
                device = device,
                packageName = packageName,
                activityClassName = MainActivity::class.java.name
            )
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout))
                .build()
        }.onSuccess { tile -> completer.set(tile) }
            .onFailure { error ->
                Timber.w(error, "Status tile: layout failed")
                completer.setException(error)
            }
        "StatusTileService.onTileRequest"
    }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest
    ): ListenableFuture<ResourceBuilders.Resources> = CallbackToFutureAdapter.getFuture { completer ->
        completer.set(ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build())
        "StatusTileService.onTileResourcesRequest"
    }

    private fun model(readings: StatusTileReadings): StatusTileModel {
        val colors = paletteFor(colorScheme.scheme)
        return StatusTileModel(
            title = getString(R.string.tile_status_title),
            rows = listOf(
                StatusTileRow(getString(R.string.tile_status_battery), StatusTileText.battery(readings)),
                StatusTileRow(
                    label = getString(R.string.system_info_health_thermal),
                    value = readings.thermalState?.let(::thermalName) ?: TILE_UNAVAILABLE,
                    elevated = StatusTileText.isThermalElevated(readings.thermalState)
                ),
                StatusTileRow(getString(R.string.tile_status_memory), StatusTileText.memory(readings)),
                StatusTileRow(getString(R.string.tile_status_storage), StatusTileText.storage(readings))
            ),
            refreshLabel = getString(R.string.system_info_refresh),
            palette = StatusTilePalette(
                background = colors.background.toArgb(),
                label = colors.onSurfaceVariant.toArgb(),
                value = colors.onBackground.toArgb(),
                title = colors.primary.toArgb(),
                elevated = colors.error.toArgb(),
                buttonBackground = colors.primary.toArgb(),
                buttonText = colors.onPrimary.toArgb()
            )
        )
    }

    private fun thermalName(state: WearThermalState): String = getString(
        when (state) {
            WearThermalState.NONE -> R.string.system_info_thermal_none
            WearThermalState.LIGHT -> R.string.system_info_thermal_light
            WearThermalState.MODERATE -> R.string.system_info_thermal_moderate
            WearThermalState.SEVERE -> R.string.system_info_thermal_severe
            WearThermalState.CRITICAL -> R.string.system_info_thermal_critical
            WearThermalState.EMERGENCY -> R.string.system_info_thermal_emergency
            WearThermalState.SHUTDOWN -> R.string.system_info_thermal_shutdown
        }
    )
}
