package com.thivyanstudios.hark.audio

import android.media.AudioDeviceInfo
import com.thivyanstudios.hark.audio.model.OutputRoute

internal fun audioOutputOption(id: Int, type: Int, productName: String): AudioDeviceOption {
    val (kind, detail) = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece" to
            "The small speaker you hold to your ear during calls. Live listening stays muted to prevent feedback."
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone speaker" to
            "The built-in loudspeaker for media and speakerphone. Live listening stays muted to prevent feedback."
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> "Alert speaker" to
            "The built-in speaker route Android uses for sounds such as alarms and notifications."
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (mic/call)" to
            "The headset’s voice channel. It supports two-way speech and has lower sound quality than media playback."
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (media)" to
            "The headset or speaker’s music channel. It gives richer sound, but you may hear speech after a delay."
        AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE" to
            "Carries sound to a headset or speaker using Bluetooth Low Energy Audio."
        AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_BLE_HEARING_AID -> "Hearing aid" to
            "Carries sound directly to a connected hearing aid."
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset" to
            "Plays through the earpieces of a wired headset with a microphone."
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones" to
            "Plays through headphones connected to the audio jack."
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset" to
            "Plays through headphones or a headset connected by USB."
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB audio" to
            "Sends sound to a USB audio device, such as a headphone adapter or audio interface."
        AudioDeviceInfo.TYPE_FM -> "FM output" to
            "Android’s route for sending audio to an FM radio transmitter."
        AudioDeviceInfo.TYPE_HDMI -> "HDMI" to "Carries sound over HDMI to a display or receiver."
        AudioDeviceInfo.TYPE_HDMI_ARC, AudioDeviceInfo.TYPE_HDMI_EARC -> "HDMI return channel" to
            "Carries sound over HDMI from a TV to a soundbar or receiver."
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE -> "Analog line output" to
            "Sends an analog signal through a cable to equipment such as an amplifier."
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Digital line output" to
            "Sends digital audio through a cable to an external receiver."
        AudioDeviceInfo.TYPE_DOCK, AudioDeviceInfo.TYPE_DOCK_ANALOG -> "Audio dock" to
            "Carries sound through a connected dock."
        AudioDeviceInfo.TYPE_IP -> "Network audio" to "Sends sound to an audio device over a network."
        AudioDeviceInfo.TYPE_MULTICHANNEL_GROUP -> "Speaker group" to
            "Sends separate audio channels to a group of networked speakers."
        AudioDeviceInfo.TYPE_BUS -> "Audio bus" to "Passes sound to the device manufacturer’s audio system."
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "Remote submix" to
            "Routes playback inside Android for features such as screen mirroring."
        AudioDeviceInfo.TYPE_BLE_BROADCAST -> "Bluetooth broadcast" to
            "Broadcasts audio to compatible Bluetooth Low Energy receivers."
        AudioDeviceInfo.TYPE_BLE_CENTRAL, AudioDeviceInfo.TYPE_BLE_CENTRAL_BROADCAST -> "Bluetooth audio link" to
            "Links this device to another Bluetooth audio system while it acts as an accessory."
        else -> "Output port $id" to "Android lists this output without identifying its connection type."
    }
    val name = productName.trim()
    val label = if (name.isEmpty()) kind else "$name • $kind"
    val description = if (OutputRoute.isOutputDevice(type)) detail else "$detail Live listening stays muted on this route."
    return AudioDeviceOption(id, label, type, description)
}
