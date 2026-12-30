package com.sza.deviceinfo.domain.usecase

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.LocaleList
import android.os.Process
import android.os.StatFs
import android.os.UserManager
import android.provider.Settings
import android.text.format.DateFormat
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.annotation.StringRes
import com.sza.deviceinfo.BuildConfig
import com.sza.deviceinfo.R
import com.sza.deviceinfo.core.systeminfo.BatteryDetails
import com.sza.deviceinfo.core.systeminfo.BatteryDetailsCollector
import com.sza.deviceinfo.core.systeminfo.DEFAULT_COLLECTOR_TIMEOUT_MS
import com.sza.deviceinfo.core.systeminfo.ExtendedDiagnosticsField
import com.sza.deviceinfo.core.systeminfo.ExtendedDiagnosticsContributor
import com.sza.deviceinfo.core.systeminfo.ExtendedDiagnosticsSection
import com.sza.deviceinfo.core.systeminfo.MediaAudioDiagnosticsCollector
import com.sza.deviceinfo.core.systeminfo.PlatformDetailsCollector
import com.sza.deviceinfo.core.systeminfo.SYSTEM_INFO_STATUS_LABEL
import com.sza.deviceinfo.core.systeminfo.SYSTEM_INFO_UNAVAILABLE
import com.sza.deviceinfo.core.systeminfo.SensorsDiagnosticsCollector
import com.sza.deviceinfo.core.systeminfo.SystemInfoAccessClassifier
import com.sza.deviceinfo.core.systeminfo.SystemInfoBenchmark
import com.sza.deviceinfo.core.systeminfo.SystemInfoGroup
import com.sza.deviceinfo.core.systeminfo.SystemInfoReport
import com.sza.deviceinfo.core.systeminfo.SystemInfoSection
import com.sza.deviceinfo.core.systeminfo.boundedSystemInfoFields
import com.sza.deviceinfo.core.systeminfo.boundedSystemInfoSection
import com.sza.deviceinfo.core.systeminfo.formatBatteryCurrentMa
import com.sza.deviceinfo.core.systeminfo.readCpuInfo
import com.sza.deviceinfo.core.systeminfo.readSystemProperty
import com.sza.deviceinfo.core.systeminfo.redacted
import com.sza.deviceinfo.core.systeminfo.runBoundedCollector
import com.sza.deviceinfo.core.systeminfo.renderSystemInfo
import com.sza.deviceinfo.core.systeminfo.resolveSocName
import com.sza.deviceinfo.core.systeminfo.toSystemInfoSections
import com.sza.deviceinfo.util.dottedBuildNumber
import com.sza.deviceinfo.util.getPackageInfoCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Base-report fields masked until the confirmed full-report copy (SYSTEM-INFO-REPORT rule 2): local
 * network addresses and the names the owner or user typed. Keyed by section, since a label such as
 * "Name" is only sensitive where it names a person.
 */
private val SENSITIVE_BASE_FIELDS = mapOf(
    SystemInfoGroup.USER to listOf(R.string.sysinfo_field_user_name),
    SystemInfoGroup.NETWORK to listOf(
        R.string.sysinfo_field_net_ip,
        R.string.sysinfo_field_net_ipv6,
        R.string.sysinfo_field_net_dns,
    ),
    SystemInfoGroup.SYSTEM to listOf(R.string.sysinfo_field_device_name),
)

/**
 * Collects easy-to-obtain device, OS, application, memory, storage, display, locale and time
 * facts into one grouped, human-readable report.
 *
 * Section and field labels are localized. Each system source is read defensively: a
 * failing source yields "unknown", and a timed-out section remains visible as unavailable.
 * Called off the main thread by the screen that shows it.
 *
 * Differences from the FastMediaSorter original, each recorded where it applies: the capture screen's own camera
 * view is not a parameter, and the product-flavor row ("Edition") is not ported: the restricted build is told
 * apart by its seven extended diagnostics sections (S0009), which the public build does not carry.
 *
 * The SoC row falls back past the bare hardware token below API 31 (DEVINF-0139, see [resolveSocName]).
 *
 * The Build row shows the versionCode with dots (DEVINF-0091), where upstream prints the bare integer.
 *
 * The unknown fallback placeholder is localized via `R.string.sysinfo_value_unknown` (DEVINF-0142) and
 * passed to [SystemInfoSection.redacted] so unread sensitive fields stay readable instead of `[REDACTED]`.
 *
 * Battery current, power, and charge/discharge duration numerals format with Locale.US (DEVINF-0248),
 * where upstream uses Locale.getDefault(), so all Battery rows use Western ASCII digits and dot
 * decimals across every UI locale.
 */
class GatherSystemInfoUseCase internal constructor(
    private val context: Context,
    private val extendedDiagnosticsContributors: Set<ExtendedDiagnosticsContributor>,
    private val cameraDiagnostics: GatherCameraDiagnosticsUseCase,
    private val batteryDetails: BatteryDetailsCollector,
    private val platformDetails: PlatformDetailsCollector,
    private val sensorsDiagnostics: SensorsDiagnosticsCollector,
    private val mediaAudioDiagnostics: MediaAudioDiagnosticsCollector,
    private val collectorTimeoutMs: Long,
) {

    @Inject constructor(
        @ApplicationContext context: Context,
        extendedDiagnosticsContributors: Set<@JvmSuppressWildcards ExtendedDiagnosticsContributor>,
        cameraDiagnostics: GatherCameraDiagnosticsUseCase,
        batteryDetails: BatteryDetailsCollector,
        platformDetails: PlatformDetailsCollector,
        sensorsDiagnostics: SensorsDiagnosticsCollector,
        mediaAudioDiagnostics: MediaAudioDiagnosticsCollector,
    ) : this(
        context = context,
        extendedDiagnosticsContributors = extendedDiagnosticsContributors,
        cameraDiagnostics = cameraDiagnostics,
        batteryDetails = batteryDetails,
        platformDetails = platformDetails,
        sensorsDiagnostics = sensorsDiagnostics,
        mediaAudioDiagnostics = mediaAudioDiagnostics,
        collectorTimeoutMs = DEFAULT_COLLECTOR_TIMEOUT_MS,
    )

    /** The unmasked base sections and extended sections of the last read, so a partial refresh can merge into them. */
    private var cachedBase: List<SystemInfoSection>? = null
    private var cachedExtended: List<ExtendedDiagnosticsSection>? = null

    /** The full report, benchmarks included (the first read when the screen opens). */
    @Synchronized
    operator fun invoke(): SystemInfoReport = assemble(null)

    /**
     * DEVINF-0108: re-reads only [groups] and keeps every other section of the last read. The benchmarks run again
     * only when [SystemInfoGroup.BENCHMARKS] is named (the Re-run action); a refresh and a live tick leave them out.
     * Without a previous read it falls back to the full report.
     */
    @Synchronized
    fun refresh(groups: Set<SystemInfoGroup>): SystemInfoReport =
        if (cachedBase == null) assemble(null) else assemble(groups)

    private fun assemble(groups: Set<SystemInfoGroup>?): SystemInfoReport {
        val previousBase = cachedBase
        val fresh = buildSections(groups)
        val base = if (groups == null || previousBase == null) {
            fresh
        } else {
            val byGroup = fresh.associateBy { it.group }
            previousBase.map { old -> if (old.group in groups) byGroup[old.group] ?: old else old }
        }
        cachedBase = base
        // Collect each flavor-contributed source under its own timeout and exception boundary so one
        // hanging or throwing contributor degrades only its own slot, never the base report.
        val extended: List<ExtendedDiagnosticsSection> = cachedExtended.takeIf { groups != null }
            ?: extendedDiagnosticsContributors.flatMap { contributor ->
            val contributorName = contributor::class.java.simpleName.ifEmpty { "Extended diagnostics" }
            runBoundedCollector(
                name = contributorName,
                timeoutMs = collectorTimeoutMs,
                block = { contributor.sections() },
                onTimeout = {
                    listOf(
                        ExtendedDiagnosticsSection(
                            title = contributorName,
                            fields = listOf(
                                ExtendedDiagnosticsField(SYSTEM_INFO_STATUS_LABEL, SYSTEM_INFO_UNAVAILABLE)
                            ),
                        )
                    )
                },
                onError = { emptyList() },
            )
        }
        cachedExtended = extended
        val unreadValues = listOf(
            R.string.sysinfo_value_unknown,
            R.string.sysinfo_value_none,
            R.string.sysinfo_value_offline,
        ).map(::label).toSet()
        val maskedBase = base.map { section ->
            section.redacted(SENSITIVE_BASE_FIELDS[section.group].orEmpty().map(::label), unreadValues)
        }
        val maskedSections = maskedBase + extended.toSystemInfoSections(reveal = false)
        val fullSections = base + extended.toSystemInfoSections(reveal = true)
        val hasSensitive = maskedBase != base || extended.any { section -> section.fields.any { it.sensitive } }
        return SystemInfoReport(
            sections = maskedSections,
            maskedText = maskedSections.renderSystemInfo(),
            fullText = fullSections.renderSystemInfo(),
            hasSensitive = hasSensitive,
        )
    }

    private fun buildSections(only: Set<SystemInfoGroup>? = null): List<SystemInfoSection> {
        fun skipped(@StringRes res: Int, group: SystemInfoGroup) =
            SystemInfoSection(title = label(res), fields = emptyList(), group = group)
        fun fields(@StringRes res: Int, group: SystemInfoGroup, block: () -> List<Pair<String, String>>) =
            if (only != null && group !in only) skipped(res, group)
            else boundedSystemInfoFields(label(res), group, collectorTimeoutMs, block)
        fun section(@StringRes res: Int, group: SystemInfoGroup, block: () -> SystemInfoSection) =
            if (only != null && group !in only) skipped(res, group)
            else boundedSystemInfoSection(label(res), group, collectorTimeoutMs, block)
        return listOf(
            fields(R.string.sysinfo_section_device, SystemInfoGroup.DEVICE) {
                listOf(
                    label(R.string.sysinfo_field_manufacturer) to safe { sanitize(Build.MANUFACTURER) },
                    label(R.string.sysinfo_field_model) to safe { sanitize(Build.MODEL) },
                    label(R.string.sysinfo_field_product) to safe { sanitize(Build.PRODUCT, sanitize(Build.DEVICE)) },
                ) + platformDetails.extraDeviceFields()
            },
            fields(R.string.sysinfo_section_user, SystemInfoGroup.USER) {
                listOf(label(R.string.sysinfo_field_user_name) to safe { userName() }) +
                    platformDetails.extraUserFields()
            },
            fields(R.string.sysinfo_section_os, SystemInfoGroup.OS) {
                listOf(
                    label(R.string.sysinfo_field_android_version) to safe {
                        sanitize(Build.VERSION.RELEASE, Build.VERSION.SDK_INT.toString())
                    },
                    label(R.string.sysinfo_field_api_level) to safe { Build.VERSION.SDK_INT.toString() },
                ) + platformDetails.extraOsFields()
            },
            fields(R.string.sysinfo_section_app, SystemInfoGroup.APP) {
                listOf(
                    label(R.string.sysinfo_field_app_version) to safe { BuildConfig.VERSION_NAME },
                    label(R.string.sysinfo_field_build) to safe { dottedBuildNumber(BuildConfig.VERSION_CODE.toLong()) },
                ) + platformDetails.extraAppFields()
            },
            fields(R.string.sysinfo_section_hardware, SystemInfoGroup.HARDWARE, ::hardwareFields),
            section(R.string.sysinfo_section_sensors, SystemInfoGroup.SENSORS, sensorsDiagnostics::collectSection),
            section(R.string.sysinfo_section_cameras, SystemInfoGroup.CAMERAS, ::cameraSection),
            section(
                R.string.sysinfo_section_media_audio,
                SystemInfoGroup.MEDIA_AUDIO,
                mediaAudioDiagnostics::collectSection,
            ),
            fields(R.string.sysinfo_section_battery, SystemInfoGroup.BATTERY, ::batteryFields),
            fields(R.string.sysinfo_section_memory, SystemInfoGroup.MEMORY, ::memoryFields),
            fields(R.string.sysinfo_section_storage, SystemInfoGroup.STORAGE, ::storageFields),
            fields(R.string.sysinfo_section_network, SystemInfoGroup.NETWORK, ::networkFields),
            fields(R.string.sysinfo_section_display, SystemInfoGroup.DISPLAY, ::displayFields),
            fields(R.string.sysinfo_section_locale, SystemInfoGroup.LOCALE) {
                listOf(label(R.string.sysinfo_field_locale_current) to safe { Locale.getDefault().toLanguageTag() }) +
                    platformDetails.extraLocaleFields()
            },
            fields(R.string.sysinfo_section_time, SystemInfoGroup.TIME) {
                listOf(
                    label(R.string.sysinfo_field_time_current) to safe { currentTime() },
                    label(R.string.sysinfo_field_timezone) to safe { timezone() },
                ) + platformDetails.extraTimeFields()
            },
            fields(R.string.sysinfo_section_system, SystemInfoGroup.SYSTEM, ::systemFields),
            fields(R.string.sysinfo_section_benchmark, SystemInfoGroup.BENCHMARKS, ::benchmarkFields),
        )
    }

    /**
     * A refused camera read degrades to an empty section, which the formatter drops entirely.
     * The upstream section appends the capture screen's own view of the camera tree after the platform
     * view; DeviceInfo has no capture screen, so only the platform view is read.
     */
    private fun cameraSection(): SystemInfoSection = SystemInfoSection(
        title = label(R.string.sysinfo_section_cameras),
        fields = safeList { cameraDiagnostics().fields }.orEmpty(),
        group = SystemInfoGroup.CAMERAS,
    )

    private fun benchmarkFields(): List<Pair<String, String>> = safeList {
        val mem = SystemInfoBenchmark.measureMemoryThroughputMbps()
        val (write, read) = SystemInfoBenchmark.measureStorageThroughputMbps(context.cacheDir)
        val cpuSingle = SystemInfoBenchmark.measureCpuSingleThreadMops()
        val cpuMulti = SystemInfoBenchmark.measureCpuMultiThreadMops()
        listOf(
            label(R.string.sysinfo_field_bench_memory) to formatMbps(mem),
            label(R.string.sysinfo_field_bench_storage_write) to formatMbps(write),
            label(R.string.sysinfo_field_bench_storage_read) to formatMbps(read),
            label(R.string.sysinfo_field_bench_cpu_single) to formatMops(cpuSingle, unknown()),
            label(R.string.sysinfo_field_bench_cpu_multi) to formatMops(cpuMulti, unknown()),
        )
    } ?: listOf(label(R.string.sysinfo_field_bench_memory) to unknown())

    private fun formatMbps(value: Double): String =
        if (value < 0) unknown() else String.format(Locale.US, "~%.0f MB/s", value)

    private fun systemFields(): List<Pair<String, String>> = safeList {
        listOf(
            label(R.string.sysinfo_field_locales) to safe { localesList() },
            label(R.string.sysinfo_field_hour_format) to safe { hourFormat() },
            label(R.string.sysinfo_field_boot_count) to safe { bootCount() },
            label(R.string.sysinfo_field_security_patch) to safe { sanitize(Build.VERSION.SECURITY_PATCH) },
            label(R.string.sysinfo_field_fingerprint) to safe { sanitize(Build.FINGERPRINT) },
            label(R.string.sysinfo_field_tags) to safe { sanitize(Build.TAGS) },
            label(R.string.sysinfo_field_build_type) to safe { sanitize(Build.TYPE) },
            label(R.string.sysinfo_field_installer) to safe { installerName() },
            label(R.string.sysinfo_field_first_install) to safe { formatTime(packageInfo().firstInstallTime) },
            label(R.string.sysinfo_field_last_update) to safe { formatTime(packageInfo().lastUpdateTime) },
            label(R.string.sysinfo_field_device_name) to safe { deviceName() },
            label(R.string.sysinfo_field_input_method) to safe { inputMethodId() },
        ) + platformDetails.extraSystemFields()
    } ?: listOf(label(R.string.sysinfo_field_fingerprint) to unknown())

    private fun localesList(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val list = LocaleList.getDefault()
            (0 until list.size()).joinToString(", ") { list.get(it).toLanguageTag() }
        } else {
            Locale.getDefault().toLanguageTag()
        }

    private fun bootCount(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
                .takeIf { it >= 0 }?.toString() ?: unknown()
        } else {
            unknown()
        }

    private fun installerName(): String {
        val pm = context.packageManager
        val pkg = context.packageName
        val name = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            pm.getInstallSourceInfo(pkg).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            pm.getInstallerPackageName(pkg)
        }
        return sanitize(name)
    }

    private fun deviceName(): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N_MR1) {
            sanitize(Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME))
        } else {
            unknown()
        }

    private fun inputMethodId(): String =
        sanitize(Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD))

    private fun packageInfo() = context.packageManager.getPackageInfoCompat(context.packageName)

    private fun formatTime(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))

    private fun hardwareFields(): List<Pair<String, String>> = safeList {
        listOf(
            label(R.string.sysinfo_field_cpu_cores) to Runtime.getRuntime().availableProcessors().toString(),
            label(R.string.sysinfo_field_abis) to safe { Build.SUPPORTED_ABIS.joinToString(", ") },
            label(R.string.sysinfo_field_soc) to safe { socName() },
            label(R.string.sysinfo_field_kernel) to safe { sanitize(System.getProperty("os.version")) },
            label(R.string.sysinfo_field_gles) to safe { glEsVersion() },
            label(R.string.sysinfo_field_max_heap) to formatBytes(Runtime.getRuntime().maxMemory()),
            label(R.string.sysinfo_field_process_bits) to safe { processBits() },
        ) + platformDetails.extraHardwareFields()
    } ?: listOf(label(R.string.sysinfo_field_cpu_cores) to unknown())

    private fun socName(): String {
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        return sanitize(
            resolveSocName(
                socManufacturer = if (modern) Build.SOC_MANUFACTURER else null,
                socModel = if (modern) Build.SOC_MODEL else null,
                hardware = Build.HARDWARE,
                property = ::readSystemProperty,
                cpuInfo = ::readCpuInfo,
            ),
        )
    }

    private fun glEsVersion(): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        return sanitize(am.deviceConfigurationInfo.glEsVersion)
    }

    /**
     * The sticky battery broadcast gives the base fields; current, power, battery saver, estimated
     * capacity, charge time, time remaining, cycle count, charging mode, charge counter and average
     * current come from [BatteryDetailsCollector], and a reading it cannot take shows as unavailable.
     */
    private fun batteryFields(): List<Pair<String, String>> = safeList {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?: return@safeList listOf(
                label(R.string.sysinfo_field_battery_level) to unknown(),
                label(R.string.sysinfo_field_battery_current) to label(R.string.sysinfo_battery_unavailable),
                label(R.string.sysinfo_field_battery_power) to label(R.string.sysinfo_battery_unavailable),
                label(R.string.sysinfo_field_battery_saver) to label(R.string.sysinfo_battery_unavailable),
                label(R.string.sysinfo_field_battery_capacity_estimate) to label(R.string.sysinfo_battery_unavailable),
                label(R.string.sysinfo_field_battery_charge_time) to label(R.string.sysinfo_battery_unavailable),
                label(R.string.sysinfo_field_battery_discharge_time) to label(R.string.sysinfo_battery_unavailable),
            )
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val pct = if (level >= 0 && scale > 0) "${level * 100 / scale}%" else unknown()
        val temp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val tempStr = if (temp != Int.MIN_VALUE) String.format(Locale.US, "%.1f °C", temp / 10.0) else unknown()
        val voltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val details = runCatching { batteryDetails.read() }.getOrNull()
        val unavailable = label(R.string.sysinfo_battery_unavailable)
        fun formatBatteryDuration(millis: Long?): String = formatBatteryDurationText(
            template = context.getString(R.string.sysinfo_battery_duration),
            millis = millis,
            unavailable = unavailable,
        )
        val current = details?.currentMicroamps?.let(::formatBatteryCurrentMa) ?: unavailable
        val power = details?.powerWatts?.let(::formatBatteryPowerW) ?: unavailable
        val capacity = details?.estimatedCapacityMilliampHours?.let { "~$it mAh" } ?: unavailable
        val saver = when (details?.powerSaveMode) {
            true -> label(R.string.sysinfo_battery_saver_on)
            false -> label(R.string.sysinfo_battery_saver_off)
            null -> unavailable
        }
        listOf(
            label(R.string.sysinfo_field_battery_level) to pct,
            label(R.string.sysinfo_field_battery_status) to batteryStatus(intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)),
            label(R.string.sysinfo_field_battery_plug) to batteryPlug(intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, -1)),
            label(R.string.sysinfo_field_battery_health) to batteryHealth(intent.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)),
            label(R.string.sysinfo_field_battery_temperature) to tempStr,
            label(R.string.sysinfo_field_battery_voltage) to (if (voltage >= 0) "$voltage mV" else unknown()),
            label(R.string.sysinfo_field_battery_technology) to sanitize(intent.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)),
            label(R.string.sysinfo_field_battery_current) to current,
            label(R.string.sysinfo_field_battery_power) to power,
            label(R.string.sysinfo_field_battery_saver) to saver,
            label(R.string.sysinfo_field_battery_capacity_estimate) to capacity,
            label(R.string.sysinfo_field_battery_charge_time) to formatBatteryDuration(details?.chargeTimeMillis),
            label(R.string.sysinfo_field_battery_discharge_time) to dischargeTimeText(
                details,
                label(R.string.sysinfo_battery_on_external_power),
                ::formatBatteryDuration
            ),
        ) + platformDetails.extraBatteryFields(details, unavailable)
    } ?: listOf(label(R.string.sysinfo_field_battery_level) to unknown())

    private fun batteryStatus(value: Int): String = when (value) {
        BatteryManager.BATTERY_STATUS_CHARGING -> label(R.string.sysinfo_battery_status_charging)
        BatteryManager.BATTERY_STATUS_DISCHARGING -> label(R.string.sysinfo_battery_status_discharging)
        BatteryManager.BATTERY_STATUS_FULL -> label(R.string.sysinfo_battery_status_full)
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> label(R.string.sysinfo_battery_status_not_charging)
        else -> unknown()
    }

    private fun batteryPlug(value: Int): String = when (value) {
        BatteryManager.BATTERY_PLUGGED_AC -> "AC"
        BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> label(R.string.sysinfo_battery_plug_wireless)
        0 -> label(R.string.sysinfo_battery_plug_none)
        else -> unknown()
    }

    private fun batteryHealth(value: Int): String = when (value) {
        BatteryManager.BATTERY_HEALTH_GOOD -> label(R.string.sysinfo_battery_health_good)
        BatteryManager.BATTERY_HEALTH_OVERHEAT -> label(R.string.sysinfo_battery_health_overheat)
        BatteryManager.BATTERY_HEALTH_DEAD -> label(R.string.sysinfo_battery_health_dead)
        BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> label(R.string.sysinfo_battery_health_over_voltage)
        BatteryManager.BATTERY_HEALTH_COLD -> label(R.string.sysinfo_battery_health_cold)
        else -> unknown()
    }

    private fun networkFields(): List<Pair<String, String>> = safeList {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val active = cm.activeNetwork
        val caps = active?.let { cm.getNetworkCapabilities(it) }
        val transport = when {
            caps == null -> label(R.string.sysinfo_value_none)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> label(R.string.sysinfo_value_cellular)
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> label(R.string.sysinfo_value_other)
        }
        val vpn = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true
        listOf(
            label(R.string.sysinfo_field_net_transport) to transport,
            label(R.string.sysinfo_field_net_metered) to yesNo(cm.isActiveNetworkMetered),
            label(R.string.sysinfo_field_net_vpn) to yesNo(vpn),
            label(R.string.sysinfo_field_net_airplane) to safe {
                onOff(Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1)
            },
            label(R.string.sysinfo_field_net_ip) to safe { platformDetails.localIpv4Addresses() },
        ) + platformDetails.extraNetworkFields()
    } ?: listOf(label(R.string.sysinfo_field_net_transport) to unknown())

    private fun onOff(value: Boolean): String =
        label(if (value) R.string.sysinfo_value_on else R.string.sysinfo_value_off)

    private fun hourFormat(): String = label(
        if (DateFormat.is24HourFormat(context)) R.string.sysinfo_value_hours_24 else R.string.sysinfo_value_hours_12,
    )

    private fun processBits(): String =
        label(if (Process.is64Bit()) R.string.sysinfo_value_bits_64 else R.string.sysinfo_value_bits_32)

    private fun memoryFields(): List<Pair<String, String>> = safeList {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        listOf(
            label(R.string.sysinfo_field_ram_total) to formatBytes(info.totalMem),
            label(R.string.sysinfo_field_ram_available) to formatBytes(info.availMem),
        ) + platformDetails.extraMemoryFields()
    } ?: listOf(label(R.string.sysinfo_field_ram_total) to unknown())

    private fun storageFields(): List<Pair<String, String>> = safeList {
        val stat = StatFs(Environment.getExternalStorageDirectory().absolutePath)
        val total = stat.blockCountLong * stat.blockSizeLong
        val available = stat.availableBlocksLong * stat.blockSizeLong
        listOf(
            label(R.string.sysinfo_field_storage_total) to formatBytes(total),
            label(R.string.sysinfo_field_storage_available) to formatBytes(available),
        ) + platformDetails.extraStorageFields()
    } ?: listOf(label(R.string.sysinfo_field_storage_total) to unknown())

    private fun displayFields(): List<Pair<String, String>> = safeList {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()

        @Suppress("DEPRECATION")
        val display = wm.defaultDisplay
        @Suppress("DEPRECATION")
        display.getMetrics(metrics)
        val config = context.resources.configuration
        listOf(
            label(R.string.sysinfo_field_resolution) to "${metrics.widthPixels}x${metrics.heightPixels} px",
            label(R.string.sysinfo_field_density) to "${metrics.density} (${metrics.densityDpi} dpi)",
            label(R.string.sysinfo_field_refresh_rate) to safe { String.format(Locale.US, "%.0f Hz", display.refreshRate) },
            label(R.string.sysinfo_field_hdr) to safe { hdrSupport(display) },
            label(R.string.sysinfo_field_wide_gamut) to safe { wideGamut(display) },
            label(R.string.sysinfo_field_dark_mode) to safe {
                yesNo((config.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)
            },
            label(R.string.sysinfo_field_font_scale) to safe { config.fontScale.toString() },
            label(R.string.sysinfo_field_orientation) to safe { orientation(config.orientation) },
            label(R.string.sysinfo_field_smallest_width) to safe { "${config.smallestScreenWidthDp} dp" },
            label(R.string.sysinfo_field_display_count) to safe { displayCount() },
        ) + platformDetails.extraDisplayFields(display, metrics)
    } ?: listOf(label(R.string.sysinfo_field_resolution) to unknown())

    @Suppress("DEPRECATION")
    private fun hdrSupport(display: android.view.Display): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            val types = display.hdrCapabilities?.supportedHdrTypes
            if (types != null && types.isNotEmpty()) {
                String.format(Locale.US, context.getString(R.string.sysinfo_value_type_count), types.size)
            } else {
                label(R.string.sysinfo_value_none)
            }
        } else {
            unknown()
        }

    private fun wideGamut(display: android.view.Display): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) yesNo(display.isWideColorGamut) else unknown()

    private fun orientation(value: Int): String = when (value) {
        Configuration.ORIENTATION_PORTRAIT -> label(R.string.sysinfo_value_portrait)
        Configuration.ORIENTATION_LANDSCAPE -> label(R.string.sysinfo_value_landscape)
        else -> unknown()
    }

    private fun displayCount(): String {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        return dm.displays.size.toString()
    }

    private fun yesNo(value: Boolean): String =
        label(if (value) R.string.sysinfo_value_yes else R.string.sysinfo_value_no)

    // getUserName throws SecurityException on API 31+ for an app holding none of the privileged user
    // permissions. The only call site wraps it in safe { }, which classifies that denial and reports the
    // field as unknown - the report loses one line, nothing crashes.
    @SuppressLint("MissingPermission")
    private fun userName(): String {
        val um = context.getSystemService(Context.USER_SERVICE) as UserManager
        return sanitize(um.userName)
    }

    private fun currentTime(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun timezone(): String {
        val tz = TimeZone.getDefault()
        val offsetMinutes = tz.getOffset(System.currentTimeMillis()) / 60000
        val sign = if (offsetMinutes >= 0) "+" else "-"
        val abs = kotlin.math.abs(offsetMinutes)
        val offset = String.format(Locale.US, "%s%02d:%02d", sign, abs / 60, abs % 60)
        return "${tz.id} (UTC$offset)"
    }

    private fun formatBytes(bytes: Long): String {
        val gb = bytes / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.2f GB", gb)
    }

    private fun sanitize(value: String?, fallback: String = unknown()): String =
        value?.takeIf { it.isNotBlank() } ?: fallback

    private fun label(@StringRes resId: Int): String = context.getString(resId)
    private fun unknown(): String = label(R.string.sysinfo_value_unknown)

    private inline fun safe(block: () -> String): String = try {
        block()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        if (SystemInfoAccessClassifier.isExpectedAccessDenial(e)) {
            Timber.i("System info: device field unavailable on this device (${e.javaClass.simpleName})")
        } else {
            Timber.w(e, "System info: failed to read a device field")
        }
        unknown()
    }

    private inline fun safeList(block: () -> List<Pair<String, String>>): List<Pair<String, String>>? = try {
        block()
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        if (SystemInfoAccessClassifier.isExpectedAccessDenial(e)) {
            Timber.i("System info: device section unavailable on this device (${e.javaClass.simpleName})")
        } else {
            Timber.w(e, "System info: failed to read a device section")
        }
        null
    }
}

/** Kept outside the use case, as upstream keeps it: the class is already large. */
private fun dischargeTimeText(details: BatteryDetails?, onExternalPower: String, format: (Long?) -> String): String =
    if (details?.isOnExternalPower == true) onExternalPower else format(details?.dischargeTimeMillis)

private fun formatMops(value: Double, unknownLabel: String): String =
    if (value < 0) unknownLabel else String.format(Locale.US, "~%.0f MOPS", value)

/**
 * Formats battery power in watts using [Locale.US] so all Battery telemetry rows keep Western
 * ASCII digits and dot decimals across every UI locale (DEVINF-0248).
 */
internal fun formatBatteryPowerW(watts: Double): String =
    String.format(Locale.US, "%.2f W", watts)

/**
 * Formats a battery charge or discharge duration against a localized unit template while keeping
 * Western ASCII digits via [Locale.US] so Arabic/Indic locales do not mix numeral scripts with
 * adjacent Battery measurements (DEVINF-0248).
 */
internal fun formatBatteryDurationText(template: String, millis: Long?, unavailable: String): String {
    if (millis == null || millis <= 0L) return unavailable
    val minutes = TimeUnit.MILLISECONDS.toMinutes(millis)
    val hours = TimeUnit.MINUTES.toHours(minutes)
    val remainingMinutes = minutes - TimeUnit.HOURS.toMinutes(hours)
    return "~${String.format(Locale.US, template, hours, remainingMinutes)}"
}
