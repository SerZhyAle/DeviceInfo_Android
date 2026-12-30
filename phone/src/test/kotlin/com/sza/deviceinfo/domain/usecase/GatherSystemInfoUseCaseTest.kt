package com.sza.deviceinfo.domain.usecase

import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.camera2.CameraMetadata
import android.os.BatteryManager
import android.os.Environment
import java.util.Locale
import java.util.TimeZone
import android.provider.Settings
import com.sza.deviceinfo.BuildConfig
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.systeminfo.BatteryDetails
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
import com.sza.deviceinfo.core.systeminfo.formatBatteryCurrentMa
import com.sza.deviceinfo.core.systeminfo.redacted
import com.sza.deviceinfo.data.camera.CameraHardwareDataSource
import com.sza.deviceinfo.data.repository.DischargeRateBatteryRuntimeEstimator
import com.sza.deviceinfo.domain.model.CameraHardwareEntry
import com.sza.deviceinfo.ui.systeminfo.helpers.SYSTEM_INFO_LIVE_GROUPS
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
    fun `redacted leaves a localized unread placeholder readable`() {
        val localizedUnknown = "Невідомо"
        val section = SystemInfoSection("Network", listOf("Local IP" to localizedUnknown))

        assertEquals(section, section.redacted(listOf("Local IP"), setOf(localizedUnknown)))
    }

    @Test
    fun `hardware fields localize thermal status and unknown fallback in uk and ru locales`() {
        listOf("uk" to "Норма", "ru" to "Норма").forEach { (tag, expectedNormal) ->
            val config = Configuration(context.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            }
            val localizedContext = context.createConfigurationContext(config)
            val fields = PlatformDetailsCollector(localizedContext).extraHardwareFields().toMap()
            val thermalStatus = fields[localizedContext.getString(R.string.sysinfo_field_thermal_status)]
            val thermalHeadroom = fields[localizedContext.getString(R.string.sysinfo_field_thermal_headroom)]
            val expectedUnknown = localizedContext.getString(R.string.sysinfo_value_unknown)

            assertEquals("thermal status in $tag", expectedNormal, thermalStatus)
            assertEquals("thermal headroom fallback in $tag", expectedUnknown, thermalHeadroom)
            assertFalse("thermal status must not be raw None in $tag", thermalStatus == "None")
            assertFalse("thermal headroom must not be raw unknown in $tag", thermalHeadroom == "unknown")
        }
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

    @Test
    fun `battery telemetry keeps Western digits and dot decimals under ar and ru locales`() {
        val previousDefault = Locale.getDefault()
        val sampleDetails = BatteryDetails(
            currentMicroamps = -900,
            powerWatts = -3.87,
            chargeTimeMillis = 8_100_000L,
            dischargeTimeMillis = null,
            powerSaveMode = false,
            estimatedCapacityMilliampHours = 4502,
            chargeCounterMilliampHours = 4412,
            cycleCount = 0,
            averageCurrentMicroamps = -100,
        )
        try {
            listOf(
                "ar" to "~2 س 15 د",
                "ru" to "~2 ч 15 мин",
            ).forEach { (tag, expectedDuration) ->
                val locale = Locale.forLanguageTag(tag)
                Locale.setDefault(locale)
                val config = Configuration(context.resources.configuration).apply {
                    setLocale(locale)
                }
                val localizedContext = context.createConfigurationContext(config)
                val avgField = PlatformDetailsCollector(localizedContext)
                    .extraBatteryFields(sampleDetails, "unavailable")
                    .toMap()[localizedContext.getString(R.string.sysinfo_field_battery_current_avg)]

                assertEquals("current in $tag", "-0.9 mA", formatBatteryCurrentMa(-900))
                assertEquals("power in $tag", "-3.87 W", formatBatteryPowerW(-3.87))
                assertEquals("zero power in $tag", "0.00 W", formatBatteryPowerW(0.0))
                assertEquals("avg current in $tag", "-0.1 mA", avgField)
                assertEquals(
                    "duration in $tag",
                    expectedDuration,
                    formatBatteryDurationText(
                        localizedContext.getString(R.string.sysinfo_battery_duration),
                        8_100_000L,
                        "unavailable",
                    ),
                )
            }
        } finally {
            Locale.setDefault(previousDefault)
        }
    }

    @Test
    fun `live update groups include Time alongside fast-changing groups and exclude benchmarks`() {
        assertEquals(
            setOf(
                SystemInfoGroup.BATTERY,
                SystemInfoGroup.MEMORY,
                SystemInfoGroup.NETWORK,
                SystemInfoGroup.SENSORS,
                SystemInfoGroup.TIME,
            ),
            SYSTEM_INFO_LIVE_GROUPS,
        )
        assertFalse(SystemInfoGroup.BENCHMARKS in SYSTEM_INFO_LIVE_GROUPS)
    }

    @Test
    fun `refresh with live update groups re-reads Time section while keeping cached non-live groups`() {
        val previousTimeZone = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            Settings.Global.putString(context.contentResolver, Settings.Global.DEVICE_NAME, "Initial Device")

            val initial = useCase()
            val initialTimeFields = initial.sections.single { it.group == SystemInfoGroup.TIME }.fields.toMap()
            val initialBenchmarks = initial.sections.single { it.group == SystemInfoGroup.BENCHMARKS }.fields
            assertTrue(initialTimeFields.containsKey(context.getString(R.string.sysinfo_field_time_current)))
            assertEquals("UTC (UTC+00:00)", initialTimeFields[context.getString(R.string.sysinfo_field_timezone)])
            assertTrue(initialTimeFields.containsKey(context.getString(R.string.sysinfo_field_uptime)))
            assertTrue(initialTimeFields.containsKey(context.getString(R.string.sysinfo_field_awake_deep_sleep)))
            assertTrue(initialTimeFields.containsKey(context.getString(R.string.sysinfo_field_auto_time)))
            assertTrue(initial.fullText.contains("Initial Device"))

            TimeZone.setDefault(TimeZone.getTimeZone("GMT+02:00"))
            Settings.Global.putString(context.contentResolver, Settings.Global.DEVICE_NAME, "Changed Device")

            val refreshed = useCase.refresh(SYSTEM_INFO_LIVE_GROUPS)
            val refreshedTimeFields = refreshed.sections.single { it.group == SystemInfoGroup.TIME }.fields.toMap()
            val refreshedBenchmarks = refreshed.sections.single { it.group == SystemInfoGroup.BENCHMARKS }.fields

            assertEquals("GMT+02:00 (UTC+02:00)", refreshedTimeFields[context.getString(R.string.sysinfo_field_timezone)])
            assertTrue(refreshed.fullText.contains("Initial Device"))
            assertFalse(refreshed.fullText.contains("Changed Device"))
            assertEquals(initialBenchmarks, refreshedBenchmarks)
        } finally {
            TimeZone.setDefault(previousTimeZone)
        }
    }

    @Test
    fun `camera diagnostics localize row prefixes and values while keeping technical codes`() {
        val entries = listOf(
            CameraHardwareEntry(
                cameraId = "2",
                lensFacing = CameraMetadata.LENS_FACING_FRONT,
                minFocusDistanceDiopters = 0f,
                hardwareLevel = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED,
                flashAvailable = false,
                opticalStabilization = false,
                videoStabilization = false,
                supportsRaw = true,
                supportsTenBitDynamicRange = false,
            ),
            CameraHardwareEntry(
                cameraId = "3",
                logicalParentId = "0",
                lensFacing = CameraMetadata.LENS_FACING_BACK,
                hardwareLevel = CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_FULL,
                opticalStabilization = true,
                videoStabilization = true,
            ),
        )
        val rawEnglishWords = setOf("unknown", "yes", "no", "none", "front", "back", "LIMITED", "FULL", "fixed focus")

        listOf(
            Triple("ru", "фронтальная", "Ограниченный"),
            Triple("uk", "фронтальна", "Обмежений"),
        ).forEach { (tag, expectedFront, expectedLimited) ->
            val config = Configuration(context.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            }
            val localizedContext = context.createConfigurationContext(config)
            val section = GatherCameraDiagnosticsUseCase(
                localizedContext,
                CameraHardwareDataSource(localizedContext),
            ).buildSection(entries)
            val byLabel = section.fields.toMap()
            val cameraWord = localizedContext.getString(R.string.sysinfo_field_camera_id)
            val numberWord = localizedContext.getString(R.string.sysinfo_field_camera_number)
            val facingWord = localizedContext.getString(R.string.sysinfo_field_camera_facing)
            val hwLevelWord = localizedContext.getString(R.string.sysinfo_field_camera_hw_level)
            val flashWord = localizedContext.getString(R.string.sysinfo_field_camera_flash)
            val stabWord = localizedContext.getString(R.string.sysinfo_field_camera_stabilization)
            val capsWord = localizedContext.getString(R.string.sysinfo_field_camera_capabilities)
            val focusWord = localizedContext.getString(R.string.sysinfo_field_camera_focus_distance)
            val yesWord = localizedContext.getString(R.string.sysinfo_value_yes)
            val noWord = localizedContext.getString(R.string.sysinfo_value_no)
            val noneWord = localizedContext.getString(R.string.sysinfo_value_none)
            val unknownWord = localizedContext.getString(R.string.sysinfo_value_unknown)
            val fixedFocusWord = localizedContext.getString(R.string.sysinfo_camera_fixed_focus)

            assertTrue("camera 2 prefix in $tag", byLabel.containsKey("$cameraWord 2 - $numberWord"))
            assertEquals(expectedFront, byLabel["$cameraWord 2 - $facingWord"])
            assertEquals(expectedLimited, byLabel["$cameraWord 2 - $hwLevelWord"])
            assertEquals(noWord, byLabel["$cameraWord 2 - $flashWord"])
            assertEquals(noneWord, byLabel["$cameraWord 2 - $stabWord"])
            assertEquals(fixedFocusWord, byLabel["$cameraWord 2 - $focusWord"])
            assertEquals(unknownWord, byLabel["$cameraWord 2 - ${localizedContext.getString(R.string.sysinfo_field_camera_sensor)}"])
            val caps = byLabel["$cameraWord 2 - $capsWord"].orEmpty()
            assertTrue("RAW stays intact in $tag: $caps", caps.contains("RAW:"))
            assertTrue("yes/no localized in $tag: $caps", caps.contains(yesWord) && caps.contains(noWord))

            val backWord = localizedContext.getString(R.string.sysinfo_camera_facing_back)
            val fullWord = localizedContext.getString(R.string.sysinfo_camera_hw_level_full)
            assertEquals(backWord, byLabel["$cameraWord 0/3 - $facingWord"])
            assertEquals(fullWord, byLabel["$cameraWord 0/3 - $hwLevelWord"])
            assertEquals("OIS + EIS", byLabel["$cameraWord 0/3 - $stabWord"])

            section.fields.forEach { (label, value) ->
                assertFalse("no bare [2] prefix in $tag: $label", label.startsWith("[2]"))
                assertFalse("no bare [0/3] prefix in $tag: $label", label.startsWith("[0/3]"))
                rawEnglishWords.forEach { word ->
                    assertFalse("raw '$word' leaked in $tag ($label = $value)", value == word)
                }
            }
        }
    }

    @Test
    fun `storage volume states and base report sections localize in ru and uk`() {
        listOf("ru", "uk").forEach { tag ->
            val config = Configuration(context.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(tag))
            }
            val localizedContext = context.createConfigurationContext(config)
            val collector = PlatformDetailsCollector(localizedContext)

            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_volume_mounted),
                collector.storageVolumeState(Environment.MEDIA_MOUNTED),
            )
            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_volume_mounted_ro),
                collector.storageVolumeState(Environment.MEDIA_MOUNTED_READ_ONLY),
            )
            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_volume_unmounted),
                collector.storageVolumeState(Environment.MEDIA_UNMOUNTED),
            )
            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_volume_removed),
                collector.storageVolumeState(Environment.MEDIA_REMOVED),
            )
            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_volume_checking),
                collector.storageVolumeState(Environment.MEDIA_CHECKING),
            )
            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_volume_unmountable),
                collector.storageVolumeState(Environment.MEDIA_UNMOUNTABLE),
            )
            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_unknown),
                collector.storageVolumeState(Environment.MEDIA_UNKNOWN),
            )

            val report = gatherWith(localizedContext)()
            val deviceFields = report.sections.single { it.group == SystemInfoGroup.DEVICE }.fields.toMap()
            val osFields = report.sections.single { it.group == SystemInfoGroup.OS }.fields.toMap()
            val storageFields = report.sections.single { it.group == SystemInfoGroup.STORAGE }.fields.toMap()
            val displayFields = report.sections.single { it.group == SystemInfoGroup.DISPLAY }.fields.toMap()
            val systemFields = report.sections.single { it.group == SystemInfoGroup.SYSTEM }.fields.toMap()

            assertEquals(
                localizedContext.getString(R.string.sysinfo_value_phone),
                deviceFields[localizedContext.getString(R.string.sysinfo_field_form_factor)],
            )
            val mpc = osFields[localizedContext.getString(R.string.sysinfo_field_media_perf_class)]
            assertFalse("media perf class must not be raw none in $tag", mpc == "none")
            val dataPart = storageFields[localizedContext.getString(R.string.sysinfo_field_storage_data_partition)].orEmpty()
            assertFalse("data partition must not use raw 'free' in $tag: $dataPart", dataPart.contains(" free "))
            val enc = storageFields[localizedContext.getString(R.string.sysinfo_field_storage_encryption)]
            assertFalse("encryption must not be raw yes/no in $tag", enc == "yes" || enc == "no")
            val darkMode = displayFields[localizedContext.getString(R.string.sysinfo_field_dark_mode)]
            assertFalse("dark mode must not be raw yes/no in $tag", darkMode == "yes" || darkMode == "no")
            val hourFmt = systemFields[localizedContext.getString(R.string.sysinfo_field_hour_format)]
            assertFalse("hour format must not be raw 12h/24h in $tag", hourFmt == "12h" || hourFmt == "24h")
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
