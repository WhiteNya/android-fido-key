package dev.antigravity.fidokey.ui

import android.content.Context
import androidx.annotation.StringRes
import dev.antigravity.fidokey.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SoundPreset(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descRes: Int,
) {
    APPLE_PAY("apple_pay", R.string.sound_apple_pay_label, R.string.sound_apple_pay_desc),
    CRYSTAL_TAP("crystal_tap", R.string.sound_crystal_label, R.string.sound_crystal_desc),
    SOFT_CHORD("soft_chord", R.string.sound_chord_label, R.string.sound_chord_desc),
    CYBER_PULSE("cyber_pulse", R.string.sound_cyber_label, R.string.sound_cyber_desc),
    SILENT("silent", R.string.sound_silent_label, R.string.sound_silent_desc),
    ;

    companion object {
        fun fromId(id: String?): SoundPreset =
            entries.firstOrNull { it.id == id } ?: APPLE_PAY
    }
}

enum class HapticStrength(
    val id: String,
    @StringRes val labelRes: Int,
) {
    OFF("off", R.string.haptic_off),
    LIGHT("light", R.string.haptic_light),
    MEDIUM("medium", R.string.haptic_medium),
    STRONG("strong", R.string.haptic_strong),
    ;

    companion object {
        fun fromId(id: String?): HapticStrength =
            entries.firstOrNull { it.id == id } ?: STRONG
    }
}

data class FeedbackConfig(
    val soundPreset: SoundPreset = SoundPreset.APPLE_PAY,
    val soundVolume: Float = 0.85f,
    val hapticStrength: HapticStrength = HapticStrength.STRONG,
)

class FeedbackSettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _configFlow = MutableStateFlow(load())
    val configFlow: StateFlow<FeedbackConfig> = _configFlow.asStateFlow()

    fun current(): FeedbackConfig = _configFlow.value

    fun update(transform: (FeedbackConfig) -> FeedbackConfig) {
        val next = transform(_configFlow.value).let {
            it.copy(soundVolume = it.soundVolume.coerceIn(0f, 1f))
        }
        prefs.edit()
            .putString(KEY_PRESET, next.soundPreset.id)
            .putFloat(KEY_VOLUME, next.soundVolume)
            .putString(KEY_HAPTIC, next.hapticStrength.id)
            .apply()
        _configFlow.value = next
    }

    private fun load(): FeedbackConfig = FeedbackConfig(
        soundPreset = SoundPreset.fromId(prefs.getString(KEY_PRESET, SoundPreset.APPLE_PAY.id)),
        soundVolume = prefs.getFloat(KEY_VOLUME, 0.85f).coerceIn(0f, 1f),
        hapticStrength = HapticStrength.fromId(prefs.getString(KEY_HAPTIC, HapticStrength.STRONG.id)),
    )

    companion object {
        private const val PREFS_NAME = "fidokey_prefs"
        private const val KEY_PRESET = "feedback_sound_preset"
        private const val KEY_VOLUME = "feedback_sound_volume"
        private const val KEY_HAPTIC = "feedback_haptic_strength"
    }
}
