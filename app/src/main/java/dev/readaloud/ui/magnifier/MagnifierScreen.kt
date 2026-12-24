package dev.readaloud.ui.magnifier

import android.graphics.Bitmap
import android.util.Log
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
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.readaloud.camera.CameraHandle
import dev.readaloud.camera.CameraPreview
import dev.readaloud.camera.ImageSource
import dev.readaloud.camera.switchLight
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
            preview = { zoom, colors ->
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
    preview: @Composable (zoom: Float, colors: MagnifierColors) -> Unit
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
                say("Held still. Drag to look around.")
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

    VoiceScreen(
        title = "Magnifier",
        hint = "Point the camera at something to see it larger. Tap the picture to hold it still. " +
            "Below it: Zoom, Colors, Light, Back.",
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
                                // Not past the edges of the picture.
                                val scale = zoom / held.base
                                val x = size.width * (scale - 1) / 2
                                val y = size.height * (scale - 1) / 2
                                pan = (pan * pinch + drag).let { Offset(it.x.coerceIn(-x, x), it.y.coerceIn(-y, y)) }
                            }
                        }
                    }
            ) {
                // Stays under a held picture, so going back to it is instant.
                preview(zoom.coerceAtLeast(1f), settings.magnifierColors)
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
                Text(
                    when {
                        freezing -> "Hold on…"
                        still != null -> "Tap to move again"
                        else -> "Tap to hold still"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    color = Palette.YELLOW.toColor(),
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Palette.BLACK.toColor())
                            .padding(vertical = 12.dp)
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
            ButtonRow {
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

/** Android refuses to draw very large bitmaps. */
private fun Bitmap.fitForScreen(): Bitmap {
    val long = maxOf(width, height)
    if (long <= MAX_SIDE) return this
    return Bitmap.createScaledBitmap(this, width * MAX_SIDE / long, height * MAX_SIDE / long, true)
}

private const val MAX_SIDE = 4096
