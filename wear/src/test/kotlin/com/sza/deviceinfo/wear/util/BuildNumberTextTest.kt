package com.sza.deviceinfo.wear.util

import org.junit.Assert.assertEquals
import org.junit.Test

class BuildNumberTextTest {

    @Test
    fun `a stamped version code is written with dots`() {
        assertEquals("26.12.02.22.9", dottedBuildNumber(261202229))
        assertEquals("26.01.09.00.6", dottedBuildNumber(260109006))
    }

    @Test
    fun `a value that is not a stamped code is left as it is`() {
        assertEquals("1", dottedBuildNumber(1))
        assertEquals("1234567890", dottedBuildNumber(1234567890L))
    }
}
