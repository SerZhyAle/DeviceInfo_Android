package com.sza.deviceinfo.core.systeminfo

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for [MediaAudioDiagnosticsCollector.deviceTypeName] (DEVINF-0147).
 */
class MediaAudioDiagnosticsCollectorTest {

    @Test
    fun mapsStandardOutputDeviceTypes() {
        assertEquals("Earpiece", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE))
        assertEquals("Speaker", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER))
        assertEquals("Speaker (safe)", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE))
        assertEquals("Wired", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_WIRED_HEADSET))
        assertEquals("Wired", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_WIRED_HEADPHONES))
        assertEquals("Line out", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_LINE_ANALOG))
        assertEquals("Line out", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_LINE_DIGITAL))
        assertEquals("Bluetooth", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP))
        assertEquals("Bluetooth", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertEquals("USB", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_USB_DEVICE))
        assertEquals("USB", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals("USB", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_USB_ACCESSORY))
        assertEquals("HDMI", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_HDMI))
        assertEquals("HDMI", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_HDMI_ARC))
        assertEquals("HDMI", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_HDMI_EARC))
        assertEquals("Dock", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_DOCK))
        assertEquals("Dock", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_DOCK_ANALOG))
        assertEquals("FM", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_FM))
        assertEquals("Telephony", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_TELEPHONY))
        assertEquals("AUX line", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_AUX_LINE))
        assertEquals("IP audio", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_IP))
        assertEquals("Audio bus", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BUS))
        assertEquals("Hearing aid", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_HEARING_AID))
        assertEquals("Remote submix", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_REMOTE_SUBMIX))
        assertEquals("BLE Audio", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertEquals("BLE Audio", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BLE_SPEAKER))
        assertEquals("BLE Broadcast", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_BLE_BROADCAST))
        assertEquals("Unknown", MediaAudioDiagnosticsCollector.deviceTypeName(AudioDeviceInfo.TYPE_UNKNOWN))
    }

    @Test
    fun formatsUnrecognizedDeviceTypeWithSpace() {
        assertEquals("Other (999)", MediaAudioDiagnosticsCollector.deviceTypeName(999))
    }

    @Test
    fun `codec summary puts each supported codec on its own line with HW or SW`() {
        val decoders = listOf(
            MediaAudioDiagnosticsCollector.Decoder(listOf("audio/mp4a-latm"), isHardware = false),
            MediaAudioDiagnosticsCollector.Decoder(listOf("AUDIO/FLAC"), isHardware = false),
            MediaAudioDiagnosticsCollector.Decoder(listOf("audio/flac"), isHardware = true),
        )
        val targets = listOf("AAC" to "audio/mp4a-latm", "Opus" to "audio/opus", "FLAC" to "audio/flac")

        assertEquals("AAC (SW)\nFLAC (HW)", MediaAudioDiagnosticsCollector.codecSummary(targets, decoders))
    }

    @Test
    fun `codec summary is null when no target has a decoder`() {
        assertEquals(null, MediaAudioDiagnosticsCollector.codecSummary(listOf("AAC" to "audio/mp4a-latm"), emptyList()))
    }
}
