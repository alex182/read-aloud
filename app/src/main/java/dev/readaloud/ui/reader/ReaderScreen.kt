package dev.readaloud.ui.reader

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.readaloud.camera.CameraHandle
import dev.readaloud.camera.CameraPreview
import dev.readaloud.camera.ImageSource
import dev.readaloud.camera.TextFrameAnalyzer
import dev.readaloud.ocr.AimingAdvisor
import dev.readaloud.ocr.AimingCoach
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.SwappableOcr
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.ButtonRow
import dev.readaloud.ui.voice.LocalFeedback
import dev.readaloud.ui.voice.LocalHardwareKeys
import dev.readaloud.ui.voice.LocalReadingSpeaker
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.ScreenGestures
import dev.readaloud.ui.voice.Swipe
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen
import dev.readaloud.ui.voice.VoiceSettings
import dev.readaloud.ui.voice.voiceTarget

/** The camera reader. [imageOverride] replaces the camera (debug builds, tests). */
@Composable
fun ReaderScreen(
    ocr: OcrEngine,
    onBack: () -> Unit,
    onSettings: (VoiceSettings) -> Unit,
    imageOverride: ImageSource? = null
) {
    val controller = rememberReaderController(ocr)
    var camera by remember { mutableStateOf<CameraHandle?>(null) }
    var light by remember { mutableStateOf(false) }
    val speaker = LocalSpeaker.current
    val feedback = LocalFeedback.current
    val settings by rememberUpdatedState(LocalVoiceSettings.current)
    val ui by controller.ui.collectAsState()
    val coach =
        remember {
            AimingCoach(
                speak = {
                    Log.i("ReadAloud.Aim", it)
                    if (settings.aimingHelp) speaker.speak(it)
                },
                isSpeaking = { speaker.state.value.speaking },
                onSteady = {
                    val c = camera
                    if (settings.autoCapture && c != null) controller.read(imageOverride ?: c)
                }
            )
        }
    val analyzer =
        remember {
            TextFrameAnalyzer { w, h, lines ->
                if (controller.ui.value.phase != ReaderPhase.AIMING) {
                    coach.reset()
                } else {
                    val advice = AimingAdvisor.advise(w, h, lines)
                    if (settings.aimingBeeps && lines.isNotEmpty()) feedback.pitch(AimingAdvisor.coverage(w, h, lines))
                    coach.onFrame(advice, SystemClock.elapsedRealtime())
                }
            }
        }
    analyzer.enabled = ui.phase == ReaderPhase.AIMING
    DisposableEffect(analyzer) { onDispose { analyzer.close() } }
    val wantAnalysis = settings.aimingHelp || settings.aimingBeeps || settings.autoCapture
    CameraPermissionGate(onBack = onBack) {
        ReaderContent(
            controller = controller,
            source = { imageOverride ?: camera ?: ImageSource { error("Camera is not ready") } },
            onBack = onBack,
            onSettings = onSettings,
            ocr = ocr,
            light = light,
            onLight = {
                val c = camera
                if (c == null || !c.hasTorch) {
                    speaker.speak("This phone has no light.")
                } else {
                    light = !light
                    c.torch(light)
                    speaker.speak(if (light) "Light on" else "Light off")
                }
            },
            preview = {
                CameraPreview(
                    analyzer = if (wantAnalysis) analyzer else null,
                    onReady = { camera = it },
                    onError = { speaker.speak("The camera could not start.") }
                )
            }
        )
    }
}

@Composable
fun rememberReaderController(ocr: OcrEngine): ReaderController {
    val voice = LocalSpeaker.current
    val speaker = LocalReadingSpeaker.current ?: voice
    val feedback = LocalFeedback.current
    val scope = rememberCoroutineScope()
    val keys = LocalHardwareKeys.current
    // Each visit starts with the model chosen in Settings.
    remember(ocr) { (ocr as? SwappableOcr)?.useDefault() }
    val controller = remember { ReaderController(speaker, ocr, feedback, scope, voice) }
    val model = (ocr as? SwappableOcr)?.model?.collectAsState()?.value
    LaunchedEffect(ocr, model) { ocr.prepare() }
    DisposableEffect(controller) {
        keys?.controls = controller
        onDispose {
            if (keys?.controls === controller) keys.controls = null
            speaker.stop()
        }
    }
    return controller
}

/**
 * Reader layout. Aiming: the camera preview is one big "Read" control. With a result: the text
 * fills the screen, current sentence highlighted, and gestures control reading.
 */
@Composable
fun ReaderContent(
    controller: ReaderController,
    source: () -> ImageSource,
    onBack: () -> Unit,
    light: Boolean,
    onLight: () -> Unit,
    onSettings: (VoiceSettings) -> Unit = {},
    ocr: OcrEngine? = null,
    preview: @Composable () -> Unit
) {
    val ui by controller.ui.collectAsState()
    val speech = LocalVoiceSettings.current.speech
    val result = ui.phase == ReaderPhase.RESULT
    val gestures = rememberReadingGestures(controller)
    VoiceScreen(
        title = if (result) "Text" else "Reader",
        hint =
            if (result) {
                ""
            } else {
                "Hold the phone flat, about a foot above the text, and tap anywhere above the bottom buttons."
            },
        modifier = Modifier.fillMaxSize(),
        gestures = gestures,
        announce = !result
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            val shape = RoundedCornerShape(20.dp)
            val area =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(shape)
                    .border(Dimens.border, Palette.YELLOW.toColor(), shape)
            if (result) {
                ResultArea(controller, ui, area)
            } else {
                Box(
                    area.voiceTarget(
                        label = "Read",
                        hint = "Takes a picture and reads the text in it out loud.",
                        onActivate = { controller.read(source()) }
                    )
                ) {
                    preview()
                    Text(
                        when {
                            ui.phase == ReaderPhase.WORKING -> "Reading…"
                            !speech -> ui.problem ?: "Tap to read"
                            else -> "Tap to read"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = Palette.YELLOW.toColor(),
                        textAlign = TextAlign.Center,
                        modifier =
                            Modifier
                                .align(
                                    if (ui.phase ==
                                        ReaderPhase.WORKING
                                    ) {
                                        Alignment.Center
                                    } else {
                                        Alignment.BottomCenter
                                    }
                                )
                                .fillMaxWidth()
                                // Solid black behind the label: the camera image can be any color.
                                .background(Palette.BLACK.toColor())
                                .padding(vertical = 12.dp)
                                .semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            SwitchRow(controller, ocr, onSettings)
            ButtonRow {
                if (result) {
                    VoiceButton(
                        label = "New picture",
                        hint = "Goes back to the camera to read something else.",
                        onActivate = { controller.newPicture() },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                } else {
                    VoiceButton(
                        label = if (light) "Light on" else "Light off",
                        hint = "Turns the phone's flashlight on or off, for dim places.",
                        onActivate = onLight,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                VoiceButton(
                    label = "Back",
                    hint = "Goes back to the main screen.",
                    onActivate = onBack,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        }
    }
}
