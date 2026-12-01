package dev.antigravity.fidokey.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

object FeedbackPlayer {
    private const val SAMPLE_RATE = 44_100

    private val successPcm: ShortArray by lazy { synthesizeApplePayLikeChime() }

    fun playSuccess(context: Context) {
        triggerStrongHaptic(context)
        playChimeAsync()
    }

    private fun triggerStrongHaptic(context: Context) {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            val effect = if (vibrator.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(
                    longArrayOf(0L, 75L, 55L, 110L),
                    intArrayOf(0, 255, 0, 255),
                    -1,
                )
            } else {
                VibrationEffect.createOneShot(120L, VibrationEffect.DEFAULT_AMPLITUDE)
            }
            vibrator.vibrate(effect)
        }
    }

    private fun playChimeAsync() {
        val samples = successPcm
        thread(name = "fido-chime", isDaemon = true) {
            runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
                val byteLen = samples.size * 2
                val track = AudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(byteLen)
                    .build()
                try {
                    track.write(samples, 0, samples.size)
                    track.play()
                    val durationMs = (samples.size * 1000L) / SAMPLE_RATE + 60L
                    Thread.sleep(durationMs)
                } finally {
                    runCatching { track.stop() }
                    track.release()
                }
            }
        }
    }

    private fun synthesizeApplePayLikeChime(): ShortArray {
        val note1Samples = (SAMPLE_RATE * 0.110).toInt()
        val gapSamples = (SAMPLE_RATE * 0.015).toInt()
        val note2Samples = (SAMPLE_RATE * 0.240).toInt()
        val out = ShortArray(note1Samples + gapSamples + note2Samples)

        // Note 1: E6 (1318.5 Hz) + subtle 2nd harmonic
        renderBellNote(
            dest = out,
            offset = 0,
            count = note1Samples,
            freqHz = 1318.5,
            decayRate = 18.0,
            gain = 0.55,
        )
        // Note 2: B6 (1975.5 Hz) + subtle 2nd harmonic
        renderBellNote(
            dest = out,
            offset = note1Samples + gapSamples,
            count = note2Samples,
            freqHz = 1975.5,
            decayRate = 11.0,
            gain = 0.65,
        )
        return out
    }

    private fun renderBellNote(
        dest: ShortArray,
        offset: Int,
        count: Int,
        freqHz: Double,
        decayRate: Double,
        gain: Double,
    ) {
        val attackSamples = (SAMPLE_RATE * 0.004).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val t = i.toDouble() / SAMPLE_RATE
            val attack = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
            val env = attack * exp(-decayRate * t)
            val fundamental = sin(2.0 * PI * freqHz * t)
            val harmonic2 = 0.22 * sin(2.0 * PI * (freqHz * 2.0) * t) * exp(-decayRate * 1.5 * t)
            val sample = ((fundamental + harmonic2) * env * gain * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            dest[offset + i] = sample.toShort()
        }
    }
}
