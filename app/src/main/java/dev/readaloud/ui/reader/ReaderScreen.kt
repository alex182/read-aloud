package dev.readaloud.ui.reader

import android.os.SystemClock
import android.util.Log
import android.util.Size
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.readaloud.camera.CameraHandle
import dev.readaloud.camera.CameraPreview
import dev.readaloud.camera.ImageSource
import dev.readaloud.camera.TextFrameAnalyzer
import dev.readaloud.camera.switchLight
import dev.readaloud.ocr.AimingAdvisor
import dev.readaloud.ocr.AimingCoach
import dev.readaloud.ocr.ExpiryDate
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.SwappableOcr
import dev.readaloud.product.ProductLookup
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
import java.time.LocalDate

/** The camera reader. [imageOverride] replaces the camera (debug builds, tests). */
@Composable
fun ReaderScreen(
    ocr: OcrEngine,
    lookup: ProductLookup,
    onFind: () -> Unit,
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
    val readingSpeaker = LocalReadingSpeaker.current ?: speaker
    val live = remember { LiveReading(readingSpeaker, SystemClock::elapsedRealtime) }
    LiveReadingEffects(live, controller, on = settings.liveReading && ui.phase == ReaderPhase.AIMING)
    val scope = rememberCoroutineScope()
    val products =
        remember { ProductReading(readingSpeaker, lookup, feedback, scope, SystemClock::elapsedRealtime) }
    val scanning = settings.barcodes && ui.phase == ReaderPhase.AIMING
    LaunchedEffect(scanning) { if (!scanning) products.cancel() }
    val dates = remember { DateReading(readingSpeaker, scope, SystemClock::elapsedRealtime) }
    val dating = settings.expiryDates && ui.phase == ReaderPhase.AIMING
    LaunchedEffect(dating) { if (!dating) dates.cancel() }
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
                    // Another page needs a tap: at first the camera still sees the one before.
                    if (settings.autoCapture && c != null &&
                        controller.ui.value.pages == 0
                    ) {
                        controller.read(imageOverride ?: c)
                    }
                },
                // Live reading may be left pointing at something for long: don't nag.
                repeatMillis = if (settings.liveReading) 20_000 else 4_000
            )
        }
    val analyzer =
        remember {
            TextFrameAnalyzer { w, h, blocks, codes ->
                val lines = blocks.flatMap { it.lines }.filter { it.text.any(Char::isLetterOrDigit) }.map { it.box }
                if (controller.ui.value.phase != ReaderPhase.AIMING) {
                    coach.reset()
                    return@TextFrameAnalyzer
                }
                // One at a time, so neither cuts the other off.
                if (settings.barcodes && !dates.saying) products.onFrame(codes)
                if (settings.expiryDates && !products.busy) {
                    val today = LocalDate.now()
                    val date = ExpiryDate.find(blocks.flatMap { it.lines }, today)
                    dates.onFrame(listOfNotNull(date?.takeIf { it.date != null }?.spoken(today)))
                }
                val saying = products.saying || dates.saying
                if (settings.liveReading && !saying) live.onFrame(w, h, blocks)
                val quiet = !settings.liveReading || !readingSpeaker.state.value.speaking
                if (settings.aimingBeeps && lines.isNotEmpty() && quiet) {
                    feedback.pitch(AimingAdvisor.coverage(w, h, lines))
                }
                // Advice, or a picture taken by itself, would cut off a product being looked up or
                // said. While live reading finds text it can read, advice would be in the way too.
                if (products.busy || dates.busy || (settings.liveReading && !live.needsAiming)) {
                    coach.reset()
                } else {
                    coach.onFrame(AimingAdvisor.advise(w, h, lines), SystemClock.elapsedRealtime())
                }
            }
        }
    analyzer.enabled = ui.phase == ReaderPhase.AIMING
    analyzer.barcodes = settings.barcodes
    DisposableEffect(analyzer) { onDispose { analyzer.close() } }
    val wantAnalysis =
        settings.aimingHelp || settings.aimingBeeps || settings.autoCapture || settings.liveReading ||
            settings.barcodes || settings.expiryDates
    val liveText by live.text.collectAsState()
    val productText by products.text.collectAsState()
    val dateText by dates.text.collectAsState()
    // Live reading has moved on to other text.
    LaunchedEffect(liveText) {
        if (liveText.isNotEmpty()) {
            products.clearText()
            dates.clearText()
        }
    }
    CameraPermissionGate(onBack = onBack) {
        ReaderContent(
            controller = controller,
            source = { imageOverride ?: camera ?: ImageSource { error("Camera is not ready") } },
            onBack = onBack,
            onSettings = onSettings,
            ocr = ocr,
            liveText = if (settings.liveReading) liveText else null,
            noticed = listOf(productText, dateText).filter { it.isNotEmpty() }.joinToString("\n"),
            onFind = onFind,
            light = light,
            onLight = { light = camera.switchLight(light, speaker) },
            preview = {
                CameraPreview(
                    analyzer = if (wantAnalysis) analyzer else null,
                    // Live reading needs more detail than finding text does. 4:3, like the sensor: CameraX
                    // swaps other shapes for a smaller 4:3 size.
                    analysisSize = if (settings.liveReading) Size(1920, 1440) else Size(1280, 720),
                    onReady = { camera = it },
                    onError = { speaker.speak("The camera could not start.") }
                )
            }
        )
    }
}

/** While live reading is [on]: the keys control it, and the screen stays on. */
@Composable
private fun LiveReadingEffects(live: LiveReading, controller: ReaderController, on: Boolean) {
    val keys = LocalHardwareKeys.current
    val speaker = LocalReadingSpeaker.current ?: LocalSpeaker.current
    val speech = LocalVoiceSettings.current.speech
    val view = LocalView.current
    LaunchedEffect(live, speaker) { speaker.state.collect(live::onSpeech) }
    // Text shown while the voice was off is read once it is on.
    LaunchedEffect(speech, on) { live.reset() }
    DisposableEffect(on) {
        if (on) {
            keys?.controls = live
            // Nobody touches the screen while pointing the phone at things.
            view.keepScreenOn = true
        }
        onDispose {
            view.keepScreenOn = false
            if (keys?.controls === live) keys.controls = controller
        }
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
    /** With live reading on: what was read last, "" before that. Null when it is off. */
    liveText: String? = null,
    /** The product or expiry date in view, or "". */
    noticed: String = "",
    /** Opens Find; null to leave the button out. */
    onFind: (() -> Unit)? = null,
    preview: @Composable () -> Unit
) {
    val ui by controller.ui.collectAsState()
    val speech = LocalVoiceSettings.current.speech
    val result = ui.phase == ReaderPhase.RESULT
    val gestures = rememberReadingGestures(controller)
    // Taking a picture of another page: Back means back to the text so far.
    val adding = !result && ui.pages > 0
    BackHandler(enabled = adding) { controller.backToText() }
    var more by remember { mutableStateOf(false) }
    if (more && result) {
        MoreScreens(controller, ocr, onHome = onBack, onClose = { more = false })
        return
    }
    VoiceScreen(
        title = if (result) {
            "Text"
        } else if (adding) {
            "Page ${ui.pages + 1}"
        } else {
            "Reader"
        },
        hint =
            if (result) {
                ""
            } else if (adding) {
                "Point the camera at the next page, and tap."
            } else if (liveText != null) {
                "Point the camera at text. Tap for a full picture."
            } else {
                "Hold the phone flat, about a foot above the text, and tap anywhere above the bottom buttons."
            },
        modifier = Modifier.fillMaxSize(),
        gestures = gestures,
        announce = ui.phase == ReaderPhase.AIMING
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
                    val found =
                        noticed.ifEmpty { liveText.orEmpty() }
                            .takeIf { it.isNotEmpty() && ui.phase == ReaderPhase.AIMING }
                    Text(
                        when {
                            ui.phase == ReaderPhase.WORKING -> "Reading…"
                            found != null -> found.replace(Regex("\\s+"), " ")
                            !speech && ui.problem != null -> ui.problem.orEmpty()
                            liveText != null -> "Looking for text"
                            else -> "Tap to read"
                        },
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis,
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
                                .padding(12.dp)
                                // The app's voice says products and live text; a screen reader would say it twice.
                                .semantics { if (found == null || !speech) liveRegion = LiveRegionMode.Polite }
                    )
                }
            }
            SwitchRow(
                controller,
                ocr,
                onSettings,
                onFind = onFind.takeIf { ui.phase == ReaderPhase.AIMING && !adding },
                onMore = {
                    controller.hush()
                    more = true
                }.takeIf { result }
            )
            ButtonRow {
                val each = Modifier.weight(1f).fillMaxHeight()
                if (result) {
                    VoiceButton(
                        label = "Next page",
                        hint = "Takes a picture of another page and adds it to this text.",
                        onActivate = { controller.nextPage() },
                        modifier = each
                    )
                    VoiceButton(
                        label = "New picture",
                        hint = "Goes back to the camera to read something else.",
                        onActivate = { controller.newPicture() },
                        modifier = each
                    )
                } else {
                    VoiceButton(
                        label = if (light) "Light on" else "Light off",
                        hint = "Turns the phone's flashlight on or off, for dim places.",
                        onActivate = onLight,
                        modifier = each
                    )
                    VoiceButton(
                        label = if (adding) "Back to text" else "Back",
                        hint =
                            if (adding) {
                                "Goes back to the text so far, without another page."
                            } else {
                                "Goes back to the main screen."
                            },
                        onActivate = { if (adding) controller.backToText() else onBack() },
                        modifier = each
                    )
                }
            }
        }
    }
}
