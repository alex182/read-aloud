package dev.readaloud.ui.voice

import androidx.compose.runtime.staticCompositionLocalOf
import dev.readaloud.controls.HardwareKeys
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

/** What turns pictures into text. Both run on the phone. */
enum class OcrModel(val title: String) {
    /** Google ML Kit. */
    ML_KIT("ML Kit"),

    /** PaddleOCR PP-OCRv6 small: better with small print, dim light and tilted or curved labels. */
    PADDLE("Paddle")
}

/** Colors of the text being read. */
enum class ReadingColors {
    WHITE_ON_BLACK,
    YELLOW_ON_BLACK
}

/** All user settings (TICKETS.md 0.4). Saved by SettingsRepository; defaults here. */
data class VoiceSettings(
    /** The app's voice. Off: text is shown but nothing is spoken (except Help). */
    val speech: Boolean = true,
    /** Speech rate multiplier: 1.0 is normal. */
    val speechRate: Float = 1.0f,
    /** Size of the text being read, times the theme's body size. */
    val textScale: Float = 1.0f,
    val readingColors: ReadingColors = ReadingColors.WHITE_ON_BLACK,
    val activationMode: ActivationMode = ActivationMode.TAP,
    val haptics: Boolean = true,
    /** Sounds while using the app: spoken names of screens and buttons, and beeps. */
    val earcons: Boolean = true,
    /** Spoken hints while aiming the camera: "Move up", "Move closer"... */
    val aimingHelp: Boolean = true,
    /** A beep while aiming, higher the more of the picture is text. */
    val aimingBeeps: Boolean = false,
    /** Take the picture by itself once text is fully in view and steady. */
    val autoCapture: Boolean = false,
    /** While speaking: Volume Down pauses, Volume Up repeats the sentence; holding one changes the volume. */
    val volumeKeys: Boolean = true,
    /** The headset (or Bluetooth) play/pause button pauses and resumes reading. */
    val headsetButton: Boolean = true,
    /** Up to three facts to hear first on a nutrition label; "" for a place not used. */
    val nutrientsFirst: List<String> = listOf("", "", ""),
    /** The model each reading screen starts with; it can be swapped there. */
    val ocrModel: OcrModel = OcrModel.PADDLE,
    /** How long a finger rests on a control before its help is spoken. */
    val helpHoldMillis: Long = 700
) {
    /** Whether screens and controls say their names. Double tap mode can't be used without them. */
    val speaksControls: Boolean get() = earcons || activationMode == ActivationMode.DOUBLE_TAP
}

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

/** Volume keys and headset buttons; null in tests and previews. */
val LocalHardwareKeys = staticCompositionLocalOf<HardwareKeys?> { null }
