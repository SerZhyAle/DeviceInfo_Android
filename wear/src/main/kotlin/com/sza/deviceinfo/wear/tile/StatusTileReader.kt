package com.sza.deviceinfo.wear.tile

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import com.sza.deviceinfo.wear.domain.repository.WearHealthDataSource
import com.sza.deviceinfo.wear.domain.repository.WearSystemInfoDataSource
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import javax.inject.Inject

/** A battery extra the platform did not put in the intent; see `AndroidWearHealthDataSource` for the reasoning. */
private const val EXTRA_ABSENT = Int.MIN_VALUE

/**
 * Gathers the tile's readings on demand, once per tile request (DEVINF-0110): no polling, no caching, no storage.
 *
 * Temperature, thermal state and memory reuse the data sources the full screen reads, so the two surfaces cannot
 * disagree on what a figure means. The level and the free space of the data volume are the only reads of its own;
 * each is wrapped and degrades to null.
 */
internal class StatusTileReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val health: WearHealthDataSource,
    private val system: WearSystemInfoDataSource
) {

    fun read(): StatusTileReadings = StatusTileReadings(
        batteryPercent = batteryPercent(),
        batteryTemperatureDeciCelsius = health.batteryTemperatureDeciCelsius,
        thermalState = health.thermalState,
        availableMemoryBytes = system.availableMemoryBytes,
        freeStorageBytes = freeStorageBytes()
    )

    private fun batteryPercent(): Int? = runCatching {
        val status: Intent? = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = status?.getIntExtra(BatteryManager.EXTRA_LEVEL, EXTRA_ABSENT) ?: EXTRA_ABSENT
        val scale = status?.getIntExtra(BatteryManager.EXTRA_SCALE, EXTRA_ABSENT) ?: EXTRA_ABSENT
        if (level < 0 || scale <= 0) null else level * PERCENT / scale
    }.onFailure { error -> Timber.w(error, "Status tile: battery level unavailable") }.getOrNull()

    private fun freeStorageBytes(): Long? = runCatching {
        StatFs(Environment.getDataDirectory().path).availableBytes
    }.onFailure { error -> Timber.w(error, "Status tile: free storage unavailable") }.getOrNull()

    private companion object {
        const val PERCENT = 100
    }
}
