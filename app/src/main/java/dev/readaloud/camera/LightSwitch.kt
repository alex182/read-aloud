package dev.readaloud.camera

import dev.readaloud.speech.Speaker

/** Turns the light on or off and says so. Returns whether it is [on] now. */
fun CameraHandle?.switchLight(on: Boolean, speaker: Speaker): Boolean {
    if (this == null || !hasTorch) {
        speaker.speak("This phone has no light.")
        return on
    }
    torch(!on)
    speaker.speak(if (on) "Light off" else "Light on")
    return !on
}
