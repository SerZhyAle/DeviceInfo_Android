package com.sza.deviceinfo.wear.tile

import com.sza.deviceinfo.wear.domain.repository.WearThermalState
import com.sza.deviceinfo.wear.util.ByteSizeStyle
import com.sza.deviceinfo.wear.util.ByteSizeUnit
import com.sza.deviceinfo.wear.util.formatByteSize
import java.util.Locale

private const val DECI = 10.0

/** What a slot shows when the watch would not report its reading: one short dash, never a guessed value. */
internal const val TILE_UNAVAILABLE = "-"

private val TILE_SIZE_STYLE = ByteSizeStyle(
    minUnit = ByteSizeUnit.MEGABYTES,
    maxUnit = ByteSizeUnit.GIGABYTES,
    decimals = mapOf(ByteSizeUnit.MEGABYTES to 0, ByteSizeUnit.GIGABYTES to 1)
)

/**
 * The four readings of the status tile (DEVINF-0110), as the platform answered them.
 *
 * Every member is nullable and null means the watch would not answer: the tile prints a dash for that slot and
 * draws the rest, so one refused read never blanks the whole tile. Nothing here is stored or sent anywhere.
 */
internal data class StatusTileReadings(
    val batteryPercent: Int?,
    val batteryTemperatureDeciCelsius: Int?,
    val thermalState: WearThermalState?,
    val availableMemoryBytes: Long?,
    val freeStorageBytes: Long?
)

/** Turns [StatusTileReadings] into the short strings the tile draws; pure, so the JVM suite can pin it. */
internal object StatusTileText {

    /** `87%, 31.2 °C`; one half alone when the other is unavailable, a dash when both are. */
    fun battery(readings: StatusTileReadings): String {
        val level = readings.batteryPercent?.takeIf { it in 0..100 }?.let { "$it%" }
        val temperature = readings.batteryTemperatureDeciCelsius
            ?.let { deci -> String.format(Locale.US, "%.1f \u00B0C", deci / DECI) }
        return listOfNotNull(level, temperature).joinToString(separator = ", ").ifEmpty { TILE_UNAVAILABLE }
    }

    fun memory(readings: StatusTileReadings): String = size(readings.availableMemoryBytes)

    fun storage(readings: StatusTileReadings): String = size(readings.freeStorageBytes)

    /**
     * The thermal row is highlighted from SEVERE up, the same line [HealthInfoContributor] draws for its accent
     * hint, so the tile and the full screen never disagree about when the watch counts as hot.
     */
    fun isThermalElevated(state: WearThermalState?): Boolean =
        state != null && state >= WearThermalState.SEVERE

    private fun size(bytes: Long?): String =
        bytes?.takeIf { it >= 0 }?.let { formatByteSize(it, TILE_SIZE_STYLE) } ?: TILE_UNAVAILABLE
}
