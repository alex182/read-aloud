package dev.readaloud.controls

import android.view.KeyEvent
import dev.readaloud.speech.Speaker
import dev.readaloud.ui.voice.VoiceSettings

/** What the screen that is reading text lets the keys and the headset do. */
interface PlaybackControls {
    /** There is text on screen to pause, resume and repeat. */
    val reading: Boolean

    fun togglePause()

    fun pause()

    /** Says the current sentence again, then carries on. */
    fun repeat()

    fun next()

    fun previous()
}

enum class MediaCommand { PLAY_PAUSE, PLAY, PAUSE, STOP, NEXT, PREVIOUS }

/**
 * Volume keys and headset buttons (§0.2, T14).
 *
 * While the app is speaking, a short press of Volume Down pauses, and a short press of Volume Up
 * repeats the current sentence. Holding either key still changes the volume, so the user is never
 * stuck at a volume while reading. When the app is quiet the keys work as usual.
 */
class HardwareKeys(
    private val speaker: Speaker,
    private val settings: () -> VoiceSettings,
    /** +1 or -1: one step of the speech volume, with the system's volume panel. */
    private val adjustVolume: (Int) -> Unit
) {
    /** The reading screen showing now, if any. */
    @Volatile
    var controls: PlaybackControls? = null

    private class Press(var held: Boolean = false)

    private val presses = HashMap<Int, Press>()

    /** Returns true if the key event was used here and must not reach the system. */
    fun onKey(keyCode: Int, action: Int, repeatCount: Int): Boolean {
        val direction = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> +1
            KeyEvent.KEYCODE_VOLUME_DOWN -> -1
            else -> return false
        }
        if (action == KeyEvent.ACTION_DOWN && repeatCount == 0) {
            presses.remove(keyCode)
            if (!settings().volumeKeys || !speaker.state.value.speaking) return false
            // Volume Up with nothing to repeat (a screen announcement) is just volume up.
            if (direction > 0 && controls?.reading != true) return false
            presses[keyCode] = Press()
            return true
        }
        val press = presses[keyCode] ?: return false
        if (action == KeyEvent.ACTION_DOWN) {
            // Auto-repeat starts once the key is held (~0.5 s): from then on it is a volume key.
            if (repeatCount == 1 || repeatCount % VOLUME_REPEAT_STEP == 0) adjustVolume(direction)
            press.held = true
            return true
        }
        presses.remove(keyCode)
        if (action == KeyEvent.ACTION_UP && !press.held) {
            val c = controls
            when {
                direction > 0 -> c?.repeat()
                c?.reading == true -> c.pause()
                else -> speaker.stop()
            }
        }
        return true
    }

    /** A headset or Bluetooth button. Returns true if it was used. */
    fun onMedia(command: MediaCommand): Boolean {
        if (!settings().headsetButton) return false
        val c = controls?.takeIf { it.reading }
        val speaking = speaker.state.value.speaking
        when (command) {
            MediaCommand.PLAY_PAUSE -> c?.togglePause() ?: if (speaking) speaker.stop() else return false
            MediaCommand.PLAY -> if (c != null && !speaking) c.togglePause() else return false
            MediaCommand.PAUSE, MediaCommand.STOP -> c?.pause() ?: if (speaking) speaker.stop() else return false
            MediaCommand.NEXT -> c?.next() ?: return false
            MediaCommand.PREVIOUS -> c?.previous() ?: return false
        }
        return true
    }

    private companion object {
        /** Key auto-repeat comes every ~50 ms; one volume step per this many. */
        const val VOLUME_REPEAT_STEP = 4
    }
}
