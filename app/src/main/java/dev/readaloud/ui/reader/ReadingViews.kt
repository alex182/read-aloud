package dev.readaloud.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.ScreenGestures
import dev.readaloud.ui.voice.Swipe
import dev.readaloud.ui.voice.voiceTarget

/** Swipes and two-finger tap that control reading, active only while there is a result. */
@Composable
fun rememberReadingGestures(controller: ReaderController): ScreenGestures = remember(controller) {
    ScreenGestures(
        onSwipe = { dir ->
            if (controller.ui.value.phase != ReaderPhase.RESULT) {
                false
            } else {
                when (dir) {
                    Swipe.LEFT -> controller.previous()
                    Swipe.RIGHT -> controller.next()
                    Swipe.DOWN -> controller.stop()
                    Swipe.UP -> controller.restart()
                }
                true
            }
        },
        onTwoFingerTap = { controller.togglePause() }
    )
}

/** The text being read, as one big control: tap to pause, resume, or read again. */
@Composable
fun ResultArea(controller: ReaderController, ui: ReaderUi, modifier: Modifier = Modifier) {
    Box(
        modifier.voiceTarget(
            label =
                when {
                    ui.speaking -> "Pause"
                    ui.finished -> "Read again"
                    else -> "Resume"
                },
            hint =
                "Tap to pause or resume. Swipe right for the next sentence, left for the previous one. " +
                    "Swipe down to stop, up to start again.",
            onActivate = { controller.togglePause() }
        )
    ) { SentenceList(ui) }
}

/** The recognized text, large, with the sentence being read highlighted and kept in view. */
@Composable
fun SentenceList(ui: ReaderUi) {
    val list = rememberLazyListState()
    LaunchedEffect(ui.current) { if (ui.current in ui.sentences.indices) list.animateScrollToItem(ui.current) }
    LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(16.dp)) {
        itemsIndexed(ui.sentences) { i, s ->
            val on = i == ui.current
            Text(
                s,
                style = MaterialTheme.typography.bodyLarge,
                color = (if (on) Palette.HIGHLIGHT_FG else Palette.WHITE).toColor(),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .background(
                            (if (on) Palette.HIGHLIGHT_BG else Palette.BLACK).toColor(),
                            RoundedCornerShape(8.dp)
                        )
                        .padding(8.dp)
            )
        }
    }
}
