package com.sza.deviceinfo.core.systeminfo

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import androidx.annotation.StringRes
import com.sza.deviceinfo.R
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Collects zero-permission physical sensor inventory and a bounded snapshot of environmental
 * sensors (ambient light, atmospheric pressure, magnetic field) for the System info `Sensors`
 * section. Permission-gated health and activity-recognition sensors (`TYPE_STEP_COUNTER`,
 * `TYPE_STEP_DETECTOR`, `TYPE_HEART_RATE`, etc.) are never listed or sampled here, so this build asks for
 * no extra permission; their live readings belong to the extended-diagnostics contributor.
 *
 * Differences from the FastMediaSorter original:
 * - the key-sensor row also names the step counter when the device has one, and says that it is not in the
 *   total or the list. Asking [SensorManager.getDefaultSensor] for it is a presence check, not a registration,
 *   and needs no permission.
 * - every listed sensor gets its own line with a cleaned name ([cleanSensorName]); none is cut off (DEVINF-0243).
 * - the environment sensors are sampled together under one shared wait, and a sensor that delivered nothing
 *   in that time says so (DEVINF-0243).
 */
class SensorsDiagnosticsCollector @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun collectSection(): SystemInfoSection {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val allSensors = runCatching { sm?.getSensorList(Sensor.TYPE_ALL).orEmpty() }
            .onFailure { Timber.w(it, "System info: failed to list sensors") }
            .getOrDefault(emptyList())
            .filterNot { it.type in PERMISSION_GATED_SENSOR_TYPES }

        val fields = mutableListOf<Pair<String, String>>()
        fields += label(R.string.sysinfo_field_sensors_count) to allSensors.size.toString()
        fields += label(R.string.sysinfo_field_sensors_key) to keySensorsSummary(sm)
        val samples = sampleEnvironment(sm)
        fields += label(R.string.sysinfo_field_env_light) to
            environmentValue(samples[Sensor.TYPE_LIGHT]) { String.format(Locale.US, "%.0f lx", it[0]) }
        fields += label(R.string.sysinfo_field_env_pressure) to
            environmentValue(samples[Sensor.TYPE_PRESSURE]) { String.format(Locale.US, "%.1f hPa", it[0]) }
        fields += label(R.string.sysinfo_field_env_magnetic) to
            environmentValue(samples[Sensor.TYPE_MAGNETIC_FIELD]) { values ->
                val magnitude = kotlin.math.sqrt(
                    (values[0] * values[0] + values[1] * values[1] + values[2] * values[2]).toDouble()
                )
                String.format(Locale.US, "%.1f uT", magnitude)
            }
        if (allSensors.isNotEmpty()) {
            fields += label(R.string.sysinfo_field_sensors_list) to formatSensorList(allSensors)
        }
        return SystemInfoSection(
            title = label(R.string.sysinfo_section_sensors),
            fields = fields,
            group = SystemInfoGroup.SENSORS,
        )
    }

    private fun keySensorsSummary(sm: SensorManager?): String {
        if (sm == null) return label(R.string.sysinfo_value_unknown)
        val checks = listOf(
            label(R.string.sysinfo_value_sensor_accelerometer) to Sensor.TYPE_ACCELEROMETER,
            label(R.string.sysinfo_value_sensor_gyroscope) to Sensor.TYPE_GYROSCOPE,
            label(R.string.sysinfo_value_sensor_magnetometer) to Sensor.TYPE_MAGNETIC_FIELD,
            label(R.string.sysinfo_value_sensor_barometer) to Sensor.TYPE_PRESSURE,
            label(R.string.sysinfo_value_sensor_light) to Sensor.TYPE_LIGHT,
            label(R.string.sysinfo_value_sensor_proximity) to Sensor.TYPE_PROXIMITY,
            label(R.string.sysinfo_value_sensor_step_counter) to Sensor.TYPE_STEP_COUNTER,
            label(R.string.sysinfo_value_sensor_gravity) to Sensor.TYPE_GRAVITY,
            label(R.string.sysinfo_value_sensor_rotation_vector) to Sensor.TYPE_ROTATION_VECTOR,
            label(R.string.sysinfo_value_sensor_hinge_angle) to SENSOR_TYPE_HINGE_ANGLE,
        )
        val present = checks.mapNotNull { (name, type) ->
            if (!runCatching { sm.getDefaultSensor(type) != null }.getOrDefault(false)) {
                null
            } else if (type == Sensor.TYPE_STEP_COUNTER) {
                context.getString(R.string.sysinfo_value_sensor_step_counter_unlisted, name)
            } else {
                name
            }
        }
        return if (present.isEmpty()) label(R.string.sysinfo_value_none) else present.joinToString(", ")
    }

    /** The environment sensors the device has, by type, each with its first reading if one arrived in time. */
    @Suppress("TooGenericExceptionCaught")
    private fun sampleEnvironment(sm: SensorManager?): Map<Int, EnvironmentSample> {
        if (sm == null) return emptyMap()
        val sensors = ENVIRONMENT_SENSOR_TYPES.mapNotNull { type ->
            runCatching { sm.getDefaultSensor(type) }.getOrNull()?.let { type to it }
        }
        if (sensors.isEmpty()) return emptyMap()
        val readings = ConcurrentHashMap<Int, FloatArray>()
        val latch = CountDownLatch(sensors.size)
        val thread = HandlerThread("sysinfo-sensors").apply { start() }
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                val type = event?.sensor?.type ?: return
                val values = event.values
                if (values != null && values.isNotEmpty() && readings.putIfAbsent(type, values.clone()) == null) {
                    latch.countDown()
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        try {
            val handler = Handler(thread.looper)
            sensors.forEach { (type, sensor) ->
                val registered = runCatching {
                    sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME, handler)
                }.onFailure { Timber.w(it, "System info: sensor sample failed for type %d", type) }
                    .getOrDefault(false)
                if (!registered) latch.countDown()
            }
            latch.await(SAMPLE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (e: Exception) {
            Timber.w(e, "System info: environment sensor sample failed")
        } finally {
            runCatching { sm.unregisterListener(listener) }
            runCatching { thread.quitSafely() }
        }
        return sensors.associate { (type, sensor) -> type to EnvironmentSample(sensor.name, readings[type]) }
    }

    private fun environmentValue(sample: EnvironmentSample?, format: (FloatArray) -> String): String {
        if (sample == null) return label(R.string.sysinfo_value_unsupported)
        return sample.values?.let { runCatching { format(it) }.getOrNull() }
            ?: context.getString(R.string.sysinfo_value_sensor_no_reading, cleanSensorName(sample.sensorName))
    }

    private fun formatSensorList(sensors: List<Sensor>): String = sensors.joinToString("\n") { sensor ->
        formatSensorLine(sensor.name, sensor.vendor, sensor.power)
    }

    private fun label(@StringRes resId: Int): String = context.getString(resId)

    private companion object {
        const val SAMPLE_TIMEOUT_MS = 500L
        val ENVIRONMENT_SENSOR_TYPES = listOf(
            Sensor.TYPE_LIGHT,
            Sensor.TYPE_PRESSURE,
            Sensor.TYPE_MAGNETIC_FIELD,
        )
        const val SENSOR_TYPE_HINGE_ANGLE = 36
        const val SENSOR_TYPE_HEART_BEAT = 31
        const val SENSOR_TYPE_LOW_LATENCY_OFFBODY_DETECT = 34
        val PERMISSION_GATED_SENSOR_TYPES = setOf(
            Sensor.TYPE_STEP_COUNTER,
            Sensor.TYPE_STEP_DETECTOR,
            Sensor.TYPE_HEART_RATE,
            SENSOR_TYPE_HEART_BEAT,
            SENSOR_TYPE_LOW_LATENCY_OFFBODY_DETECT,
        )
    }
}

private class EnvironmentSample(val sensorName: String, val values: FloatArray?)

private val REPEATED_WHITESPACE = Regex("\\s+")

/** A platform sensor or vendor name as a reader sees it: no underscores, no repeated spaces. */
internal fun cleanSensorName(raw: String): String =
    raw.replace('_', ' ').replace(REPEATED_WHITESPACE, " ").trim()

internal fun formatSensorLine(name: String, vendor: String, powerMa: Float): String =
    String.format(Locale.US, "%s (%s, %.2f mA)", cleanSensorName(name), cleanSensorName(vendor), powerMa)

