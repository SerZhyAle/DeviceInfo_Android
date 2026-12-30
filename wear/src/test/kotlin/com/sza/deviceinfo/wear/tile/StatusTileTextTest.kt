package com.sza.deviceinfo.wear.tile

import com.sza.deviceinfo.wear.domain.repository.WearThermalState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusTileTextTest {

    private val none = StatusTileReadings(
        batteryPercent = null,
        batteryTemperatureDeciCelsius = null,
        thermalState = null,
        availableMemoryBytes = null,
        freeStorageBytes = null
    )

    @Test
    fun `battery shows level and temperature together`() {
        val readings = none.copy(batteryPercent = 87, batteryTemperatureDeciCelsius = 312)
        assertEquals("87%, 31.2 \u00B0C", StatusTileText.battery(readings))
    }

    @Test
    fun `battery shows the half the watch answered`() {
        assertEquals("64%", StatusTileText.battery(none.copy(batteryPercent = 64)))
        assertEquals("28.0 \u00B0C", StatusTileText.battery(none.copy(batteryTemperatureDeciCelsius = 280)))
    }

    @Test
    fun `battery shows a dash when nothing was read or the level is out of range`() {
        assertEquals(TILE_UNAVAILABLE, StatusTileText.battery(none))
        assertEquals(TILE_UNAVAILABLE, StatusTileText.battery(none.copy(batteryPercent = 140)))
    }

    @Test
    fun `memory and storage are sized in megabytes and gigabytes`() {
        val readings = none.copy(
            availableMemoryBytes = 312L * 1024 * 1024,
            freeStorageBytes = (3.5 * 1024 * 1024 * 1024).toLong()
        )
        assertEquals("312 MB", StatusTileText.memory(readings))
        assertEquals("3.5 GB", StatusTileText.storage(readings))
    }

    @Test
    fun `memory and storage show a dash when unavailable`() {
        assertEquals(TILE_UNAVAILABLE, StatusTileText.memory(none))
        assertEquals(TILE_UNAVAILABLE, StatusTileText.storage(none.copy(freeStorageBytes = -1)))
    }

    @Test
    fun `thermal state is elevated from severe up and never when unknown`() {
        assertFalse(StatusTileText.isThermalElevated(null))
        assertFalse(StatusTileText.isThermalElevated(WearThermalState.NONE))
        assertFalse(StatusTileText.isThermalElevated(WearThermalState.MODERATE))
        assertTrue(StatusTileText.isThermalElevated(WearThermalState.SEVERE))
        assertTrue(StatusTileText.isThermalElevated(WearThermalState.SHUTDOWN))
    }
}
