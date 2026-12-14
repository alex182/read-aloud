package dev.readaloud.ui.voice

import androidx.compose.runtime.staticCompositionLocalOf
import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SpeechState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** How a control is activated (TICKETS.md 0.2). */
enum class ActivationMode {
    /** One tap acts. Resting a finger, or sliding onto a control, speaks its name. */
    TAP,

    /** Touching or sliding speaks a control's name; a double tap anywhere acts on it. */
    DOUBLE_TAP
}

/** Behavior settings the UI kit reads. Persisted by T11; defaults here. */
data class VoiceSettings(
    val activationMode: ActivationMode = ActivationMode.TAP,
    val haptics: Boolean = true,
    val earcons: Boolean = true,
    /** Spoken hints while aiming the camera: "Move up", "Move closer"... */
    val aimingHelp: Boolean = true,
    /** A beep while aiming, higher the more of the picture is text. */
    val aimingBeeps: Boolean = false,
    /** Take the picture by itself once text is fully in view and steady. */
    val autoCapture: Boolean = false,
    /** How long a finger rests on a control before its help is spoken. */
    val helpHoldMillis: Long = 700
)

val LocalVoiceSettings = staticCompositionLocalOf { VoiceSettings() }

val LocalSpeaker =
    staticCompositionLocalOf<Speaker> {
        object : Speaker {
            override val state: StateFlow<SpeechState> = MutableStateFlow(SpeechState())
            override var rate = 1f

            override fun speak(text: String, interrupt: Boolean, startSentence: Int) = Unit

            override fun stop() = Unit
        }
    }
