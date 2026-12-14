package dev.readaloud.document

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.readaloud.ocr.MlKitOcrEngine
import dev.readaloud.ocr.OcrResult
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DocumentLoaderTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private var ocrCalls = 0
    private val ocr =
        object : dev.readaloud.ocr.OcrEngine {
            val real = MlKitOcrEngine()

            override suspend fun recognize(bitmap: android.graphics.Bitmap): OcrResult {
                ocrCalls++
                return real.recognize(bitmap)
            }
        }
    private val loader = DocumentLoader(context, ocr)

    private fun file(asset: String): Uri {
        val f = File(context.cacheDir, asset.substringAfterLast('/'))
        inst.context.assets.open(asset).use { input -> f.outputStream().use { input.copyTo(it) } }
        return Uri.fromFile(f)
    }

    @Test
    fun textPdfUsesItsTextLayerWithPageMarkers() = runBlocking<Unit> {
        val progress = mutableListOf<String>()
        val text = loader.load(file("pdf/text.pdf")) { progress += it }
        assertTrue(text, text.startsWith("Page 1."))
        assertTrue(text, text.contains("The amount due is 42 dollars and 10 cents."))
        assertTrue(text, text.contains("Page 2.\n\nPlease pay by December 20."))
        assertEquals(listOf("Page 1 of 2", "Page 2 of 2"), progress)
        assertEquals("no OCR needed", 0, ocrCalls)
    }

    @Test
    fun scannedPdfIsReadWithOcr() = runBlocking<Unit> {
        val text = loader.load(file("pdf/scanned.pdf")) {}
        assertTrue(text, text.contains("AMOXICILLIN"))
        assertTrue(text, text.contains("Do not take with alcohol"))
        assertEquals(1, ocrCalls)
    }

    @Test
    fun imageFile() = runBlocking<Unit> {
        val text = loader.load(file("ocr/sign.png")) {}
        assertTrue(text, text.contains("PLATFORM 2"))
    }
}
