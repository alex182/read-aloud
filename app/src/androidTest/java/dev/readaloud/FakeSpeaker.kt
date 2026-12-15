package dev.readaloud

import dev.readaloud.speech.SentenceSplitter
import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SpeechState
import kotlinx.coroutines.flow.MutableStateFlow

/** Records what would be spoken, and reports state as the real speaker would (never finishing). */
class FakeSpeaker : Speaker {
    data class Call(val text: String, val startSentence: Int)

    val calls = mutableListOf<Call>()
    val spoken get() = calls.map { it.text }
    override val state = MutableStateFlow(SpeechState(ready = true))
    override var rate = 1f
    override var enabled = true

    override fun speak(text: String, interrupt: Boolean, startSentence: Int) {
        if (!enabled) return
        calls += Call(text, startSentence)
        state.value = SpeechState(true, true, SentenceSplitter.split(text), startSentence)
    }

    override fun stop() {
        state.value = state.value.copy(speaking = false)
    }

    /** Simulates speech reaching the end. */
    fun finish() {
        state.value = state.value.copy(speaking = false, currentSentence = state.value.sentences.lastIndex)
    }

    val last get() = spoken.lastOrNull()
}
