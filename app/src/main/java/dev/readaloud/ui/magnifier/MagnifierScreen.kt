package dev.readaloud.ui.magnifier

import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.readaloud.camera.CameraHandle
import dev.readaloud.camera.CameraPreview
import dev.readaloud.camera.ImageSource
import dev.readaloud.camera.TextFrameAnalyzer
import dev.readaloud.camera.switchLight
import dev.readaloud.ui.find.FIND_SIZE
import dev.readaloud.ui.find.FindEntry
import dev.readaloud.ui.find.Mark
import dev.readaloud.ui.find.rememberFinding
import dev.readaloud.ui.reader.CameraPermissionGate
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor
import dev.readaloud.ui.voice.ButtonRow
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.MagnifierColors
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen
import dev.readaloud.ui.voice.VoiceSettings
import dev.readaloud.ui.voice.voiceTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The camera as a magnifier, for people with some sight. */
@Composable
fun MagnifierScreen(onBack: () -> Unit, onSettings: (VoiceSettings) -> Unit) {
    val speaker = LocalSpeaker.current
    var camera by remember { mutableStateOf<CameraHandle?>(null) }
    var light by remember { mutableStateOf(false) }
    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    fun byCamera(zoom: Float) = zoom.coerceAtMost(camera?.maxZoom ?: 1f)
    CameraPermissionGate(onBack = onBack) {
        MagnifierContent(
            byCamera = ::byCamera,
            source = ImageSource { (camera ?: error("Camera is not ready")).capture() },
            onBack = onBack,
            onSettings = onSettings,
            light = light,
            onLight = { light = camera.switchLight(light, speaker) },
            preview = { zoom, colors, analyzer ->
                // Typing a word closes the camera, and with it the light.
                DisposableEffect(Unit) { onDispose { light = false } }
                // The lens and sensor zoom as far as they can; the rest is done on the screen.
                val byCamera = byCamera(zoom)
                SideEffect { camera?.zoom(byCamera) }
                CameraPreview(
                    modifier = Modifier.graphicsLayer {
                        scaleX = zoom / byCamera
                        scaleY = zoom / byCamera
                    },
                    filtered = true,
                    colors = Magnification.matrix(colors),
                    analyzer = analyzer,
                    analysisSize = FIND_SIZE,
                    onReady = { camera = it },
                    onError = { speaker.speak("The camera could not start.") }
                )
            }
        )
    }
}

/** A picture held still. [base] is how far the camera was zoomed in; the screen adds the rest. */
private class Frozen(val picture: Bitmap, val base: Float)

@Composable
fun MagnifierContent(
    /** The picture to hold still, as zoomed in as the preview is. */
    source: ImageSource,
    onBack: () -> Unit,
    onSettings: (VoiceSettings) -> Unit,
    light: Boolean,
    onLight: () -> Unit,
    /** How much of a zoom the camera does itself, so that it is already in the picture from [source]. */
    byCamera: (Float) -> Float = { it },
    preview: @Composable (zoom: Float, colors: MagnifierColors, analyzer: TextFrameAnalyzer?) -> Unit
) {
    val settings by rememberUpdatedState(LocalVoiceSettings.current)
    val speaker = LocalSpeaker.current
    val scope = rememberCoroutineScope()
    var zoom by remember { mutableFloatStateOf(settings.magnifierZoom) }
    var frozen by remember { mutableStateOf<Frozen?>(null) }
    var freezing by remember { mutableStateOf(false) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val still = frozen
    val smallest = still?.base ?: Magnification.levels.first()
    var area by remember { mutableStateOf(IntSize.Zero) }
    var captionHeight by remember { mutableIntStateOf(0) }
    var typing by remember { mutableStateOf(false) }
    var typedWord by remember { mutableStateOf("") }
    var wanted by remember { mutableStateOf<String?>(null) }

    /** How much larger than the picture itself it is shown. */
    fun enlarged() = zoom.coerceAtLeast(1f).let { it / (frozen?.base ?: byCamera(it)) }

    /** [to], but not past the edges of the held picture. Its bottom can be moved up clear of the caption. */
    fun panTo(to: Offset) {
        val x = area.width * (enlarged() - 1) / 2
        val y = area.height * (enlarged() - 1) / 2
        pan = Offset(to.x.coerceIn(-x, x), to.y.coerceIn(-y - captionHeight, y))
    }

    fun say(text: String) {
        if (settings.speaksControls) speaker.speak(text)
    }

    fun freeze() {
        if (freezing) return
        freezing = true
        val base = byCamera(zoom)
        scope.launch {
            try {
                val picture = source.capture().fitForScreen()
                // The zoom may have changed while the picture was taken.
                zoom = zoom.coerceAtLeast(base)
                pan = Offset.Zero
                frozen = Frozen(picture, base)
                if (wanted == null) say("Held still. Drag to look around.")
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Log.e("ReadAloud.Magnifier", "capture failed", t)
                speaker.speak("The camera could not take a picture. Try again.")
            } finally {
                freezing = false
            }
        }
    }

    fun goLive() {
        frozen = null
        pan = Offset.Zero
        say("Moving again")
    }

    if (typing) {
        BackHandler { typing = false }
        FindEntry(
            typedWord,
            onChange = { typedWord = it },
            onFind = {
                wanted = typedWord.trim()
                typing = false
            },
            onBack = { typing = false }
        )
        return
    }
    val finding =
        rememberFinding(wanted) { w, h -> Magnification.visible(w, h, area.width, area.height, enlarged()) }
    BackHandler(enabled = finding != null) { wanted = null }
    LaunchedEffect(finding, still) {
        if (finding == null) return@LaunchedEffect
        if (still == null) {
            if (!finding.analyzer.enabled) finding.lookAround()
            return@LaunchedEffect
        }
        try {
            if (finding.lookIn(still.picture)) finding.mark?.let { panTo(it.fromMiddle(area, enlarged()) * -1f) }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e("ReadAloud.Magnifier", "finding failed", t)
            speaker.speak("Something went wrong. Try again.")
        }
    }

    VoiceScreen(
        title = if (finding == null) "Magnifier" else "Looking for ${finding.name}",
        hint =
            if (finding == null) {
                "Point the camera at something to see it larger. Tap the picture to hold it still. " +
                    "Below it: Zoom, Colors, Find, Light, Back."
            } else {
                "Move the phone slowly. I say where the word is, and put a box around it."
            },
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
                    .onSizeChanged { area = it }
                    .clip(shape)
                    .border(Dimens.border, Palette.YELLOW.toColor(), shape)
                    .voiceTarget(
                        label = if (still == null) "Hold still" else "Move again",
                        hint =
                            if (still == null) {
                                "Holds the picture still, so you can look at it without keeping the phone steady."
                            } else {
                                "Goes back to the moving camera picture."
                            },
                        onActivate = { if (frozen == null) freeze() else goLive() }
                    ).pointerInput(Unit) {
                        detectTransformGestures { _, drag, pinch, _ ->
                            val held = frozen
                            zoom = (zoom * pinch).coerceIn(held?.base ?: 1f, Magnification.MAX)
                            if (held != null) {
                                panTo(pan * pinch + drag)
                            }
                        }
                    }
            ) {
                // Stays under a held picture, so going back to it is instant.
                preview(zoom.coerceAtLeast(1f), settings.magnifierColors, finding?.analyzer)
                if (still != null) {
                    Image(
                        bitmap = remember(still) { still.picture.asImageBitmap() },
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        colorFilter =
                            Magnification.matrix(settings.magnifierColors)?.let {
                                ColorFilter.colorMatrix(ColorMatrix(it))
                            },
                        modifier =
                            Modifier.fillMaxSize().background(Palette.BLACK.toColor()).graphicsLayer {
                                val scale = zoom / still.base
                                scaleX = scale
                                scaleY = scale
                                translationX = pan.x
                                translationY = pan.y
                            }
                    )
                }
                finding?.mark?.let { MarkBox(it, enlarged(), pan) }
                Text(
                    when {
                        freezing -> "Hold on…"
                        finding != null -> finding.shown
                        still != null -> "Tap to move again"
                        else -> "Tap to hold still"
                    },
                    maxLines = 3,
                    style = MaterialTheme.typography.titleLarge,
                    color = Palette.YELLOW.toColor(),
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .onSizeChanged { captionHeight = it.height }
                            .background(Palette.BLACK.toColor())
                            .padding(12.dp)
                )
            }
            ButtonRow {
                VoiceButton(
                    label = "Zoom ${Magnification.name(zoom)}",
                    hint = "Makes the picture larger, and after the largest size small again. " +
                        "You can also pinch the picture.",
                    onActivate = {
                        zoom = Magnification.next(zoom, smallest)
                        if (zoom <= smallest) pan = Offset.Zero
                        onSettings(settings.copy(magnifierZoom = zoom))
                        say("Zoom ${Magnification.name(zoom)}")
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
                VoiceButton(
                    label = settings.magnifierColors.title,
                    hint = "Changes the colors of the picture, to make print stand out: " +
                        MagnifierColors.entries.joinToString(", ") { it.title.lowercase() } + ".",
                    onActivate = {
                        val all = MagnifierColors.entries
                        val next = all[(settings.magnifierColors.ordinal + 1) % all.size]
                        onSettings(settings.copy(magnifierColors = next))
                        say(next.title)
                    },
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
            val find: @Composable (Modifier) -> Unit = {
                VoiceButton(
                    label = if (finding == null) "Find" else "Stop",
                    hint =
                        if (finding == null) {
                            "Looks for a word or number you type, and puts a box around it."
                        } else {
                            "Stops looking for ${finding.name}."
                        },
                    onActivate = {
                        if (finding == null) {
                            typedWord = ""
                            typing = true
                        } else {
                            wanted = null
                        }
                    },
                    modifier = it.fillMaxHeight()
                )
            }
            // Three side by side leave more room for the picture, but large letters need two rows.
            val large = LocalDensity.current.fontScale > 1.15f
            if (large) ButtonRow { find(Modifier.weight(1f)) }
            ButtonRow {
                if (!large) find(Modifier.weight(1f))
                VoiceButton(
                    label = if (light) "Light on" else "Light off",
                    hint = "Turns the phone's flashlight on or off, for dim places.",
                    onActivate = onLight,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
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

/** From the middle of the picture to the middle of the word, in screen pixels. */
private fun Mark.fromMiddle(area: IntSize, enlarged: Float): Offset {
    val scale = Magnification.scale(width, height, area.width, area.height, enlarged)
    return Offset((box.left + box.right - width) / 2f, (box.top + box.bottom - height) / 2f) * scale
}

/** A yellow box with black edges around [mark], to stand out on any picture. */
@Composable
private fun MarkBox(mark: Mark, enlarged: Float, pan: Offset) = Canvas(Modifier.fillMaxSize()) {
    val area = IntSize(size.width.toInt(), size.height.toInt())
    val scale = Magnification.scale(mark.width, mark.height, area.width, area.height, enlarged)
    val room = 8.dp.toPx()
    // Where a word starts and ends in its line is an estimate: leave about a letter on each side.
    val sides = room + mark.box.height * scale * 0.4f
    val boxSize = Size(mark.box.width * scale + 2 * sides, mark.box.height * scale + 2 * room)
    val at = center + pan + mark.fromMiddle(area, enlarged) - Offset(boxSize.width / 2, boxSize.height / 2)
    val round = CornerRadius(room)
    drawRoundRect(Palette.BLACK.toColor(), at, boxSize, round, Stroke(12.dp.toPx()))
    drawRoundRect(Palette.YELLOW.toColor(), at, boxSize, round, Stroke(6.dp.toPx()))
}

/** Android refuses to draw very large bitmaps. */
private fun Bitmap.fitForScreen(): Bitmap {
    val long = maxOf(width, height)
    if (long <= MAX_SIDE) return this
    return Bitmap.createScaledBitmap(this, width * MAX_SIDE / long, height * MAX_SIDE / long, true)
}

private const val MAX_SIDE = 4096
