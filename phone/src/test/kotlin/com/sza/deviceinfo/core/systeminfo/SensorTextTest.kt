package com.sza.deviceinfo.core.systeminfo

import org.junit.Assert.assertEquals
import org.junit.Test

class SensorTextTest {

    @Test
    fun `name loses underscores and repeated spaces`() {
        assertEquals("gravity Non-wakeup", cleanSensorName("gravity  Non-wakeup"))
        assertEquals("linear acceleration", cleanSensorName(" linear_acceleration "))
        assertEquals("smd Wakeup", cleanSensorName("smd _ Wakeup"))
    }

    @Test
    fun `list line holds cleaned name, vendor and power`() {
        assertEquals(
            "linear acceleration (Some Vendor, 0.15 mA)",
            formatSensorLine("linear_acceleration", "Some  Vendor", 0.15f),
        )
    }
}
