package dev.readaloud.speech

/** [base] with an on/off switch: while [isOn] is false, nothing new is spoken. */
class SwitchedSpeaker(private val base: Speaker, private val isOn: () -> Boolean) : Speaker by base {
    override val enabled: Boolean get() = isOn()

    override fun speak(text: String, interrupt: Boolean, startSentence: Int) {
        if (isOn()) base.speak(text, interrupt, startSentence)
    }
}
