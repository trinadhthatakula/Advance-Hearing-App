package com.thivyanstudios.hark.audio

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioInputOptionsTest {
    @Test
    fun fourSystemPortsHaveDifferentNamesAndExplanations() {
        val ports = listOf(AudioDeviceInfo.TYPE_TELEPHONY, AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
            AudioDeviceInfo.TYPE_FM_TUNER, 28).mapIndexed { index, type ->
            audioInputOption(index + 1, type, "", "same phone")
        }
        assertEquals(listOf("Call audio input", "Remote submix", "FM tuner", "Echo reference"), ports.map { it.label })
        assertTrue(ports.all { it.isSystemInput && it.description.isNotBlank() })
        assertEquals(4, ports.distinctBy { it.description }.size)
    }

    @Test
    fun microphoneLocationsComeFromHardwareAndDuplicateLabelsKeepTheirIds() {
        val addresses = listOf("back", "", "bottom", "")
        val ports = addresses.mapIndexed { i, address ->
            audioInputOption(100 + i, AudioDeviceInfo.TYPE_BUILTIN_MIC, address, "phone")
        }.distinguishMatchingInputLabels()
        assertEquals(listOf("Rear microphone", "Built-in microphone (port 101)", "Bottom microphone",
            "Built-in microphone (port 103)"), ports.map { it.label })
        assertEquals(listOf(100, 101, 102, 103), ports.map { it.id })
        assertFalse(ports.any { it.isSystemInput })
    }
}
