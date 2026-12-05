package com.thivyanstudios.hark.audio

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioOutputOptionsTest {
    @Test
    fun oneHeadsetCanExposeSeparateVoiceAndMediaOutputs() {
        val voice = audioOutputOption(52, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "Airdopes 800")
        val media = audioOutputOption(45, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Airdopes 800")

        assertEquals("Airdopes 800 • Bluetooth (mic/call)", voice.label)
        assertEquals("Airdopes 800 • Bluetooth (media)", media.label)
        assertTrue(voice.description.contains("two-way speech"))
        assertTrue(media.description.contains("delay"))
        assertEquals(listOf(52, 45), listOf(voice.id, media.id))
    }

    @Test
    fun builtinSpeakersAndFmExplainWhyLiveListeningIsSilent() {
        val fm = audioOutputOption(4, AudioDeviceInfo.TYPE_FM, "")
        assertEquals("FM output", fm.label)
        assertTrue(fm.description.contains("transmitter"))
        for (type in listOf(AudioDeviceInfo.TYPE_FM, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_UNKNOWN)) {
            assertTrue(audioOutputOption(4, type, "Phone").description.contains("muted"))
        }
    }
}
