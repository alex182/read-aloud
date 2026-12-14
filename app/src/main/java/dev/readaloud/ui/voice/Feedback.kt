package dev.readaloud.ui.voice

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.staticCompositionLocalOf

/** Non-speech feedback: short tones and vibrations. Both can be turned off in Settings. */
interface Feedback {
    enum class Earcon { CAPTURED, WORKING, DONE, ERROR }

    enum class Haptic { TICK, CLICK, LONG }

    fun earcon(e: Earcon)

    fun haptic(h: Haptic)
}

object NoFeedback : Feedback {
    override fun earcon(e: Feedback.Earcon) = Unit

    override fun haptic(h: Feedback.Haptic) = Unit
}

val LocalFeedback = staticCompositionLocalOf<Feedback> { NoFeedback }

/** Tones from ToneGenerator (no audio files), vibration from predefined effects. */
class DeviceFeedback(context: Context, private val settings: () -> VoiceSettings) : Feedback {
    private val vibrator: Vibrator =
        context.getSystemService(VibratorManager::class.java).defaultVibrator
    private val tones: ToneGenerator? =
        runCatching { ToneGenerator(AudioManager.STREAM_ACCESSIBILITY, 80) }.getOrNull()

    override fun earcon(e: Feedback.Earcon) {
        if (!settings().earcons) return
        val (tone, ms) =
            when (e) {
                Feedback.Earcon.CAPTURED -> ToneGenerator.TONE_PROP_BEEP to 120
                Feedback.Earcon.WORKING -> ToneGenerator.TONE_PROP_PROMPT to 200
                Feedback.Earcon.DONE -> ToneGenerator.TONE_PROP_ACK to 200
                Feedback.Earcon.ERROR -> ToneGenerator.TONE_PROP_NACK to 300
            }
        tones?.startTone(tone, ms)
    }

    override fun haptic(h: Feedback.Haptic) {
        if (!settings().haptics || !vibrator.hasVibrator()) return
        val effect =
            when (h) {
                Feedback.Haptic.TICK -> VibrationEffect.EFFECT_TICK
                Feedback.Haptic.CLICK -> VibrationEffect.EFFECT_CLICK
                Feedback.Haptic.LONG -> VibrationEffect.EFFECT_HEAVY_CLICK
            }
        vibrator.vibrate(VibrationEffect.createPredefined(effect))
    }
}
