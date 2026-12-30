package com.sza.deviceinfo.core.systeminfo

import java.util.Locale

/**
 * DeviceInfo addition (DEVINF-0158): deterministic, offline lookup mapping common Android SoC part
 * numbers to human-readable marketing names while keeping the raw chip code visible and avoiding
 * repeated vendor names. Unknown codes and strings with extra non-vendor text pass through intact.
 */
internal object SocMarketingNames {

    private val KNOWN_CHIPS: Map<String, String> = mapOf(
        // Qualcomm Snapdragon 8-series
        "SM8750" to "Qualcomm Snapdragon 8 Elite",
        "SM8650" to "Qualcomm Snapdragon 8 Gen 3",
        "SM8650-AB" to "Qualcomm Snapdragon 8 Gen 3",
        "SM8650-AC" to "Qualcomm Snapdragon 8 Gen 3 for Galaxy",
        "SM8550" to "Qualcomm Snapdragon 8 Gen 2",
        "SM8550-AB" to "Qualcomm Snapdragon 8 Gen 2",
        "SM8550-AC" to "Qualcomm Snapdragon 8 Gen 2 for Galaxy",
        "SM8475" to "Qualcomm Snapdragon 8+ Gen 1",
        "SM8450" to "Qualcomm Snapdragon 8 Gen 1",
        "SM8350" to "Qualcomm Snapdragon 888",
        "SM8350-AB" to "Qualcomm Snapdragon 888",
        "SM8350-AC" to "Qualcomm Snapdragon 888+",
        "SM8250" to "Qualcomm Snapdragon 865",
        "SM8250-AB" to "Qualcomm Snapdragon 865+",
        "SM8250-AC" to "Qualcomm Snapdragon 870",
        "SM8150" to "Qualcomm Snapdragon 855",
        "SM8150-AC" to "Qualcomm Snapdragon 855+",
        "SDM845" to "Qualcomm Snapdragon 845",
        "MSM8998" to "Qualcomm Snapdragon 835",
        "MSM8996" to "Qualcomm Snapdragon 820 / 821",
        "MSM8974" to "Qualcomm Snapdragon 800 / 801",
        // Qualcomm Snapdragon 7-series
        "SM7675" to "Qualcomm Snapdragon 7+ Gen 3",
        "SM7550" to "Qualcomm Snapdragon 7 Gen 3",
        "SM7475" to "Qualcomm Snapdragon 7+ Gen 2",
        "SM7450" to "Qualcomm Snapdragon 7 Gen 1",
        "SM7435" to "Qualcomm Snapdragon 7s Gen 2",
        "SM7325" to "Qualcomm Snapdragon 778G / 778G+ / 782G",
        "SM7250" to "Qualcomm Snapdragon 765 / 765G / 768G",
        "SM7225" to "Qualcomm Snapdragon 750G",
        "SM7150" to "Qualcomm Snapdragon 730 / 730G / 732G",
        "SM7125" to "Qualcomm Snapdragon 720G",
        "SDM710" to "Qualcomm Snapdragon 710",
        // Qualcomm Snapdragon 6-series
        "SM6450" to "Qualcomm Snapdragon 6 Gen 1",
        "SM6375" to "Qualcomm Snapdragon 695 / 6s Gen 3",
        "SM6350" to "Qualcomm Snapdragon 690",
        "SM6225" to "Qualcomm Snapdragon 680 / 685",
        "SM6125" to "Qualcomm Snapdragon 665",
        "SM6115" to "Qualcomm Snapdragon 662",
        "SDM670" to "Qualcomm Snapdragon 670",
        "SDM660" to "Qualcomm Snapdragon 660",
        "SDM636" to "Qualcomm Snapdragon 636",
        "SDM632" to "Qualcomm Snapdragon 632",
        "MSM8953" to "Qualcomm Snapdragon 625",
        // Qualcomm Snapdragon 4-series and QCM platforms
        "SM4450" to "Qualcomm Snapdragon 4 Gen 2",
        "SM4350" to "Qualcomm Snapdragon 480 / 480+",
        "SM4250" to "Qualcomm Snapdragon 460",
        "SDM450" to "Qualcomm Snapdragon 450",
        "SDM439" to "Qualcomm Snapdragon 439",
        "SDM429" to "Qualcomm Snapdragon 429",
        "MSM8940" to "Qualcomm Snapdragon 435",
        "MSM8937" to "Qualcomm Snapdragon 430",
        "MSM8917" to "Qualcomm Snapdragon 425",
        "QCM6490" to "Qualcomm QCM6490",
        "QCM4290" to "Qualcomm QCM4290",
        "QCM2290" to "Qualcomm QCM2290",
        // Samsung Exynos (S5E part numbers and Exynos names)
        "S5E9955" to "Samsung Exynos 2500",
        "S5E9945" to "Samsung Exynos 2400",
        "S5E9925" to "Samsung Exynos 2200",
        "S5E9840" to "Samsung Exynos 2100",
        "S5E9830" to "Samsung Exynos 990",
        "S5E9825" to "Samsung Exynos 9825",
        "S5E9820" to "Samsung Exynos 9820",
        "S5E9810" to "Samsung Exynos 9810",
        "S5E8855" to "Samsung Exynos 1580",
        "S5E8845" to "Samsung Exynos 1480",
        "S5E8835" to "Samsung Exynos 1380",
        "S5E8825" to "Samsung Exynos 1280",
        "S5E8535" to "Samsung Exynos 1330",
        "S5E3830" to "Samsung Exynos 850",
        "S5E7904" to "Samsung Exynos 7904",
        "S5E7885" to "Samsung Exynos 7885",
        "EXYNOS2500" to "Samsung Exynos 2500",
        "EXYNOS2400" to "Samsung Exynos 2400",
        "EXYNOS2400E" to "Samsung Exynos 2400e",
        "EXYNOS2200" to "Samsung Exynos 2200",
        "EXYNOS2100" to "Samsung Exynos 2100",
        "EXYNOS990" to "Samsung Exynos 990",
        "EXYNOS9825" to "Samsung Exynos 9825",
        "EXYNOS9820" to "Samsung Exynos 9820",
        "EXYNOS9810" to "Samsung Exynos 9810",
        "EXYNOS1580" to "Samsung Exynos 1580",
        "EXYNOS1480" to "Samsung Exynos 1480",
        "EXYNOS1380" to "Samsung Exynos 1380",
        "EXYNOS1330" to "Samsung Exynos 1330",
        "EXYNOS1280" to "Samsung Exynos 1280",
        "EXYNOS850" to "Samsung Exynos 850",
        "EXYNOS7904" to "Samsung Exynos 7904",
        "EXYNOS7885" to "Samsung Exynos 7885",
        // MediaTek Dimensity
        "MT6991" to "MediaTek Dimensity 9400",
        "MT6989" to "MediaTek Dimensity 9300",
        "MT6985" to "MediaTek Dimensity 9200",
        "MT6983" to "MediaTek Dimensity 9000 / 9000+",
        "MT6897" to "MediaTek Dimensity 8300 / 8350",
        "MT6896" to "MediaTek Dimensity 8200",
        "MT6895" to "MediaTek Dimensity 8000 / 8100",
        "MT6893" to "MediaTek Dimensity 1200",
        "MT6891" to "MediaTek Dimensity 1100",
        "MT6886" to "MediaTek Dimensity 7200",
        "MT6885" to "MediaTek Dimensity 1000+",
        "MT6878" to "MediaTek Dimensity 7300",
        "MT6877" to "MediaTek Dimensity 900 / 920 / 1080",
        "MT6873" to "MediaTek Dimensity 800 / 820",
        "MT6853" to "MediaTek Dimensity 720 / 800U",
        "MT6835" to "MediaTek Dimensity 6300",
        "MT6833" to "MediaTek Dimensity 700 / 6020",
        // MediaTek Helio
        "MT6789" to "MediaTek Helio G99",
        "MT6785" to "MediaTek Helio G90 / G95",
        "MT6781" to "MediaTek Helio G96",
        "MT6769" to "MediaTek Helio G80 / G85 / G88",
        "MT6768" to "MediaTek Helio P65 / G80",
        "MT6765" to "MediaTek Helio P35 / G35 / G37",
        "MT6762" to "MediaTek Helio P22",
        "MT6761" to "MediaTek Helio A22",
        // Google Tensor
        "GS101" to "Google Tensor",
        "GS201" to "Google Tensor G2",
        "GS301" to "Google Tensor G3",
        "GS401" to "Google Tensor G4",
        "TENSOR" to "Google Tensor",
        "TENSORG2" to "Google Tensor G2",
        "TENSORG3" to "Google Tensor G3",
        "TENSORG4" to "Google Tensor G4",
        "TENSORG5" to "Google Tensor G5",
        // HiSilicon Kirin
        "HI6250" to "HiSilicon Kirin 650 / 655 / 658 / 659",
        "HI6260" to "HiSilicon Kirin 710",
        "HI6280" to "HiSilicon Kirin 810",
        "HI3660" to "HiSilicon Kirin 960",
        "HI3670" to "HiSilicon Kirin 970",
        "HI3680" to "HiSilicon Kirin 980",
        "HI3690" to "HiSilicon Kirin 990",
        "HI36A0" to "HiSilicon Kirin 9000",
        "KIRIN650" to "HiSilicon Kirin 650",
        "KIRIN655" to "HiSilicon Kirin 655",
        "KIRIN658" to "HiSilicon Kirin 658",
        "KIRIN659" to "HiSilicon Kirin 659",
        "KIRIN710" to "HiSilicon Kirin 710",
        "KIRIN710A" to "HiSilicon Kirin 710A",
        "KIRIN810" to "HiSilicon Kirin 810",
        "KIRIN960" to "HiSilicon Kirin 960",
        "KIRIN970" to "HiSilicon Kirin 970",
        "KIRIN980" to "HiSilicon Kirin 980",
        "KIRIN990" to "HiSilicon Kirin 990",
        "KIRIN990E" to "HiSilicon Kirin 990E",
        "KIRIN9000" to "HiSilicon Kirin 9000",
        "KIRIN9000S" to "HiSilicon Kirin 9000S",
        "KIRIN9010" to "HiSilicon Kirin 9010",
        // Unisoc (formerly Spreadtrum)
        "UMS9620" to "Unisoc T820",
        "UMS9230" to "Unisoc T606 / T612 / T616",
        "UMS512" to "Unisoc T610 / T618",
        "SC9863A" to "Unisoc SC9863A",
        "SC9832E" to "Unisoc SC9832E",
        "SC7731E" to "Unisoc SC7731E",
        "T606" to "Unisoc T606",
        "T610" to "Unisoc T610",
        "T612" to "Unisoc T612",
        "T616" to "Unisoc T616",
        "T618" to "Unisoc T618",
        "T620" to "Unisoc T620",
        "T700" to "Unisoc T700",
        "T740" to "Unisoc T740",
        "T750" to "Unisoc T750",
        "T760" to "Unisoc T760",
        "T770" to "Unisoc T770",
        "T820" to "Unisoc T820",
    )

    private val VENDOR_TOKENS: Set<String> = setOf(
        "qti",
        "qualcomm",
        "technologies",
        "inc",
        "ltd",
        "co",
        "corp",
        "electronics",
        "semiconductor",
        "samsung",
        "mediatek",
        "mtk",
        "google",
        "hisilicon",
        "huawei",
        "unisoc",
        "spreadtrum",
    )

    private val UNISOC_VENDOR_TOKENS: Set<String> = setOf("unisoc", "spreadtrum")

    private val NON_WORD_SEPARATOR = Regex("""[\s,.;:/]+""")

    private val COMPACT_CODE_REGEX = Regex(
        """(?<![A-Za-z0-9])(?:(?:SM|SDM|MSM|QCM|S5E|MT|GS|SC|UMS|EXYNOS|KIRIN)[0-9]{3,5}[A-Z]?|HI[0-9A-F]{4})(?:[-/][A-Za-z0-9]+)*(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE,
    )

    private val SPACED_NAME_REGEX = Regex(
        """(?<![A-Za-z0-9])(?:Exynos\s+[0-9]{3,4}[A-Za-z]?|Kirin\s+[0-9]{3,4}[A-Za-z]?|Tensor(?:\s+G[0-9]+)?)(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE,
    )

    private val UNISOC_T_REGEX = Regex(
        """(?<![A-Za-z0-9])T[0-9]{3}(?![A-Za-z0-9])""",
        RegexOption.IGNORE_CASE,
    )

    // Strips MediaTek packaging/grade suffixes (e.g. MT6765V/CB, MT6893Z/TCZA, MT6769Z) while keeping raw code intact.
    private val MT_BASE_REGEX = Regex("""^(MT[0-9]{4})(?:[A-Z](?:/[A-Z0-9]+)?|/[A-Z0-9]+)$""")

    fun format(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || (trimmed.contains('(') && trimmed.contains(')'))) {
            return raw
        }
        val match = findCandidate(trimmed) ?: return raw
        val marketing = lookup(match.normalizedKey) ?: return raw
        val code = match.rawToken
        val vendorlessMarketing = marketing.substringAfter(' ')
        return if (normalizeAlphanumeric(vendorlessMarketing) == normalizeAlphanumeric(code)) {
            marketing
        } else {
            "$marketing ($code)"
        }
    }

    private fun findCandidate(text: String): Candidate? {
        COMPACT_CODE_REGEX.find(text)?.let { match ->
            if (hasOnlyAllowedTokens(text, match.range, VENDOR_TOKENS)) {
                return Candidate(
                    rawToken = match.value,
                    normalizedKey = match.value.uppercase(Locale.US),
                )
            }
        }
        SPACED_NAME_REGEX.find(text)?.let { match ->
            if (hasOnlyAllowedTokens(text, match.range, VENDOR_TOKENS)) {
                return Candidate(
                    rawToken = match.value,
                    normalizedKey = normalizeAlphanumeric(match.value).uppercase(Locale.US),
                )
            }
        }
        UNISOC_T_REGEX.find(text)?.let { match ->
            if (text.equals(match.value, ignoreCase = true) ||
                hasOnlyAllowedTokens(text, match.range, UNISOC_VENDOR_TOKENS)
            ) {
                return Candidate(
                    rawToken = match.value,
                    normalizedKey = match.value.uppercase(Locale.US),
                )
            }
        }
        return null
    }

    private fun lookup(upperKey: String): String? {
        KNOWN_CHIPS[upperKey]?.let { return it }
        val mtBase = MT_BASE_REGEX.matchEntire(upperKey)?.groupValues?.get(1) ?: return null
        return KNOWN_CHIPS[mtBase]
    }

    private fun hasOnlyAllowedTokens(text: String, matchRange: IntRange, allowed: Set<String>): Boolean {
        val surrounding = "${text.substring(0, matchRange.first)} ${text.substring(matchRange.last + 1)}"
        val tokens = surrounding
            .split(NON_WORD_SEPARATOR)
            .filter { it.isNotEmpty() }
        return tokens.all { it.lowercase(Locale.US) in allowed }
    }

    private fun normalizeAlphanumeric(value: String): String =
        value.filter { it.isLetterOrDigit() }.lowercase(Locale.US)

    private data class Candidate(
        val rawToken: String,
        val normalizedKey: String,
    )
}
