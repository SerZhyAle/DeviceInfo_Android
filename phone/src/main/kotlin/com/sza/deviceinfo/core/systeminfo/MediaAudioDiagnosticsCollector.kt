package com.sza.deviceinfo.core.systeminfo

import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaDrm
import android.os.Build
import androidx.annotation.StringRes
import com.sza.deviceinfo.R
import dagger.hilt.android.qualifiers.ApplicationContext
import timber.log.Timber
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

/**
 * Collects Widevine DRM level, video and audio decoder capabilities, and audio output / spatial /
 * low-latency capabilities for the System info `Media & Audio` section.
 *
 * DEVINF-0147 deliberate difference from upstream: [deviceTypeName] maps additional Android output
 * device types (including [AudioDeviceInfo.TYPE_TELEPHONY] = 18, reported on Android 9 as
 * `Other(18)`) and formats unrecognized types as `Other ($type)` with a space before the code.
 *
 * DEVINF-0244 deliberate difference from upstream: the codec row is labelled "Video codecs" because
 * it lists software decoders too, every codec stands on its own line so a name is never split on a
 * narrow screen, and an "Audio codecs" row is added.
 */
class MediaAudioDiagnosticsCollector @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun collectSection(): SystemInfoSection {
        val fields = listOf(
            label(R.string.sysinfo_field_drm_widevine) to safe { widevineInfo() },
            label(R.string.sysinfo_field_video_codecs) to safe { videoCodecs() },
            label(R.string.sysinfo_field_audio_codecs) to safe { audioCodecs() },
            label(R.string.sysinfo_field_audio_outputs) to safe { audioOutputs() },
            label(R.string.sysinfo_field_audio_ringer) to safe { ringerMode() },
            label(R.string.sysinfo_field_audio_capabilities) to safe { audioCapabilities() },
            label(R.string.sysinfo_field_audio_sample_rate) to safe { nativeAudioRateAndBuffer() },
        )
        return SystemInfoSection(
            title = label(R.string.sysinfo_section_media_audio),
            fields = fields,
            group = SystemInfoGroup.MEDIA_AUDIO,
        )
    }

    private fun widevineInfo(): String {
        if (!MediaDrm.isCryptoSchemeSupported(WIDEVINE_UUID)) return label(R.string.sysinfo_value_not_supported)
        val drm = MediaDrm(WIDEVINE_UUID)
        return try {
            val level = runCatching { drm.getPropertyString("securityLevel") }.getOrDefault(unknown())
            val version = runCatching { drm.getPropertyString(MediaDrm.PROPERTY_VERSION) }.getOrDefault(unknown())
            val vendor = runCatching { drm.getPropertyString(MediaDrm.PROPERTY_VENDOR) }.getOrDefault(unknown())
            "$level (v$version, $vendor)"
        } finally {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    drm.close()
                } else {
                    @Suppress("DEPRECATION")
                    drm.release()
                }
            }
        }
    }

    private fun videoCodecs(): String =
        codecSummary(VIDEO_CODECS, decoders { isHardwareCodec(it.name) }) ?: unknown()

    // vendor software audio decoders carry no platform software prefix, so ask the platform where it can tell
    private fun audioCodecs(): String = codecSummary(
        AUDIO_CODECS,
        decoders {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) it.isHardwareAccelerated else isHardwareCodec(it.name)
        },
    ) ?: unknown()

    private fun decoders(isHardware: (MediaCodecInfo) -> Boolean): List<Decoder> =
        MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos
            .filter { !it.isEncoder }
            .map { Decoder(it.supportedTypes.toList(), isHardware(it)) }

    private fun isHardwareCodec(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        val swPrefixes = listOf("omx.google.", "c2.android.", "ffmpeg", "avcodec")
        return swPrefixes.none { lower.startsWith(it) }
    }

    private fun audioOutputs(): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return unknown()
        val devices = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val types = devices.map { outputName(it.type) }.distinct()
        return if (types.isEmpty()) unknown() else types.joinToString(", ")
    }

    /** The localized word where one exists; product, bus and port names come from [deviceTypeName]. */
    private fun outputName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> label(R.string.sysinfo_value_speaker)
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> label(R.string.sysinfo_value_earpiece)
        AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> label(R.string.sysinfo_value_wired)
        AudioDeviceInfo.TYPE_UNKNOWN -> unknown()
        else -> deviceTypeName(type)
    }

    private fun ringerMode(): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return unknown()
        return when (am.ringerMode) {
            AudioManager.RINGER_MODE_NORMAL -> label(R.string.sysinfo_value_ringer_normal)
            AudioManager.RINGER_MODE_VIBRATE -> label(R.string.sysinfo_value_ringer_vibrate)
            AudioManager.RINGER_MODE_SILENT -> label(R.string.sysinfo_value_ringer_silent)
            else -> unknown()
        }
    }

    private fun audioCapabilities(): String {
        val pm = context.packageManager
        val features = mutableListOf<String>()
        if (pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_LOW_LATENCY)) features += label(R.string.sysinfo_value_audio_low_latency)
        if (pm.hasSystemFeature(PackageManager.FEATURE_AUDIO_PRO)) features += label(R.string.sysinfo_value_audio_pro)
        if (pm.hasSystemFeature(PackageManager.FEATURE_MIDI)) features += "MIDI"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            val spatial = runCatching { am?.spatializer?.isAvailable == true }.getOrDefault(false)
            if (spatial) features += label(R.string.sysinfo_value_audio_spatial)
        }
        return if (features.isEmpty()) label(R.string.sysinfo_value_audio_standard) else features.joinToString(", ")
    }

    private fun nativeAudioRateAndBuffer(): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return unknown()
        val rate = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.takeIf { it.isNotBlank() } ?: unknown()
        val frames = am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
            ?.takeIf { it.isNotBlank() } ?: unknown()
        return context.getString(R.string.sysinfo_value_sample_rate_frames, rate, frames)
    }

    private fun label(@StringRes resId: Int): String = context.getString(resId)
    private fun unknown(): String = label(R.string.sysinfo_value_unknown)

    @Suppress("TooGenericExceptionCaught")
    private inline fun safe(block: () -> String): String = try {
        block()
    } catch (e: Exception) {
        if (SystemInfoAccessClassifier.isExpectedAccessDenial(e)) {
            Timber.i("System info: media/audio field unavailable (${e.javaClass.simpleName})")
        } else {
            Timber.w(e, "System info: failed to read media/audio field")
        }
        unknown()
    }

    internal data class Decoder(val mimeTypes: List<String>, val isHardware: Boolean)

    companion object {
        private val WIDEVINE_UUID: UUID = UUID(-0x121074568629b532L, -0x5c37d8232ae2de13L)

        private val VIDEO_CODECS = listOf(
            "AVC/H.264" to "video/avc",
            "HEVC/H.265" to "video/hevc",
            "VP9" to "video/x-vnd.on2.vp9",
            "AV1" to "video/av01",
            "Dolby Vision" to "video/dolby-vision",
        )

        private val AUDIO_CODECS = listOf(
            "AAC" to "audio/mp4a-latm",
            "MP3" to "audio/mpeg",
            "Opus" to "audio/opus",
            "Vorbis" to "audio/vorbis",
            "FLAC" to "audio/flac",
            "AC-3" to "audio/ac3",
            "E-AC-3" to "audio/eac3",
            "AC-4" to "audio/ac4",
            "DTS" to "audio/vnd.dts",
        )

        /** One `name (HW|SW)` line per target that has a decoder; null when none has. */
        internal fun codecSummary(targets: List<Pair<String, String>>, decoders: List<Decoder>): String? =
            targets.mapNotNull { (name, mime) ->
                val matching = decoders.filter { decoder -> decoder.mimeTypes.any { it.equals(mime, ignoreCase = true) } }
                if (matching.isEmpty()) {
                    null
                } else {
                    "$name (${if (matching.any { it.isHardware }) "HW" else "SW"})"
                }
            }.joinToString("\n").ifEmpty { null }

        internal fun deviceTypeName(type: Int): String = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "Speaker (safe)"
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired"
            AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line out"
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth"
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            -> "USB"
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_HDMI_ARC,
            AudioDeviceInfo.TYPE_HDMI_EARC,
            -> "HDMI"
            AudioDeviceInfo.TYPE_DOCK, AudioDeviceInfo.TYPE_DOCK_ANALOG -> "Dock"
            AudioDeviceInfo.TYPE_FM -> "FM"
            AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony"
            AudioDeviceInfo.TYPE_AUX_LINE -> "AUX line"
            AudioDeviceInfo.TYPE_IP -> "IP audio"
            AudioDeviceInfo.TYPE_BUS -> "Audio bus"
            AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing aid"
            AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "Remote submix"
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "BLE Audio"
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> "BLE Broadcast"
            AudioDeviceInfo.TYPE_UNKNOWN -> "Unknown"
            else -> "Other ($type)"
        }
    }
}
