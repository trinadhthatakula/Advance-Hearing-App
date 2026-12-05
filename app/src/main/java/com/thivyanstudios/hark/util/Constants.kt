package com.thivyanstudios.hark.util

object Constants {
    object Navigation {
        const val ROUTE_HOME = "home"
        const val ROUTE_TRANSCRIBE = "transcribe"
        const val ROUTE_HISTORY = "history"
        const val ROUTE_SETTINGS = "settings"
        const val ROUTE_CAPTION_SETTINGS = "settings/captions"
        const val ROUTE_TRANSCRIPTION_MODELS = "settings/captions/models"

        val topLevelRoutes = setOf(ROUTE_HOME, ROUTE_TRANSCRIBE, ROUTE_HISTORY, ROUTE_SETTINGS)
    }

    object Preferences {
        const val TIMEOUT_MILLIS = 5_000L
        // +12 dB: a phone mic captures conversational speech near -50 dBFS, so 0 dB plays
        // it back quieter than it is in the room.
        const val DEFAULT_GAIN = 12.0f
        
        // Gain and EQ ranges
        const val MIN_MIC_GAIN = -10f
        const val MAX_MIC_GAIN = 45f // "MAX" boost for hard-of-hearing use
        const val MIC_GAIN_STEPS = 54 // (45 - (-10)) values

        // Home-screen boost slider (0 dB = no boost .. MAX). Capped at +24 dB (~1600%, far
        // beyond a media player's 200%): higher slams the limiter into a painful noise wall.
        const val MIN_BOOST_GAIN = 0f
        const val MAX_BOOST_GAIN = 24f
    }
    
    object Audio {
        const val SAMPLE_RATE = 44100
        const val BUFFER_SIZE_MULTIPLIER = 2
    }
}
