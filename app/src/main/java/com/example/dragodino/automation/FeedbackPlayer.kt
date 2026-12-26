package com.example.dragodino.automation

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/**
 * Provides lightweight local audio and haptic cues when enabled in user settings.
 * Silently degrades if hardware audio/vibrator is unavailable.
 */
class FeedbackPlayer(context: Context) {
    private val appContext = context.applicationContext

    fun playStartCue(soundEnabled: Boolean, hapticEnabled: Boolean) {
        if (soundEnabled) playTone(ToneGenerator.TONE_PROP_ACK, 90)
        if (hapticEnabled) vibrate(40L)
    }

    fun playStopCue(soundEnabled: Boolean, hapticEnabled: Boolean) {
        if (soundEnabled) playTone(ToneGenerator.TONE_PROP_NACK, 120)
        if (hapticEnabled) vibrate(90L)
    }

    fun playErrorCue(soundEnabled: Boolean, hapticEnabled: Boolean) {
        if (soundEnabled) playTone(ToneGenerator.TONE_SUP_ERROR, 140)
        if (hapticEnabled) vibrate(120L)
    }

    fun playTapHaptic(hapticEnabled: Boolean) {
        if (hapticEnabled) vibrate(20L)
    }

    private fun playTone(toneType: Int, durationMs: Int) {
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 45)
            tg.startTone(toneType, durationMs)
            // Release after tone completes off-thread isn't needed for short prop tones,
            // schedule cleanup safely on a tiny background thread to avoid leaking native handles.
            Thread {
                try {
                    Thread.sleep(durationMs + 80L)
                } catch (_: InterruptedException) {
                } finally {
                    try {
                        tg.release()
                    } catch (_: Exception) {
                    }
                }
            }.start()
        } catch (_: Exception) {
            // Device may block ToneGenerator in silent/emulated environments
        }
    }

    private fun vibrate(durationMs: Long) {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = appContext.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                appContext.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator?.hasVibrator() == true) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(
                        VibrationEffect.createOneShot(durationMs, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(durationMs)
                }
            }
        } catch (_: Exception) {
            // Ignore hardware unavailability
        }
    }
}
