package dev.antigravity.fidokey.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import dev.antigravity.fidokey.FidoApplication
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object FeedbackPlayer {
    private const val SAMPLE_RATE = 44_100
    private val pcmCache = ConcurrentHashMap<SoundPreset, ShortArray>()

    fun playSuccess(context: Context) {
        val appContext = context.applicationContext
        val config = (appContext as? FidoApplication)?.feedbackSettings?.current()
            ?: FeedbackSettingsStore(appContext).current()
        play(appContext, config)
    }

    fun play(context: Context, config: FeedbackConfig) {
        val appContext = context.applicationContext
        val vibrator = resolveVibrator(appContext)
        val volume = config.soundVolume.coerceIn(0f, 1f)
        val samples = if (config.soundPreset == SoundPreset.SILENT || volume <= 0.01f) {
            null
        } else {
            val base = pcmCache.getOrPut(config.soundPreset) { synthesize(config.soundPreset) }
            scaleSamples(base, volume)
        }

        thread(name = "fido-feedback", isDaemon = true) {
            var track: AudioTrack? = null
            if (samples != null) {
                runCatching {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                    val format = AudioFormat.Builder()
                        .setSampleRate(SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                    track = AudioTrack.Builder()
                        .setAudioAttributes(attrs)
                        .setAudioFormat(format)
                        .setTransferMode(AudioTrack.MODE_STATIC)
                        .setBufferSizeInBytes(samples.size * 2)
                        .build().apply {
                            write(samples, 0, samples.size)
                            play()
                        }
                }
            }

            playHapticPattern(vibrator, config.hapticStrength)

            if (samples != null) {
                val totalMs = (samples.size * 1000L) / SAMPLE_RATE + 60L
                val elapsedApprox = when (config.hapticStrength) {
                    HapticStrength.MEDIUM -> 110L
                    HapticStrength.STRONG -> 165L
                    else -> 0L
                }
                val remaining = totalMs - elapsedApprox
                if (remaining > 0) {
                    Thread.sleep(remaining)
                }
                runCatching {
                    track?.stop()
                    track?.release()
                }
            }
        }
    }

    private fun playHapticPattern(vibrator: Vibrator?, strength: HapticStrength) {
        if (vibrator == null || strength == HapticStrength.OFF) return
        when (strength) {
            HapticStrength.OFF -> Unit
            HapticStrength.LIGHT -> vibratePrebaked(vibrator, VibrationEffect.EFFECT_TICK, highUsage = false)
            HapticStrength.MEDIUM -> {
                vibratePrebaked(vibrator, VibrationEffect.EFFECT_CLICK, highUsage = false)
                Thread.sleep(110L)
                vibratePrebaked(vibrator, VibrationEffect.EFFECT_CLICK, highUsage = false)
            }
            HapticStrength.STRONG -> {
                vibratePrebaked(vibrator, VibrationEffect.EFFECT_HEAVY_CLICK, highUsage = true)
                Thread.sleep(125L)
                vibratePrebaked(vibrator, VibrationEffect.EFFECT_HEAVY_CLICK, highUsage = true)
                Thread.sleep(40L)
                vibratePrebaked(vibrator, VibrationEffect.EFFECT_HEAVY_CLICK, highUsage = true)
            }
        }
    }

    private fun vibratePrebaked(vibrator: Vibrator, effectId: Int, highUsage: Boolean) {
        runCatching {
            val effect = VibrationEffect.createPredefined(effectId)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val usage = if (highUsage) VibrationAttributes.USAGE_ALARM else VibrationAttributes.USAGE_TOUCH
                val attrs = VibrationAttributes.Builder().setUsage(usage).build()
                vibrator.vibrate(effect, attrs)
            } else {
                vibrator.vibrate(effect)
            }
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }.getOrNull()

    private fun scaleSamples(source: ShortArray, volume: Float): ShortArray {
        if (volume >= 0.99f) return source
        return ShortArray(source.size) { i ->
            (source[i] * volume).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthesize(preset: SoundPreset): ShortArray = when (preset) {
        SoundPreset.APPLE_PAY -> {
            val n1 = ms(110)
            val gap = ms(15)
            val n2 = ms(240)
            ShortArray(n1 + gap + n2).also { out ->
                mixBell(out, 0, n1, freqHz = 1318.5, decay = 18.0, gain = 0.55)
                mixBell(out, n1 + gap, n2, freqHz = 1975.5, decay = 11.0, gain = 0.65)
            }
        }

        SoundPreset.CRYSTAL_TAP -> {
            val n = ms(145)
            ShortArray(n).also { out ->
                mixBell(out, 0, n, freqHz = 1760.0, decay = 22.0, gain = 0.62, harmonicWeight = 0.28)
            }
        }

        SoundPreset.SOFT_CHORD -> {
            val total = ms(340)
            val noteLen = ms(220)
            ShortArray(total).also { out ->
                mixBell(out, ms(0), noteLen, freqHz = 1046.5, decay = 12.0, gain = 0.34, harmonicWeight = 0.14)
                mixBell(out, ms(55), noteLen, freqHz = 1318.5, decay = 12.0, gain = 0.34, harmonicWeight = 0.14)
                mixBell(out, ms(110), noteLen, freqHz = 1567.98, decay = 10.5, gain = 0.40, harmonicWeight = 0.16)
            }
        }

        SoundPreset.CYBER_PULSE -> {
            val n1 = ms(55)
            val gap = ms(20)
            val n2 = ms(115)
            ShortArray(n1 + gap + n2).also { out ->
                mixBell(out, 0, n1, freqHz = 1108.73, decay = 24.0, gain = 0.50, harmonicWeight = 0.32)
                mixBell(out, n1 + gap, n2, freqHz = 1661.22, decay = 17.0, gain = 0.58, harmonicWeight = 0.32)
            }
        }

        SoundPreset.SILENT -> ShortArray(0)
    }

    private fun ms(millis: Int): Int = (SAMPLE_RATE * millis) / 1000

    private fun mixBell(
        dest: ShortArray,
        offset: Int,
        count: Int,
        freqHz: Double,
        decay: Double,
        gain: Double,
        harmonicWeight: Double = 0.22,
    ) {
        val attackSamples = (SAMPLE_RATE * 0.004).toInt().coerceAtLeast(1)
        val end = minOf(dest.size, offset + count)
        for (idx in offset until end) {
            val i = idx - offset
            val t = i.toDouble() / SAMPLE_RATE
            val attack = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
            val env = attack * exp(-decay * t)
            val fundamental = sin(2.0 * PI * freqHz * t)
            val harmonic2 = harmonicWeight * sin(2.0 * PI * (freqHz * 2.0) * t) * exp(-decay * 1.5 * t)
            val add = ((fundamental + harmonic2) * env * gain * Short.MAX_VALUE).toInt()
            val mixed = (dest[idx].toInt() + add).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            dest[idx] = mixed.toShort()
        }
    }
}
