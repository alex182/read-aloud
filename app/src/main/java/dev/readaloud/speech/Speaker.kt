package dev.readaloud.speech

import kotlinx.coroutines.flow.StateFlow

/** What the speaker is doing; the UI shows the current sentence and highlights it. */
data class SpeechState(
    val ready: Boolean = false,
    val speaking: Boolean = false,
    val sentences: List<String> = emptyList(),
    val currentSentence: Int = -1,
    val error: String? = null
)

/**
 * The app's own voice. All speech goes through here; the system TextToSpeech service is never
 * used (TICKETS.md 0.1).
 */
interface Speaker {
    val state: StateFlow<SpeechState>

    /** False while the user has turned the voice off: [speak] then does nothing. */
    val enabled: Boolean get() = true

    /** Speech rate multiplier: 1.0 is normal, 2.0 twice as fast. */
    var rate: Float

    /**
     * Speaks [text]. With [interrupt] (the default) anything being said, and anything queued, is
     * dropped first; otherwise [text] is queued after it. [startSentence] skips the first
     * sentences, for "next" / "previous" while reading.
     */
    fun speak(text: String, interrupt: Boolean = true, startSentence: Int = 0)

    fun stop()
}
