package dev.readaloud.ui.voice

import android.content.Context
import android.view.accessibility.AccessibilityManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.invisibleToUser
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.readaloud.speech.Speaker
import dev.readaloud.speech.SpeechState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether TalkBack (or another screen reader that explores by touch) is on (T15). While it is,
 * the app stops speaking for itself: TalkBack reads the controls, and short messages go to it
 * through a live region. The text being read is still read by the app's own voice.
 */
class ScreenReaderMonitor(context: Context) {
    private val manager = context.getSystemService(AccessibilityManager::class.java)
    private val _active = MutableStateFlow(manager.isTouchExplorationEnabled)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    init {
        manager.addTouchExplorationStateChangeListener { _active.value = it }
    }
}

/** Short messages for the screen reader, shown in [AnnouncementRegion]. */
class Announcer {
    private val _message = MutableStateFlow("")
    val message: StateFlow<String> = _message.asStateFlow()

    fun say(text: String) {
        // A live region only speaks when its text changes: make a repeat differ invisibly.
        _message.value = if (_message.value == text) "$text​" else text
    }
}

/**
 * The speaker for the app's own messages (control names, help, "Paused."). With a screen
 * reader on they go to [announcer] instead of the app's voice. [stop] and [state] are the
 * real speaker's, so stopping still stops reading.
 */
class InterfaceVoice(
    private val base: Speaker,
    private val screenReader: () -> Boolean,
    private val announcer: Announcer
) : Speaker {
    override val state: StateFlow<SpeechState> get() = base.state
    override val enabled: Boolean get() = base.enabled
    override var rate: Float
        get() = base.rate
        set(value) {
            base.rate = value
        }

    override fun speak(text: String, interrupt: Boolean, startSentence: Int) {
        if (screenReader()) announcer.say(text) else base.speak(text, interrupt, startSentence)
    }

    override fun stop() = base.stop()
}

/** True while a screen reader is on; set by MainActivity, and by tests. */
val LocalScreenReader = compositionLocalOf { false }

/** The voice that reads text aloud, which keeps reading with a screen reader on. */
val LocalReadingSpeaker = compositionLocalOf<Speaker?> { null }

/** A tiny polite live region: the screen reader says each new message. */
@Composable
fun AnnouncementRegion(announcer: Announcer, modifier: Modifier = Modifier) {
    val message by announcer.message.collectAsState()
    Box(
        modifier.size(1.dp).semantics {
            liveRegion = LiveRegionMode.Polite
            contentDescription = message
            if (message.isEmpty()) invisibleToUser()
        }
    )
}
