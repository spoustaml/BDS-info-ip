package com.example.domain

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

enum class RevisionToneType {
    SUCCESS_VERIFIED,
    INFO_ALREADY_VERIFIED,
    WARNING_DEACTIVATED,
    ERROR_UNKNOWN
}

/**
 * Provides immediate acoustic + haptic feedback during rapid field chip revision scanning.
 * All hardware calls are safely wrapped so missing audio/vibrator hardware never crashes the app.
 */
class RevisionFeedbackHelper(private val context: Context) {

    fun playFeedback(type: RevisionToneType) {
        playTone(type)
        playVibration(type)
    }

    private fun playTone(type: RevisionToneType) {
        runCatching {
            val (tone, durationMs) = when (type) {
                RevisionToneType.SUCCESS_VERIFIED -> ToneGenerator.TONE_PROP_ACK to 160
                RevisionToneType.INFO_ALREADY_VERIFIED -> ToneGenerator.TONE_PROP_BEEP to 120
                RevisionToneType.WARNING_DEACTIVATED -> ToneGenerator.TONE_PROP_NACK to 320
                RevisionToneType.ERROR_UNKNOWN -> ToneGenerator.TONE_SUP_ERROR to 300
            }
            val generator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
            generator.startTone(tone, durationMs)
            // Release asynchronously after the tone finishes playing
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(
                { runCatching { generator.release() } },
                durationMs.toLong() + 120L
            )
        }
    }

    @Suppress("DEPRECATION")
    private fun playVibration(type: RevisionToneType) {
        runCatching {
            val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                manager?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            if (vibrator == null || !vibrator.hasVibrator()) return

            val effect = when (type) {
                RevisionToneType.SUCCESS_VERIFIED -> {
                    VibrationEffect.createOneShot(90L, VibrationEffect.DEFAULT_AMPLITUDE)
                }
                RevisionToneType.INFO_ALREADY_VERIFIED -> {
                    VibrationEffect.createWaveform(longArrayOf(0L, 55L, 70L, 55L), -1)
                }
                RevisionToneType.WARNING_DEACTIVATED -> {
                    VibrationEffect.createWaveform(longArrayOf(0L, 220L, 100L, 220L, 100L, 220L), -1)
                }
                RevisionToneType.ERROR_UNKNOWN -> {
                    VibrationEffect.createWaveform(longArrayOf(0L, 180L, 90L, 180L), -1)
                }
            }
            vibrator.vibrate(effect)
        }
    }
}
