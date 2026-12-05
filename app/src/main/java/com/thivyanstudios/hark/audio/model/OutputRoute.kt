package com.thivyanstudios.hark.audio.model

import android.media.AudioDeviceInfo
import android.os.Build

/**
 * How "live" the current audio output path can realistically be.
 *
 * Derived from research (see docs/research/05-LOW-LATENCY-AUDIO.md): the Oboe/AAudio
 * engine can get the *device* round-trip to ~15–25 ms, but the output *transport*
 * then adds delay that cannot be engineered away — so the honest live-usability of a
 * route depends almost entirely on what it is plugged into.
 */
enum class LatencyClass {
    /** Wired / USB / built-in speaker — true live monitoring (~15–40 ms). */
    LIVE,

    /** ASHA hearing aid, BT SCO, or LE Audio — usable but with a noticeable floor (~30–130 ms). */
    MARGINAL,

    /** Classic Bluetooth A2DP — 150–300 ms, NOT usable for live monitoring. */
    LAGGY,

    /** No output device available. */
    NONE
}

/**
 * A classified description of the currently-active audio output, used to drive the
 * "live / lag" indicator and to decide whether to warn the user or reroute.
 */
data class OutputRoute(
    val type: Int,
    val label: String,
    val latencyClass: LatencyClass,
    val approxLatencyMs: String,
    val isLiveUsable: Boolean
) {
    val isConnected: Boolean get() = latencyClass != LatencyClass.NONE

    val allowsMonitoring: Boolean get() = isOutputDevice(type) &&
        type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER && type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE

    companion object {
        val NONE = OutputRoute(
            type = -1,
            label = "No output",
            latencyClass = LatencyClass.NONE,
            approxLatencyMs = "—",
            isLiveUsable = false
        )

        /** True for any device we can actually play audio out of. */
        fun isOutputDevice(type: Int): Boolean = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY,
            AudioDeviceInfo.TYPE_HEARING_AID,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
            else -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        }

        /** Classify a single device type into a route with latency expectations. */
        fun classify(type: Int): OutputRoute = when (type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ->
                OutputRoute(type, "Phone speaker", LatencyClass.LIVE, "~15–30 ms", true)
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE ->
                OutputRoute(type, "Earpiece", LatencyClass.LIVE, "~15–30 ms", true)
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES ->
                OutputRoute(type, "Wired headset", LatencyClass.LIVE, "~15–30 ms", true)
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY ->
                OutputRoute(type, "USB audio", LatencyClass.LIVE, "~20–40 ms", true)
            AudioDeviceInfo.TYPE_HEARING_AID ->
                OutputRoute(type, "Hearing aid (ASHA)", LatencyClass.MARGINAL, "~30–60 ms", true)
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO ->
                OutputRoute(type, "Bluetooth (voice/SCO)", LatencyClass.MARGINAL, "~50–130 ms", true)
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ->
                OutputRoute(type, "Bluetooth (A2DP)", LatencyClass.LAGGY, "~170–330 ms", false)
            else -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) {
                    OutputRoute(type, "Bluetooth LE Audio", LatencyClass.MARGINAL, "~35–60 ms", true)
                } else {
                    OutputRoute(type, "Audio output", LatencyClass.LIVE, "~20–40 ms", true)
                }
            }
        }

        /**
         * Among the connected output devices, pick the one Android is most likely to
         * actually route media to (so the indicator reflects reality). Lower = chosen first.
         * Wired/USB win when plugged; otherwise BT/hearing-aid; the built-in speaker is the
         * last-resort fallback. This deliberately surfaces an A2DP warning when a BT headset
         * is connected and no wired output is present.
         */
        private fun routingPriority(type: Int): Int = when (type) {
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 0
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> 1
            AudioDeviceInfo.TYPE_HEARING_AID -> 2
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> 4
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 5
            // We force Usage::Media on the output, so playback goes to the loudspeaker, not the
            // quiet call earpiece — prefer the speaker label; earpiece is genuine last resort.
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 8
            AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> 10
            else -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) 3 else 6
        }

        /** Classify the active route from the list of connected output device types. */
        fun fromConnectedTypes(types: List<Int>): OutputRoute {
            val outputs = types.filter { isOutputDevice(it) }
            if (outputs.isEmpty()) return NONE
            val chosen = outputs.minByOrNull { routingPriority(it) } ?: return NONE
            return classify(chosen)
        }
    }
}
