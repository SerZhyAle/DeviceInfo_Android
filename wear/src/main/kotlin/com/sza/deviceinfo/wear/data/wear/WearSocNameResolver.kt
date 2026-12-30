package com.sza.deviceinfo.wear.data.wear

import android.os.Build
import java.io.File
import java.util.concurrent.TimeUnit

private const val PROP_CHIP_NAME = "ro.hardware.chipname"
private const val PROP_BOARD_PLATFORM = "ro.board.platform"
private const val CPU_INFO_PATH = "/proc/cpuinfo"
private const val CPU_INFO_HARDWARE_KEY = "Hardware"
private const val GETPROP_PATH = "/system/bin/getprop"
private const val GETPROP_TIMEOUT_MS = 500L

internal data class WearSocIdentity(
    val manufacturer: String?,
    val model: String?,
)

/**
 * DeviceInfo addition (DEVINF-0155), mirroring phone DEVINF-0139 (`SocNameResolver.kt`); not in the
 * FastMediaSorter watch original, which hides the chipset row below API 31.
 *
 * When the platform `Build.SOC_MODEL` is unavailable (API < 31, blank, or `Build.UNKNOWN`), the
 * fallback checks `ro.hardware.chipname`, the `Hardware` line of `/proc/cpuinfo`, and
 * `ro.board.platform` in that order. Bare `Build.HARDWARE` is deliberately omitted: the watch
 * previously hid the row instead of printing a generic vendor token such as `qcom`.
 * Properties are read through `/system/bin/getprop`, so no hidden API is used.
 */
internal fun resolveWearSocFallback(
    property: (String) -> String?,
    cpuInfo: () -> List<String>,
): String? =
    property(PROP_CHIP_NAME).known()
        ?: cpuInfoHardware(cpuInfo())
        ?: property(PROP_BOARD_PLATFORM).known()

internal fun resolveWearSocIdentity(
    socManufacturer: String?,
    socModel: String?,
    fallback: () -> String?,
): WearSocIdentity {
    val model = socModel.known()
    val manufacturer = socManufacturer.known()
    if (model != null) {
        return WearSocIdentity(manufacturer = manufacturer, model = model)
    }
    val resolvedFallback = fallback().known()
    return if (resolvedFallback != null) {
        WearSocIdentity(manufacturer = null, model = resolvedFallback)
    } else {
        WearSocIdentity(manufacturer = manufacturer, model = null)
    }
}

internal fun readWearSystemProperty(name: String): String? = runCatching {
    val process = ProcessBuilder(GETPROP_PATH, name).start()
    try {
        // One property value fits the pipe buffer, so waiting before reading cannot stall the child.
        // Wear minSdk is 28, so Process.waitFor(timeout, unit) is always available.
        if (process.waitFor(GETPROP_TIMEOUT_MS, TimeUnit.MILLISECONDS) && process.exitValue() == 0) {
            process.inputStream.bufferedReader().use { it.readText().trim() }
        } else {
            null
        }
    } finally {
        process.destroy()
    }
}.getOrNull()

internal fun readWearCpuInfo(): List<String> =
    runCatching { File(CPU_INFO_PATH).readLines() }.getOrDefault(emptyList())

private fun cpuInfoHardware(lines: List<String>): String? = lines
    .firstOrNull { it.substringBefore(':').trim() == CPU_INFO_HARDWARE_KEY }
    ?.substringAfter(':', "")
    .known()

private fun String?.known(): String? =
    this?.trim()?.takeUnless { it.isEmpty() || it.equals(Build.UNKNOWN, ignoreCase = true) }
