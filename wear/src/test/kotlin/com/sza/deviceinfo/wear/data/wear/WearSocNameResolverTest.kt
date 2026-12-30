package com.sza.deviceinfo.wear.data.wear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class WearSocNameResolverTest {

    private val allProperties = mapOf(
        "ro.hardware.chipname" to "s5e5515",
        "ro.board.platform" to "exynos9110",
    )
    private val cpuInfo = listOf(
        "processor\t: 0",
        "Hardware\t: Qualcomm Technologies, Inc APQ8009W",
    )

    @Test
    fun `chip name property comes first`() {
        val resolved = resolveWearSocFallback(
            property = allProperties::get,
            cpuInfo = { cpuInfo },
        )
        assertEquals("s5e5515", resolved)
    }

    @Test
    fun `cpuinfo hardware line follows chip name and preserves extra colons`() {
        val resolved = resolveWearSocFallback(
            property = { mapOf("ro.hardware.chipname" to "  UNKNOWN  ", "ro.board.platform" to "exynos9110")[it] },
            cpuInfo = { listOf("processor\t: 0", "Hardware\t: Vendor: Chip X") },
        )
        assertEquals("Vendor: Chip X", resolved)
    }

    @Test
    fun `cpuinfo hardware without colon or with unknown value falls through to board platform`() {
        val resolved = resolveWearSocFallback(
            property = { mapOf("ro.board.platform" to "msm8909")[it] },
            cpuInfo = { listOf("Hardware", "Hardware\t: unknown") },
        )
        assertEquals("msm8909", resolved)
    }

    @Test
    fun `board platform is the last resort and returns null when all three are missing`() {
        assertEquals(
            "exynos9110",
            resolveWearSocFallback(
                property = { mapOf("ro.board.platform" to " exynos9110 ")[it] },
                cpuInfo = { emptyList() },
            ),
        )
        assertNull(
            resolveWearSocFallback(
                property = { mapOf("ro.hardware.chipname" to "", "ro.board.platform" to "unknown")[it] },
                cpuInfo = { listOf("processor\t: 0") },
            ),
        )
    }

    @Test
    fun `platform soc model wins without invoking fallback`() {
        var fallbackCalled = false
        val identity = resolveWearSocIdentity(
            socManufacturer = " Samsung ",
            socModel = " Exynos W1000 ",
            fallback = {
                fallbackCalled = true
                "s5e5515"
            },
        )
        assertEquals(WearSocIdentity(manufacturer = "Samsung", model = "Exynos W1000"), identity)
        assertFalse(fallbackCalled)
    }

    @Test
    fun `fallback replaces model and suppresses vendor when platform model is absent`() {
        val identity = resolveWearSocIdentity(
            socManufacturer = "QTI",
            socModel = "unknown",
            fallback = { "SDM429W" },
        )
        assertEquals(WearSocIdentity(manufacturer = null, model = "SDM429W"), identity)
    }

    @Test
    fun `platform manufacturer is preserved when both platform model and fallback are absent`() {
        val identity = resolveWearSocIdentity(
            socManufacturer = "Samsung",
            socModel = "   ",
            fallback = { null },
        )
        assertEquals(WearSocIdentity(manufacturer = "Samsung", model = null), identity)
    }

    @Test
    fun `blank manufacturer and missing fallback return null pair`() {
        val identity = resolveWearSocIdentity(
            socManufacturer = "UNKNOWN",
            socModel = null,
            fallback = { "  " },
        )
        assertEquals(WearSocIdentity(manufacturer = null, model = null), identity)
    }
}
