package com.sza.deviceinfo.wear.data.wear

import android.app.ActivityManager
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.annotation.RequiresApi
import com.sza.deviceinfo.wear.domain.repository.WearHardwareDataSource
import com.sza.deviceinfo.wear.domain.repository.WearSensorDescriptor
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import javax.inject.Inject

private const val BAND_2_4_GHZ = "2.4 GHz"
private const val BAND_5_GHZ = "5 GHz"
private const val BAND_6_GHZ = "6 GHz"
private const val ANDROID_SENSOR_PREFIX = "android.sensor."

/**
 * Reads what this watch is made of.
 *
 * Every read is wrapped and degrades to null, and every API above the module's floor of **28** carries
 * its own guard. Sensors are mapped to a domain descriptor here rather than handed upwards:
 * `android.hardware.Sensor` cannot be constructed on the plain JVM the unit suite runs on, so a
 * contributor holding one could not be tested at all.
 *
 * No permission is added by any of this. Describing a sensor is not reading one, and the Wi-Fi
 * capability queries run under `ACCESS_WIFI_STATE`, which this module's manifest declares.
 *
 * Deliberate difference from FastMediaSorter (DEVINF-0155): below API 31, or when `Build.SOC_MODEL`
 * is blank or `Build.UNKNOWN`, [socModel] falls back to `ro.hardware.chipname`, `/proc/cpuinfo`
 * `Hardware`, and `ro.board.platform` via [resolveWearSocFallback]. When the fallback supplies the
 * model, [socManufacturer] returns null so no mismatched vendor prefix is prepended; if all fallback
 * sources are absent on API 31+, [socManufacturer] keeps what the platform reported. Bare
 * `Build.HARDWARE` is omitted so the row stays hidden instead of showing a bare vendor token.
 */
class AndroidWearHardwareDataSource @Inject constructor(
    @ApplicationContext private val context: Context
) : WearHardwareDataSource {

    override val sensors: List<WearSensorDescriptor>?
        get() = read("sensors") {
            sensorManager()?.getSensorList(Sensor.TYPE_ALL)?.map { sensor ->
                WearSensorDescriptor(
                    type = purposeOf(sensor),
                    name = sensor.name,
                    vendor = sensor.vendor,
                    powerMilliAmps = sensor.power,
                    resolution = sensor.resolution
                )
            }
        }

    override val supportedAbis: List<String>?
        get() = read("abi set") { Build.SUPPORTED_ABIS?.toList() }

    private val fallbackSocModel: String? by lazy {
        resolveWearSocFallback(
            property = ::readWearSystemProperty,
            cpuInfo = ::readWearCpuInfo,
        )
    }

    override val socManufacturer: String?
        get() = resolveWearSocIdentity(
            socManufacturer = readPlatformSoc("soc manufacturer") { Build.SOC_MANUFACTURER },
            socModel = readPlatformSoc("soc model") { Build.SOC_MODEL },
            fallback = { read("soc fallback") { fallbackSocModel } },
        ).manufacturer

    override val socModel: String?
        get() = resolveWearSocIdentity(
            socManufacturer = null,
            socModel = readPlatformSoc("soc model") { Build.SOC_MODEL },
            fallback = { read("soc fallback") { fallbackSocModel } },
        ).model

    override val cpuCoreCount: Int?
        get() = read("cpu cores") { Runtime.getRuntime().availableProcessors() }

    override val lowRamDevice: Boolean?
        get() = read("low ram") { activityManager()?.isLowRamDevice }

    override val supportedWifiBands: List<String>?
        get() = read("wifi bands") { wifiManager()?.let(::bandsOf) }

    override val supportedWifiStandards: List<String>?
        get() = read("wifi standards") {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wifiManager()?.let(::standardsOf)
            } else {
                null
            }
        }

    /**
     * 2.4 GHz is listed unconditionally: every Wi-Fi radio Android runs on supports it, and the
     * platform offers no query for it - a band list that silently omitted the one band the watch
     * certainly has would read as a defect.
     */
    private fun bandsOf(wifi: WifiManager): List<String> = buildList {
        add(BAND_2_4_GHZ)
        if (wifi.is5GHzBandSupported) {
            add(BAND_5_GHZ)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wifi.is6GHzBandSupported) {
            add(BAND_6_GHZ)
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun standardsOf(wifi: WifiManager): List<String> = buildList {
        if (wifi.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11N)) {
            add("Wi-Fi 4")
        }
        if (wifi.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11AC)) {
            add("Wi-Fi 5")
        }
        if (wifi.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11AX)) {
            add("Wi-Fi 6")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            wifi.isWifiStandardSupported(ScanResult.WIFI_STANDARD_11BE)
        ) {
            add("Wi-Fi 7")
        }
    }

    private fun readPlatformSoc(what: String, value: () -> String): String? = read(what) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            value()
        } else {
            null
        }
    }

    /**
     * What the sensor is for, in the platform's vocabulary: `android.sensor.heart_rate` reads back as
     * `heart_rate`. A vendor sensor answers its own reverse-DNS name, which keeps its own prefix and
     * is left whole - dropping an unknown prefix would leave a bare word that names nothing.
     */
    private fun purposeOf(sensor: Sensor): String =
        sensor.stringType.orEmpty().removePrefix(ANDROID_SENSOR_PREFIX)

    private fun sensorManager(): SensorManager? =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    private fun activityManager(): ActivityManager? =
        context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

    private fun wifiManager(): WifiManager? =
        context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private fun <T> read(what: String, block: () -> T?): T? = runCatching(block)
        .onFailure { error -> Timber.w(error, "System info: %s unavailable", what) }
        .getOrNull()
}
