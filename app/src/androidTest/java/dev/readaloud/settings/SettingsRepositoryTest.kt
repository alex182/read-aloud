package dev.readaloud.settings

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.readaloud.ui.voice.ActivationMode
import dev.readaloud.ui.voice.ButtonSide
import dev.readaloud.ui.voice.MagnifierColors
import dev.readaloud.ui.voice.OcrModel
import dev.readaloud.ui.voice.ReadingColors
import dev.readaloud.ui.voice.VoiceSettings
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsRepositoryTest {
    private val repo = SettingsRepository(InstrumentationRegistry.getInstrumentation().targetContext)

    @Test
    fun savesAndReadsBackEverySetting() = runBlocking<Unit> {
        val before = repo.settings.first()
        try {
            val changed =
                VoiceSettings(
                    speech = false,
                    speechRate = 1.5f,
                    textScale = 1.7f,
                    readingColors = ReadingColors.YELLOW_ON_BLACK,
                    activationMode = ActivationMode.DOUBLE_TAP,
                    haptics = false,
                    earcons = false,
                    volumeKeys = false,
                    headsetButton = false,
                    buttonSide = ButtonSide.LEFT,
                    aimingHelp = false,
                    aimingBeeps = true,
                    autoCapture = true,
                    liveReading = true,
                    barcodes = false,
                    expiryDates = false,
                    medicineFirst = false,
                    magnifierZoom = 5f,
                    magnifierColors = MagnifierColors.YELLOW_ON_BLACK,
                    nutrientsFirst = listOf("Sodium", "", "Added Sugars"),
                    ocrModel = OcrModel.ML_KIT
                )
            repo.save(changed)
            assertEquals(changed, repo.settings.first())
        } finally {
            repo.save(before)
        }
    }
}
