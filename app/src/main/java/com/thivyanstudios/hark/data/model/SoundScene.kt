package com.thivyanstudios.hark.data.model

import androidx.annotation.StringRes
import com.thivyanstudios.hark.R
import kotlin.math.roundToInt

enum class SoundScene(
    @param:StringRes val label: Int,
    val noiseSuppression: Float,
    val compression: Float,
    val ownVoice: Float,
    val micFocus: Float,
) {
    Talk(R.string.scene_talk, 0.75f, 0.60f, 0.50f, 0.50f),
    Tv(R.string.scene_tv, 0.50f, 0.70f, 0.80f, 0.85f),
    Outdoors(R.string.scene_outdoors, 0.95f, 0.75f, 0.60f, 0.35f),
    Quiet(R.string.scene_quiet, 0.30f, 0.40f, 0.40f, 0.50f);

    companion object {
        fun matching(noise: Float, compression: Float, ownVoice: Float, focus: Float): SoundScene? =
            entries.firstOrNull {
                percent(it.noiseSuppression) == percent(noise) && percent(it.compression) == percent(compression) &&
                    percent(it.ownVoice) == percent(ownVoice) && percent(it.micFocus) == percent(focus)
            }

        private fun percent(value: Float) = (value * 100).roundToInt()
    }
}
