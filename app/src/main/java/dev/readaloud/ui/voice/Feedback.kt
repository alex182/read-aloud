package dev.readaloud.ui.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.staticCompositionLocalOf
import kotlin.math.PI
import kotlin.math.sin

/** Non-speech feedback: short tones and vibrations. Both can be turned off in Settings. */
interface Feedback {
    enum class Earcon { CAPTURED, WORKING, DONE, ERROR }

    enum class Haptic { TICK, CLICK, LONG }

    fun earcon(e: Earcon)

    fun haptic(h: Haptic)

    /** A short beep whose pitch rises with [level] (0..1): the aiming beep. */
    fun pitch(level: Float) = Unit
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

    override fun pitch(level: Float) {
        if (!settings().earcons) return
        val rate = 22050
        val n = rate * 60 / 1000
        val freq = 300.0 + 900.0 * level.coerceIn(0f, 1f)
        val pcm =
            ShortArray(n) { i ->
                // Short fade in and out, so the beep doesn't click.
                val env = minOf(1.0, minOf(i, n - i) / (n * 0.15))
                (sin(2 * PI * freq * i / rate) * env * 0.4 * Short.MAX_VALUE).toInt().toShort()
            }
        val track =
            AudioTrack
                .Builder()
                .setAudioAttributes(
                    AudioAttributes
                        .Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                ).setAudioFormat(
                    AudioFormat
                        .Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                ).setBufferSizeInBytes(n * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        track.write(pcm, 0, n)
        track.setNotificationMarkerPosition(n)
        track.setPlaybackPositionUpdateListener(
            object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack) = t.release()

                override fun onPeriodicNotification(t: AudioTrack) = Unit
            }
        )
        track.play()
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
