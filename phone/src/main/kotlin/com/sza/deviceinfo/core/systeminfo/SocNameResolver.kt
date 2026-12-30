package com.sza.deviceinfo.core.systeminfo

import android.os.Build
import java.io.File
import java.util.concurrent.TimeUnit

private const val PROP_CHIP_NAME = "ro.hardware.chipname"
private const val PROP_BOARD_PLATFORM = "ro.board.platform"
private const val CPU_INFO_PATH = "/proc/cpuinfo"
private const val CPU_INFO_HARDWARE_KEY = "Hardware"
private const val GETPROP_PATH = "/system/bin/getprop"
private const val GETPROP_TIMEOUT_MS = 500L
private const val GETPROP_POLL_INTERVAL_MS = 10L

/**
 * DeviceInfo addition (DEVINF-0139, DEVINF-0158), not in the FastMediaSorter original, which prints [Build.HARDWARE]
 * below API 31: a bare vendor token such as `qcom`. The order is the platform SoC fields (API 31+), the chip name
 * property, the `Hardware` line of `/proc/cpuinfo`, the board platform property, then [Build.HARDWARE].
 * The properties are read through the `getprop` tool, so no hidden API is used. Known chip codes are formatted
 * with an offline marketing name via [SocMarketingNames] while keeping the raw chip code visible and returning
 * unknown values unchanged.
 */
internal fun resolveSocName(
    socManufacturer: String?,
    socModel: String?,
    hardware: String?,
    property: (String) -> String?,
    cpuInfo: () -> List<String>,
): String? {
    val model = socModel.known()
    val resolved = if (model != null) {
        listOfNotNull(socManufacturer.known(), model).joinToString(" ")
    } else {
        property(PROP_CHIP_NAME).known()
            ?: cpuInfoHardware(cpuInfo())
            ?: property(PROP_BOARD_PLATFORM).known()
            ?: hardware.known()
    }
    return resolved?.let(SocMarketingNames::format)
}

internal fun readSystemProperty(name: String): String? = runCatching {
    val process = ProcessBuilder(GETPROP_PATH, name).start()
    try {
        // One property value fits the pipe buffer, so waiting before reading cannot stall the child.
        if (waitForProcess(process, GETPROP_TIMEOUT_MS)) {
            process.inputStream.bufferedReader().use { it.readText().trim() }
        } else {
            null
        }
    } finally {
        process.destroy()
    }
}.getOrNull()

private fun waitForProcess(process: Process, timeoutMs: Long): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        return process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
    }
    val deadlineNanos = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    while (true) {
        try {
            process.exitValue()
            return true
        } catch (_: IllegalThreadStateException) {
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - System.nanoTime())
            if (remainingMs <= 0L) return false
            Thread.sleep(minOf(remainingMs, GETPROP_POLL_INTERVAL_MS))
        }
    }
}

internal fun readCpuInfo(): List<String> = runCatching { File(CPU_INFO_PATH).readLines() }.getOrDefault(emptyList())

private fun cpuInfoHardware(lines: List<String>): String? = lines
    .firstOrNull { it.substringBefore(':').trim() == CPU_INFO_HARDWARE_KEY }
    ?.substringAfter(':', "")
    .known()

private fun String?.known(): String? =
    this?.trim()?.takeUnless { it.isEmpty() || it.equals(Build.UNKNOWN, ignoreCase = true) }
