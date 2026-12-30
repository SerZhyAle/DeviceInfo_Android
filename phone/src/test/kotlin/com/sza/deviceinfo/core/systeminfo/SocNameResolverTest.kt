package com.sza.deviceinfo.core.systeminfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SocNameResolverTest {

    private val allProperties = mapOf("ro.hardware.chipname" to "SDM429", "ro.board.platform" to "msm8937")
    private val cpuInfo = listOf("processor\t: 0", "Hardware\t: Qualcomm Technologies, Inc SDM429")

    private fun resolve(
        manufacturer: String? = "QTI",
        model: String? = null,
        properties: Map<String, String> = allProperties,
        cpu: List<String> = cpuInfo,
        hardware: String? = "qcom",
    ) = resolveSocName(manufacturer, model, hardware, properties::get) { cpu }

    @Test
    fun `platform soc fields win when the model is known`() {
        assertEquals("Qualcomm Snapdragon 888 (SM8350)", resolve(model = "SM8350"))
    }

    @Test
    fun `chip name property comes first without a soc model`() {
        assertEquals("Qualcomm Snapdragon 429 (SDM429)", resolve(model = "unknown"))
    }

    @Test
    fun `cpuinfo hardware line follows the chip name`() {
        assertEquals("Qualcomm Snapdragon 429 (SDM429)", resolve(properties = emptyMap()))
    }

    @Test
    fun `board platform follows cpuinfo`() {
        assertEquals(
            "Qualcomm Snapdragon 430 (msm8937)",
            resolve(properties = mapOf("ro.board.platform" to "msm8937"), cpu = emptyList()),
        )
    }

    @Test
    fun `bare hardware token is the last resort`() {
        assertEquals("qcom", resolve(properties = mapOf("ro.hardware.chipname" to ""), cpu = emptyList()))
        assertNull(resolve(properties = emptyMap(), cpu = emptyList(), hardware = "unknown"))
    }

    @Test
    fun `qualcomm suffix variants and vendor deduplication map accurately`() {
        assertEquals("Qualcomm Snapdragon 888+ (SM8350-AC)", resolve(model = "SM8350-AC"))
        assertEquals("Qualcomm Snapdragon 870 (SM8250-AC)", resolve(model = "SM8250-AC"))
        assertEquals("Qualcomm Snapdragon 865+ (SM8250-AB)", resolve(model = "SM8250-AB"))
        assertEquals("Qualcomm Snapdragon 8 Gen 2 for Galaxy (SM8550-AC)", resolve(model = "SM8550-AC"))
        assertEquals("Qualcomm Snapdragon 625 (MSM8953)", SocMarketingNames.format("Qualcomm Technologies, Inc. MSM8953"))
        assertEquals("Qualcomm QCM6490", resolve(model = "QCM6490"))
    }

    @Test
    fun `exynos mediatek tensor kirin and unisoc codes map without duplicate vendor names`() {
        assertEquals("Samsung Exynos 2200 (s5e9925)", resolve(manufacturer = "Samsung", model = "s5e9925"))
        assertEquals("Samsung Exynos 9820", resolve(manufacturer = "Samsung", model = "EXYNOS9820"))
        assertEquals("MediaTek Dimensity 1200 (MT6893)", resolve(manufacturer = "Mediatek", model = "MT6893"))
        assertEquals(
            "MediaTek Helio P35 / G35 / G37 (MT6765V/CB)",
            resolve(manufacturer = "MediaTek", model = "MT6765V/CB"),
        )
        assertEquals("Google Tensor G2 (GS201)", resolve(manufacturer = "Google", model = "GS201"))
        assertEquals("Google Tensor G3", resolve(manufacturer = "Google", model = "Tensor G3"))
        assertEquals("HiSilicon Kirin 970 (Hi3670)", SocMarketingNames.format("Hi3670"))
        assertEquals("HiSilicon Kirin 990", resolve(manufacturer = "Hisilicon", model = "Kirin 990"))
        assertEquals("Unisoc T606 / T612 / T616 (UMS9230)", SocMarketingNames.format("Spreadtrum UMS9230"))
        assertEquals("Unisoc T606", resolve(manufacturer = "Unisoc", model = "T606"))
        assertEquals("Unisoc SC9863A", SocMarketingNames.format("Spreadtrum SC9863A"))
    }

    @Test
    fun `unknown codes extra non-vendor text and preformatted values pass through unchanged`() {
        assertEquals("QTI SM9999", resolve(model = "SM9999"))
        assertEquals("QTI SM8350-ZZ", resolve(model = "SM8350-ZZ"))
        assertEquals("Samsung Exynos9999", resolve(manufacturer = "Samsung", model = "Exynos9999"))
        assertEquals("MT9999", SocMarketingNames.format("MT9999"))
        assertEquals("Foo T606", SocMarketingNames.format("Foo T606"))
        assertEquals("CustomBoard SM8350", SocMarketingNames.format("CustomBoard SM8350"))
        assertEquals("joan", SocMarketingNames.format("joan"))
        assertEquals(
            "Qualcomm Snapdragon 888 (SM8350)",
            SocMarketingNames.format("Qualcomm Snapdragon 888 (SM8350)"),
        )
    }
}
