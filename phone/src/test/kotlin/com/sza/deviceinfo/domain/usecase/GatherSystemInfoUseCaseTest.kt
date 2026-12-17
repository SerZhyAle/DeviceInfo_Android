package com.sza.deviceinfo.domain.usecase

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.Settings
import com.sza.deviceinfo.BuildConfig
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.systeminfo.BatteryDetailsCollector
import com.sza.deviceinfo.core.systeminfo.ExtendedDiagnosticsContributor
import com.sza.deviceinfo.core.systeminfo.ExtendedDiagnosticsField
import com.sza.deviceinfo.core.systeminfo.ExtendedDiagnosticsSection
import com.sza.deviceinfo.core.systeminfo.MediaAudioDiagnosticsCollector
import com.sza.deviceinfo.core.systeminfo.PlatformDetailsCollector
import com.sza.deviceinfo.core.systeminfo.REDACTED
import com.sza.deviceinfo.core.systeminfo.SensorsDiagnosticsCollector
import com.sza.deviceinfo.core.systeminfo.SYSTEM_INFO_UNAVAILABLE
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.core.systeminfo.redacted
import com.sza.deviceinfo.data.camera.CameraHardwareDataSource
import com.sza.deviceinfo.data.repository.DischargeRateBatteryRuntimeEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GatherSystemInfoUseCaseTest {

    private val context: Context = RuntimeEnvironment.getApplication()
    private val useCase = gatherWith(context)

    private fun gatherWith(source: Context) = GatherSystemInfoUseCase(
        source,
        emptySet(),
        GatherCameraDiagnosticsUseCase(source, CameraHardwareDataSource(source)),
        BatteryDetailsCollector(source, DischargeRateBatteryRuntimeEstimator()),
        PlatformDetailsCollector(source),
        SensorsDiagnosticsCollector(source),
        MediaAudioDiagnosticsCollector(source),
    )

    @Test
    fun `invoke returns non-blank summary`() {
        val summary = useCase().maskedText

        assertTrue("summary must not be blank", summary.isNotBlank())
    }

    @Test
    fun `invoke contains localized section headers`() {
        val summary = useCase().maskedText

        listOf(
            R.string.sysinfo_section_device,
            R.string.sysinfo_section_user,
            R.string.sysinfo_section_os,
            R.string.sysinfo_section_app,
            R.string.sysinfo_section_memory,
            R.string.sysinfo_section_storage,
            R.string.sysinfo_section_display,
            R.string.sysinfo_section_locale,
            R.string.sysinfo_section_time,
            R.string.sysinfo_section_sensors,
            R.string.sysinfo_section_media_audio,
        ).forEach { resId ->
            val header = context.getString(resId)
            assertTrue("summary must contain section header '$header'", summary.contains(header))
        }
    }

    @Test
    fun `invoke contains app version name`() {
        val summary = useCase().maskedText

        assertTrue(
            "summary must contain app version name",
            summary.contains(BuildConfig.VERSION_NAME),
        )
    }

    @Test
    fun `invoke masks the owner-supplied device name in the base report`() {
        val deviceName = "Owner Phone 7391"
        Settings.Global.putString(context.contentResolver, Settings.Global.DEVICE_NAME, deviceName)

        val report = useCase()
        val fields = report.sections.single { it.group == SystemInfoGroup.SYSTEM }.fields.toMap()

        assertEquals(REDACTED, fields[context.getString(R.string.sysinfo_field_device_name)])
        assertFalse(report.maskedText.contains(deviceName))
        assertTrue(report.fullText.contains(deviceName))
        assertTrue(report.hasSensitive)
    }

    @Test
    fun `redacted leaves the unavailable placeholder readable`() {
        val section = SystemInfoSection("Network", listOf("Local IP" to SYSTEM_INFO_UNAVAILABLE))

        assertEquals(section, section.redacted(listOf("Local IP")))
    }

    @Test
    fun `invoke masks sensitive extended fields in sections and maskedText while keeping fullText unmasked`() {
        val secretValue = "SHA256:sensitive-cert-hash"
        val publicValue = "enabled"
        val contributor = object : ExtendedDiagnosticsContributor {
            override fun sections(): List<ExtendedDiagnosticsSection> = listOf(
                ExtendedDiagnosticsSection(
                    title = "Extended Test",
                    fields = listOf(
                        ExtendedDiagnosticsField(label = "Public Flag", value = publicValue, sensitive = false),
                        ExtendedDiagnosticsField(label = "Signature SHA-256", value = secretValue, sensitive = true),
                    ),
                )
            )
        }
        val extendedUseCase = GatherSystemInfoUseCase(
            context,
            setOf(contributor),
            GatherCameraDiagnosticsUseCase(context, CameraHardwareDataSource(context)),
            BatteryDetailsCollector(context, DischargeRateBatteryRuntimeEstimator()),
            PlatformDetailsCollector(context),
            SensorsDiagnosticsCollector(context),
            MediaAudioDiagnosticsCollector(context),
        )

        val report = extendedUseCase()
        val extendedSection = report.sections.first { it.title == "Extended Test" }
        val fieldsByLabel = extendedSection.fields.toMap()

        assertTrue("hasSensitive must be true when a sensitive field is contributed", report.hasSensitive)
        assertEquals(publicValue, fieldsByLabel["Public Flag"])
        assertEquals(REDACTED, fieldsByLabel["Signature SHA-256"])
        assertTrue("maskedText must contain REDACTED placeholder", report.maskedText.contains(REDACTED))
        assertFalse("maskedText must not leak sensitive value", report.maskedText.contains(secretValue))
        assertTrue("fullText must include unmasked sensitive value", report.fullText.contains(secretValue))
    }

    @Test
    fun `invoke benchmark section formats throughput without stray tilde brackets`() {
        val summary = useCase().maskedText

        assertFalse("summary must not contain stray tilde in brackets '(~)'", summary.contains("(~)"))
    }

    @Test
    fun `invoke contains localized battery detail field headers`() {
        val batteryUseCase = gatherWith(BatteryBroadcastContext(context, batteryIntent()))
        val summary = batteryUseCase().maskedText

        listOf(
            R.string.sysinfo_field_battery_level,
            R.string.sysinfo_field_battery_status,
            R.string.sysinfo_field_battery_current,
            R.string.sysinfo_field_battery_power,
            R.string.sysinfo_field_battery_saver,
            R.string.sysinfo_field_battery_capacity_estimate,
            R.string.sysinfo_field_battery_charge_time,
            R.string.sysinfo_field_battery_discharge_time,
        ).forEach { resId ->
            val header = context.getString(resId)
            assertTrue("summary must contain battery header '$header'", summary.contains(header))
        }
    }

    @Test
    fun `invoke contains the extended metric field headers of the base sections`() {
        val summary = useCase().maskedText

        listOf(
            R.string.sysinfo_field_brand,
            R.string.sysinfo_field_form_factor,
            R.string.sysinfo_field_package_name,
            R.string.sysinfo_field_hw_features,
            R.string.sysinfo_field_first_day_of_week,
            R.string.sysinfo_field_uptime,
            R.string.sysinfo_field_webview,
            R.string.sysinfo_field_bench_cpu_single,
            R.string.sysinfo_field_bench_cpu_multi,
        ).forEach { resId ->
            val header = context.getString(resId)
            assertTrue("summary must contain extended field header '$header'", summary.contains(header))
        }
    }

    @Test
    fun `invoke contains the sensor and media sections with their key fields`() {
        val summary = useCase().maskedText

        listOf(
            R.string.sysinfo_field_sensors_count,
            R.string.sysinfo_field_sensors_key,
            R.string.sysinfo_field_drm_widevine,
            R.string.sysinfo_field_audio_outputs,
            R.string.sysinfo_field_audio_capabilities,
        ).forEach { resId ->
            val header = context.getString(resId)
            assertTrue("summary must contain field header '$header'", summary.contains(header))
        }
    }

    /** Answers the sticky battery lookup the way the system does on a device; Robolectric supplies none. */
    private class BatteryBroadcastContext(base: Context, private val battery: Intent) : ContextWrapper(base) {
        override fun registerReceiver(receiver: BroadcastReceiver?, filter: IntentFilter?): Intent? =
            if (receiver == null && filter?.hasAction(Intent.ACTION_BATTERY_CHANGED) == true) {
                battery
            } else {
                super.registerReceiver(receiver, filter)
            }
    }

    private fun batteryIntent(): Intent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
        putExtra(BatteryManager.EXTRA_LEVEL, BATTERY_LEVEL)
        putExtra(BatteryManager.EXTRA_SCALE, BATTERY_SCALE)
        putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
        putExtra(BatteryManager.EXTRA_PLUGGED, 0)
        putExtra(BatteryManager.EXTRA_VOLTAGE, BATTERY_VOLTAGE_MV)
    }

    private companion object {
        const val BATTERY_LEVEL = 80
        const val BATTERY_SCALE = 100
        const val BATTERY_VOLTAGE_MV = 4000
    }
}
