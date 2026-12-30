package com.sza.deviceinfo.core.systeminfo

import java.util.Locale

private const val NBSP = '\u00A0'
private const val KBPS_PER_MBPS = 1_000
private const val WIFI_INVALID_RSSI = -127

/** Plain-language Wi-Fi signal strength bucket derived from RSSI in dBm (DEVINF-0245). */
internal enum class WifiSignalStrength {
    EXCELLENT,
    GOOD,
    FAIR,
    WEAK,
}

/** Plain-language internet reachability and sign-in-page state (DEVINF-0245). */
internal enum class NetworkAccessState {
    REACHABLE_NO_PORTAL,
    SIGNIN_REQUIRED,
    REACHABLE_WITH_PORTAL,
    NO_INTERNET_NO_PORTAL,
}

/**
 * Formats Android's OS-reported downstream/upstream link bandwidth estimates (kbps) into compact
 * human-readable units (DEVINF-0245). Values `>= 1000 kbps` use `Mbps` with one decimal place
 * (trimming trailing `.0`), values below `1000 kbps` stay in `kbps`, mixed pairs label each side
 * with its unit, and `0 / 0` (or negative values) returns `null` so the caller shows `unknown`.
 */
internal fun formatLinkBandwidth(
    downKbps: Int,
    upKbps: Int,
    estimateTemplate: String,
): String? {
    if (downKbps <= 0 && upKbps <= 0) return null
    val down = downKbps.coerceAtLeast(0)
    val up = upKbps.coerceAtLeast(0)
    val formattedSpeed = when {
        down >= KBPS_PER_MBPS && up >= KBPS_PER_MBPS ->
            "${formatMbpsValue(down)} / ${formatMbpsValue(up)}${NBSP}Mbps"
        down < KBPS_PER_MBPS && up < KBPS_PER_MBPS ->
            "$down / $up${NBSP}kbps"
        else ->
            "${formatSingleBandwidth(down)} / ${formatSingleBandwidth(up)}"
    }
    return String.format(Locale.US, estimateTemplate, formattedSpeed)
}

private fun formatMbpsValue(kbps: Int): String =
    String.format(Locale.US, "%.1f", kbps / KBPS_PER_MBPS.toDouble()).removeSuffix(".0")

private fun formatSingleBandwidth(kbps: Int): String =
    if (kbps >= KBPS_PER_MBPS) {
        "${formatMbpsValue(kbps)}${NBSP}Mbps"
    } else {
        "$kbps${NBSP}kbps"
    }

/**
 * Maps a Wi-Fi channel frequency in MHz to its familiar band label with a non-breaking space,
 * or returns `null` when the frequency is outside the standard 2.4 / 5 / 6 / 60 GHz ranges.
 */
internal fun wifiBandLabel(frequencyMhz: Int): String? = when (frequencyMhz) {
    in 2400..2500 -> "2.4${NBSP}GHz"
    in 4900..5900 -> "5${NBSP}GHz"
    in 5925..7125 -> "6${NBSP}GHz"
    in 57000..71000 -> "60${NBSP}GHz"
    else -> null
}

/**
 * Classifies Wi-Fi RSSI (dBm) into a plain-language signal strength band, returning `null` for
 * invalid sentinel values (`>= 0` or `<= -127`).
 */
internal fun classifyWifiSignal(rssiDbm: Int): WifiSignalStrength? = when {
    rssiDbm >= 0 || rssiDbm <= WIFI_INVALID_RSSI -> null
    rssiDbm >= -55 -> WifiSignalStrength.EXCELLENT
    rssiDbm >= -67 -> WifiSignalStrength.GOOD
    rssiDbm >= -77 -> WifiSignalStrength.FAIR
    else -> WifiSignalStrength.WEAK
}

/**
 * Formats Wi-Fi link speed, band (falling back to MHz when outside standard bands), and a
 * plain-language signal cue with the exact dBm reading in parentheses (DEVINF-0245).
 * Returns `null` when neither speed nor frequency is positive.
 */
internal fun formatWifiLink(
    linkSpeedMbps: Int,
    frequencyMhz: Int,
    rssiDbm: Int,
    signalLabel: (WifiSignalStrength) -> String,
): String? {
    if (linkSpeedMbps <= 0 && frequencyMhz <= 0) return null
    val parts = buildList {
        if (linkSpeedMbps > 0) {
            add("$linkSpeedMbps${NBSP}Mbps")
        }
        val bandOrFrequency = wifiBandLabel(frequencyMhz)
            ?: frequencyMhz.takeIf { it > 0 }?.let { "$it${NBSP}MHz" }
        if (bandOrFrequency != null) {
            add(bandOrFrequency)
        }
        classifyWifiSignal(rssiDbm)?.let { strength ->
            add("${signalLabel(strength)} ($rssiDbm${NBSP}dBm)")
        }
    }
    return parts.joinToString(", ")
}

/** Maps Android `NET_CAPABILITY_VALIDATED` and `NET_CAPABILITY_CAPTIVE_PORTAL` flags to a plain state. */
internal fun classifyNetworkAccess(
    validated: Boolean,
    captivePortal: Boolean,
): NetworkAccessState = when {
    validated && !captivePortal -> NetworkAccessState.REACHABLE_NO_PORTAL
    !validated && captivePortal -> NetworkAccessState.SIGNIN_REQUIRED
    validated && captivePortal -> NetworkAccessState.REACHABLE_WITH_PORTAL
    else -> NetworkAccessState.NO_INTERNET_NO_PORTAL
}
