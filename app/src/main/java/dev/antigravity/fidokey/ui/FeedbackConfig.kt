package dev.antigravity.fidokey.ui

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class SoundPreset(val id: String, val label: String, val desc: String) {
    APPLE_PAY("apple_pay", "Apple Pay 雙音", "清脆鐘鈴 E6 → B6"),
    CRYSTAL_TAP("crystal_tap", "水晶點擊", "俐落高頻單音"),
    SOFT_CHORD("soft_chord", "柔和和弦", "溫暖三音上升和弦"),
    CYBER_PULSE("cyber_pulse", "科技脈衝", "極速雙頻安全確認音"),
    SILENT("silent", "靜音", "不播放提示音"),
    ;

    companion object {
        fun fromId(id: String?): SoundPreset =
            entries.firstOrNull { it.id == id } ?: APPLE_PAY
    }
}

enum class HapticStrength(val id: String, val label: String) {
    OFF("off", "關閉"),
    LIGHT("light", "輕柔"),
    MEDIUM("medium", "適中"),
    STRONG("strong", "強勁"),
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
