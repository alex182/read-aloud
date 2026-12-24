package dev.readaloud.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.readaloud.FakeSpeaker
import dev.readaloud.camera.ImageSource
import dev.readaloud.ui.magnifier.MagnifierContent
import dev.readaloud.ui.theme.ReadAloudTheme
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.MagnifierColors
import dev.readaloud.ui.voice.VoiceSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MagnifierScreenTest {
    @get:Rule val rule = createComposeRule()

    private val speaker = FakeSpeaker()
    private var settings by mutableStateOf(VoiceSettings())
    private var seen = 0f to MagnifierColors.NATURAL

    private fun show(byCamera: (Float) -> Float = { it }, source: ImageSource) {
        rule.enableAccessibilityChecks()
        rule.setContent {
            CompositionLocalProvider(LocalSpeaker provides speaker, LocalVoiceSettings provides settings) {
                ReadAloudTheme {
                    Surface(Modifier.fillMaxSize()) {
                        MagnifierContent(
                            source = source,
                            byCamera = byCamera,
                            onBack = {},
                            onSettings = { settings = it },
                            light = false,
                            onLight = {},
                            preview = { zoom, colors, _ -> seen = zoom to colors }
                        )
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun tap(label: String) {
        rule.onNodeWithContentDescription(label).performTouchInput { click() }
        rule.waitForIdle()
    }

    @Test
    fun zoomAndColorsChangeThePictureAndAreSaved() {
        show { error("not used") }
        assertEquals(2f to MagnifierColors.NATURAL, seen)
        tap("Zoom 2")
        assertEquals("Zoom 3", speaker.last)
        tap("Natural colors")
        assertEquals(3f to MagnifierColors.BLACK_ON_WHITE, seen)
        assertEquals(3f to MagnifierColors.BLACK_ON_WHITE, settings.magnifierZoom to settings.magnifierColors)
    }

    @Test
    fun holdsStillAndMovesAgain() {
        show { Bitmap.createBitmap(6000, 8000, Bitmap.Config.RGB_565).apply { eraseColor(Color.GRAY) } }
        tap("Hold still")
        rule.waitUntil(5_000) { speaker.last == "Held still. Drag to look around." }
        // Never smaller than it was taken: 2, 3, 5, 8, 2.
        for (z in listOf("Zoom 2", "Zoom 3", "Zoom 5", "Zoom 8")) tap(z)
        rule.onNodeWithContentDescription("Zoom 2").assertExists()
        tap("Move again")
        rule.onNodeWithContentDescription("Hold still").assertExists()
    }

    @Test
    fun heldPictureIsAsLargeAsThePreview() {
        // A green band across the middle; the camera can't zoom at all.
        val picture = Bitmap.createBitmap(300, 400, Bitmap.Config.ARGB_8888)
        for (x in 0 until 300) {
            for (y in 0 until 400) picture.setPixel(x, y, if (y in 180 until 220) Color.GREEN else Color.RED)
        }
        show(byCamera = { 1f }) { picture }
        tap("Hold still")
        rule.waitUntil(5_000) { speaker.last == "Held still. Drag to look around." }
        val shown = rule.onNodeWithContentDescription("Move again").captureToImage().toPixelMap()
        val x = shown.width / 2
        val green = (0 until shown.height).count { shown[x, it].let { c -> c.green > 0.9f && c.red < 0.1f } }
        // 40 of 400 rows, scaled to fill the area (at least its height), times the zoom of 2.
        assertTrue("green rows: $green of ${shown.height}", green >= shown.height * 0.1f * 2 * 0.95f)
        // Zooming in again starts from the whole picture.
        for (z in listOf("Zoom 2", "Zoom 3", "Zoom 5", "Zoom 8")) tap(z)
        rule.onNodeWithContentDescription("Zoom 1").assertExists()
    }

    private fun lookFor(word: String) {
        tap("Find")
        rule.onNodeWithContentDescription("Word to find").performTextInput(word)
        tap("Find")
    }

    /** Whether the yellow box is in the picture, inside the border and above the caption. */
    private fun boxShown(): Boolean {
        val shown = rule.onNodeWithContentDescription("Move again").captureToImage().toPixelMap()
        return (shown.height / 20 until shown.height * 3 / 4).any { y ->
            (shown.width / 20 until shown.width * 19 / 20).count { x ->
                shown[x, y].let { it.red > 0.9f && it.green > 0.75f && it.blue < 0.3f }
            } > shown.width / 5
        }
    }

    @Test
    fun findsAWordInAHeldPicture() {
        val picture =
            InstrumentationRegistry.getInstrumentation().context.assets.open("ocr/medicine.png").use {
                BitmapFactory.decodeStream(it)
            }
        // The screen does all the zooming, so the word has to be brought into view.
        settings = VoiceSettings(magnifierZoom = 3f)
        show(byCamera = { 1f }) { picture }
        tap("Hold still")
        rule.waitUntil(5_000) { speaker.last == "Held still. Drag to look around." }
        lookFor("alcohol")
        rule.waitUntil(15_000) { speaker.last!!.startsWith("Found. Do not take with alcohol") }
        rule.waitForIdle()
        assertTrue(boxShown())
        tap("Stop")
        rule.onNodeWithContentDescription("Find").assertExists()
        assertFalse(boxShown())
        lookFor("gate 12")
        rule.waitUntil(15_000) { speaker.last == "I can't find gate 12 in this picture." }
        // Still looking once the picture moves.
        tap("Move again")
        rule.onNodeWithText("Looking for gate 12").assertExists()
    }

    @Test
    fun saysWhenThePictureFails() {
        show { error("no camera") }
        tap("Hold still")
        rule.waitUntil(5_000) { speaker.last!!.startsWith("The camera could not take a picture") }
        rule.onNodeWithContentDescription("Hold still").assertExists()
    }
}
