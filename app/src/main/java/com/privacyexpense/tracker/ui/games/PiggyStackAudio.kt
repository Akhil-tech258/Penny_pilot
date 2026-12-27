package com.privacyexpense.tracker.ui.games

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class PiggyStackFeedback(
    context: Context,
    private val vibrationEnabled: Boolean,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private val clinkSamples: ShortArray by lazy { generateClinkPcm() }

    fun playCoinIn() {
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (ringerMode == AudioManager.RINGER_MODE_NORMAL) {
            playClinkSound()
        }
        if (vibrationEnabled && ringerMode != AudioManager.RINGER_MODE_SILENT) {
            performLightHaptic(durationMs = 18L, amplitude = 90)
        }
    }

    fun playBounce() {
        val ringerMode = audioManager?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (vibrationEnabled && ringerMode != AudioManager.RINGER_MODE_SILENT) {
            performLightHaptic(durationMs = 12L, amplitude = 55)
        }
    }

    private fun performLightHaptic(durationMs: Long, amplitude: Int) {
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            } else {
                @Suppress("DEPRECATION")
                vib.vibrate(durationMs)
            }
        } catch (_: Exception) {
        }
    }

    private fun playClinkSound() {
        scope.launch(Dispatchers.Default) {
            try {
                val sampleRate = 22050
                val samples = clinkSamples
                val minBuf = AudioTrack.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(samples.size * 2)

                val track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()

                track.write(samples, 0, samples.size)
                track.play()
                kotlinx.coroutines.delay(110L)
                track.stop()
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun generateClinkPcm(): ShortArray {
        val sampleRate = 22050
        val durationSec = 0.085f
        val count = (sampleRate * durationSec).toInt()
        return ShortArray(count) { i ->
            val t = i.toFloat() / sampleRate
            val env = exp(-t * 42f)
            val tone1 = sin(2.0 * PI * 1980.0 * t)
            val tone2 = 0.55 * sin(2.0 * PI * 2970.0 * t)
            val sample = ((tone1 + tone2) * 0.35 * env * Short.MAX_VALUE)
                .toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            sample.toShort()
        }
    }
}
