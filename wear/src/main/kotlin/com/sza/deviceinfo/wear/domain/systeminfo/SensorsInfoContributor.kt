package com.sza.deviceinfo.wear.domain.systeminfo

import com.sza.deviceinfo.wear.R
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoField
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoSection
import com.sza.deviceinfo.wear.domain.model.WearSystemInfoValue
import com.sza.deviceinfo.wear.domain.repository.WearHardwareDataSource
import com.sza.deviceinfo.wear.domain.repository.WearSensorDescriptor
import java.util.Locale
import javax.inject.Inject

/** Units of the platform sensor types whose resolution is a physical quantity; any other type shows none. */
private val RESOLUTION_UNITS: Map<String, String> = buildMap {
    listOf("accelerometer", "accelerometer_uncalibrated", "gravity", "linear_acceleration")
        .forEach { put(it, "m/s\u00B2") }
    listOf("gyroscope", "gyroscope_uncalibrated").forEach { put(it, "rad/s") }
    listOf("magnetic_field", "magnetic_field_uncalibrated").forEach { put(it, "\u00B5T") }
    put("ambient_temperature", "\u00B0C")
    put("heart_rate", "bpm")
    put("light", "lx")
    put("orientation", "\u00B0")
    put("pressure", "hPa")
    put("proximity", "cm")
    put("relative_humidity", "%")
}

/**
 * Which sensors this watch physically carries, with what each one costs to run.
 *
 * This is the sharpest example of the criterion the whole report is selected by: the watch's own
 * settings show none of it, and it is the difference between "my watch does not track that" and "the
 * app is not using it" (S2165 §6 item 1).
 *
 * Collapsed to a count, because a modern watch answers several dozen and every entry is far longer
 * than the fourteen characters that still fit half a row (§5.1 pillar D).
 *
 * DEVINF-0265 deliberate difference from upstream: an entry names the sensor type in plain words and
 * prints the resolution only with its unit, omitting it for a type whose unit is not known.
 */
class SensorsInfoContributor @Inject constructor(
    private val dataSource: WearHardwareDataSource
) : WearSystemInfoContributor {

    override val order: Int = WearSystemInfoOrder.SENSORS

    override suspend fun sections(): List<WearSystemInfoSection> {
        val sensors = dataSource.sensors
        return listOf(
            WearSystemInfoSection(
                titleRes = R.string.system_info_section_sensors,
                fields = if (sensors.isNullOrEmpty()) emptyList() else listOf(entry(sensors)),
                emptyReasonRes = emptinessReason(sensors)
            )
        )
    }

    /** "The watch would not answer" and "this watch has none" are different facts, and it says which. */
    private fun emptinessReason(sensors: List<WearSensorDescriptor>?): Int? = when {
        sensors == null -> R.string.system_info_empty_unreadable
        sensors.isEmpty() -> R.string.system_info_empty_unsupported
        else -> null
    }

    private fun entry(sensors: List<WearSensorDescriptor>): WearSystemInfoField = WearSystemInfoField(
        R.string.system_info_sensors_present,
        WearSystemInfoValue.Enumerated(sensors.map(::describe))
    )

    /**
     * Formatted with [Locale.US] on the same reasoning the byte counts use: these are measurements,
     * and a decimal separator that followed the watch's locale would print one reading two ways.
     *
     * The purpose leads the entry since S3108: the name is a part number, so a list read from the
     * name alone says how many sensors the watch has and never which. A watch that would not say
     * drops the leading part rather than printing an empty one.
     */
    private fun describe(sensor: WearSensorDescriptor): String {
        val power = String.format(
            Locale.US,
            "%s - %s - %.2f mA",
            sensor.name,
            sensor.vendor,
            sensor.powerMilliAmps
        )
        val unit = RESOLUTION_UNITS[sensor.type]
        val measured = if (unit == null) {
            power
        } else {
            String.format(Locale.US, "%s - %.4f %s", power, sensor.resolution, unit)
        }
        val purpose = plainType(sensor.type)
        return if (purpose.isBlank()) measured else "$purpose - $measured"
    }

    /** `heart_rate` reads as "Heart rate"; a vendor's reverse-DNS type keeps only its last part. */
    private fun plainType(type: String): String =
        type.substringAfterLast('.').replace('_', ' ').trim().replaceFirstChar { it.uppercaseChar() }
}
