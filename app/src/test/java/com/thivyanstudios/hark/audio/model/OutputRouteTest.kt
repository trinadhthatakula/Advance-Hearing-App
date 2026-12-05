package com.thivyanstudios.hark.audio.model

import android.media.AudioDeviceInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputRouteTest {
    @Test
    fun onlyKnownExternalRoutesAllowMonitoring() {
        assertFalse(OutputRoute.NONE.allowsMonitoring)
        assertFalse(OutputRoute.classify(AudioDeviceInfo.TYPE_UNKNOWN).allowsMonitoring)
        assertFalse(OutputRoute.classify(AudioDeviceInfo.TYPE_BUILTIN_EARPIECE).allowsMonitoring)
        assertFalse(OutputRoute.classify(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER).allowsMonitoring)
        assertTrue(OutputRoute.classify(AudioDeviceInfo.TYPE_USB_HEADSET).allowsMonitoring)
        assertTrue(OutputRoute.classify(AudioDeviceInfo.TYPE_WIRED_HEADPHONES).allowsMonitoring)
        assertTrue(OutputRoute.classify(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP).allowsMonitoring)
    }
}
