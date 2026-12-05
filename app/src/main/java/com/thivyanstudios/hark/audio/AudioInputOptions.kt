package com.thivyanstudios.hark.audio

import android.media.AudioDeviceInfo

// Android exposes this value through getType(), but omits its symbol from the public SDK.
private const val TYPE_ECHO_REFERENCE = 28

internal fun audioInputOption(id: Int, type: Int, address: String, productName: String): AudioDeviceOption {
    fun option(title: String, description: String, system: Boolean = false) =
        AudioDeviceOption(id, title, type, description, system)

    fun accessory(kind: String, description: String): AudioDeviceOption {
        val name = productName.trim()
        val label = if (name.isEmpty()) kind else "$name · $kind"
        return option(label, description)
    }

    return when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> when (address.lowercase()) {
            "bottom" -> option("Bottom microphone", "Picks up sound near the bottom edge of this device.")
            "back", "rear" -> option("Rear microphone", "Picks up sound near the back of this device.")
            "top" -> option("Top microphone", "Picks up sound near the top edge of this device.")
            "front" -> option("Front microphone", "Picks up sound near the front of this device.")
            else -> option("Built-in microphone", "Picks up sound through a microphone on this device.")
        }
        AudioDeviceInfo.TYPE_TELEPHONY -> option("Call audio input",
            "Carries the incoming side of a cellular call. Android restricts access to call audio.", system = true)
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> option("Remote submix",
            "Carries audio mixed inside Android, such as playback that an app has permission to capture.", system = true)
        AudioDeviceInfo.TYPE_FM_TUNER -> option("FM tuner",
            "Carries sound from the FM radio tuner when the radio is available.", system = true)
        TYPE_ECHO_REFERENCE -> option("Echo reference",
            "Supplies a copy of device playback that Android uses to remove speaker echo from microphone audio.", system = true)
        AudioDeviceInfo.TYPE_TV_TUNER -> option("TV tuner", "Carries audio from the device’s TV tuner.", system = true)
        AudioDeviceInfo.TYPE_BUS -> option("Audio bus", "Carries audio routed internally by the device manufacturer.", system = true)
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLE_HEADSET -> {
            val name = productName.trim().ifEmpty { "Bluetooth" }
            option("$name microphone", "Uses the microphone on the connected Bluetooth device.")
        }
        AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_BLE_HEARING_AID ->
            accessory("Hearing aid input", "Receives audio from the connected hearing aid.")
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY ->
            accessory("USB input", "Receives audio from the connected USB device.")
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> accessory("Headset mic", "Uses the microphone on the wired headset.")
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL, AudioDeviceInfo.TYPE_AUX_LINE ->
            accessory("Line input", "Receives an audio signal through a cable.")
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC ->
            accessory("HDMI input", "Receives audio through an HDMI connection.")
        else -> accessory("Input port $id", "Android lists this audio input without a more specific description.")
    }
}

// Different physical ports can advertise identical metadata. Keep each port selectable by ID.
internal fun List<AudioDeviceOption>.distinguishMatchingInputLabels(): List<AudioDeviceOption> {
    val counts = groupingBy { it.label }.eachCount()
    return map { port ->
        if (counts[port.label] == 1) port else port.copy(label = "${port.label} (port ${port.id})")
    }
}
