package dev.readaloud.ui.find

import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.readaloud.BuildConfig
import dev.readaloud.camera.CameraHandle
import dev.readaloud.camera.CameraPreview
import dev.readaloud.camera.TextFrameAnalyzer
import dev.readaloud.camera.switchLight
import dev.readaloud.ocr.WordFinder
import dev.readaloud.ui.reader.CameraPermissionGate
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.ButtonRow
import dev.readaloud.ui.voice.Feedback
import dev.readaloud.ui.voice.LocalFeedback
import dev.readaloud.ui.voice.LocalScreenReader
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen
import dev.readaloud.ui.voice.voiceTarget
import kotlinx.coroutines.delay

/** Type a word, then point the camera around: it says where the word is, and beeps faster near it. */
@Composable
fun FindScreen(onBack: () -> Unit) {
    var wanted by rememberSaveable { mutableStateOf("") }
    var looking by rememberSaveable { mutableStateOf(false) }
    if (looking) {
        BackHandler { looking = false }
        CameraPermissionGate(onBack = onBack) {
            Looking(wanted, onAnother = { looking = false }, onBack = onBack)
        }
    } else {
        FindEntry(
            wanted,
            onChange = { wanted = it },
            onFind = { looking = true },
            onBack = onBack
        )
    }
}

/** What to say after typing: the letter, the whole word after a space, or what was deleted. */
internal fun typed(before: String, after: String): String? = when {
    after.length > before.length && after.last() == ' ' -> after.trim().substringAfterLast(' ').ifEmpty { "space" }
    after.length == before.length + 1 && after.startsWith(before) -> after.last().toString()
    after.length > before.length -> after.trim().substringAfterLast(' ')
    before.length == after.length + 1 && before.startsWith(after) -> "Deleted ${before.last()}"
    after.isEmpty() && before.isNotEmpty() -> "Empty"
    after != before -> after
    else -> null
}

@Composable
fun FindEntry(wanted: String, onChange: (String) -> Unit, onFind: () -> Unit, onBack: () -> Unit) {
    val speaker = LocalSpeaker.current
    val screenReader = LocalScreenReader.current
    val settings = LocalVoiceSettings.current
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun find() {
        if (wanted.any(Char::isLetterOrDigit)) onFind() else speaker.speak("Type a word first.")
    }
    VoiceScreen(
        title = "Find a word",
        hint = "Type the word or number to look for, like Gate 12. I say each letter. Then tap Find, under the text.",
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Text(
                "Find a word",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
            BasicTextField(
                value = wanted,
                onValueChange = { new ->
                    val text = new.take(MAX_LENGTH)
                    // TalkBack says what is typed itself.
                    if (!screenReader && settings.speaksControls) typed(wanted, text)?.let { speaker.speak(it) }
                    onChange(text)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.headlineLarge.copy(color = Palette.WHITE.toColor()),
                cursorBrush = SolidColor(Palette.YELLOW.toColor()),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
                keyboardActions = KeyboardActions(onSearch = { find() }),
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(focus)
                        .semantics { contentDescription = "Word to find" }
                        .border(Dimens.border, Palette.WHITE.toColor(), RoundedCornerShape(20.dp))
                        .padding(20.dp)
            )
            ButtonRow {
                VoiceButton(
                    label = "Find",
                    hint = "Opens the camera and looks for the word you typed.",
                    onActivate = ::find,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                VoiceButton(
                    label = "Back",
                    hint = "Goes back to the camera.",
                    onActivate = onBack,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun Looking(wanted: String, onAnother: () -> Unit, onBack: () -> Unit) {
    val speaker by rememberUpdatedState(LocalSpeaker.current)
    val feedback = LocalFeedback.current
    var camera by remember { mutableStateOf<CameraHandle?>(null) }
    var light by remember { mutableStateOf(false) }
    val name = wanted.trim()
    val finder = remember { WordFinder(name, SystemClock.elapsedRealtime()) }
    var shown by remember { mutableStateOf("Looking for $name") }
    val analyzer =
        remember {
            TextFrameAnalyzer { w, h, blocks, _ ->
                finder.onFrame(w, h, blocks, SystemClock.elapsedRealtime())?.let {
                    // scripts/e2e.sh checks this line. Debug builds only.
                    if (BuildConfig.DEBUG) Log.i("ReadAloud.Find", "find: $it")
                    shown = it
                    speaker.speak(it)
                }
            }
        }
    DisposableEffect(analyzer) {
        onDispose {
            analyzer.enabled = false
            analyzer.close()
        }
    }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    // Faster and higher the nearer the word is to the middle, and the larger.
    LaunchedEffect(finder) {
        while (true) {
            val level = finder.level(SystemClock.elapsedRealtime())
            if (level == null) {
                delay(100)
                continue
            }
            if (!speaker.state.value.speaking) {
                feedback.pitch(level)
                feedback.haptic(Feedback.Haptic.TICK)
            }
            delay((900 - 750 * level).toLong())
        }
    }
    FindContent(
        name = name,
        shown = shown,
        onWhere = { speaker.speak(finder.status(SystemClock.elapsedRealtime())) },
        onAnother = onAnother,
        light = light,
        onLight = { light = camera.switchLight(light, speaker) },
        onBack = onBack
    ) {
        CameraPreview(
            analyzer = analyzer,
            // Words on signs can be far away.
            analysisSize = Size(1920, 1440),
            onReady = { camera = it },
            onError = { speaker.speak("The camera could not start.") }
        )
    }
}

@Composable
fun FindContent(
    name: String,
    shown: String,
    onWhere: () -> Unit,
    onAnother: () -> Unit,
    light: Boolean,
    onLight: () -> Unit,
    onBack: () -> Unit,
    preview: @Composable () -> Unit
) {
    VoiceScreen(
        title = "Looking for $name",
        hint = "Move the phone slowly. I say where the word is, and beep faster as you point at it.",
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            val shape = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(shape)
                    .border(Dimens.border, Palette.YELLOW.toColor(), shape)
                    .voiceTarget(
                        label = "Where is it",
                        hint = "Says where the word is now.",
                        onActivate = onWhere
                    )
            ) {
                preview()
                Text(
                    shown,
                    maxLines = 4,
                    style = MaterialTheme.typography.titleLarge,
                    color = Palette.YELLOW.toColor(),
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Palette.BLACK.toColor())
                            .padding(12.dp)
                )
            }
            ButtonRow {
                VoiceButton(
                    label = "Another word",
                    hint = "Type a different word to look for.",
                    onActivate = onAnother,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                VoiceButton(
                    label = if (light) "Light on" else "Light off",
                    hint = "Turns the phone's flashlight on or off, for dim places.",
                    onActivate = onLight,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            ButtonRow {
                VoiceButton(
                    label = "Back",
                    hint = "Goes back to reading text.",
                    onActivate = onBack,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}

private const val MAX_LENGTH = 40
