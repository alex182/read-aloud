package dev.readaloud

import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SpeechState
import kotlinx.coroutines.flow.MutableStateFlow

/** Records what would be spoken. */
class FakeSpeaker : Speaker {
    val spoken = mutableListOf<String>()
    override val state = MutableStateFlow(SpeechState(ready = true))
    override var rate = 1f

    override fun speak(text: String, interrupt: Boolean, startSentence: Int) {
        spoken += text
    }

    override fun stop() = Unit

    val last get() = spoken.lastOrNull()
}
