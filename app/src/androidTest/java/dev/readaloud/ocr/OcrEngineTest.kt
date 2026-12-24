package dev.readaloud.ocr

import android.graphics.BitmapFactory
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs OCR on the photo-like test images (tools/make_test_images.py) and compares with the text
 * a reader should hear: words found (recall) and words in the right order (LCS).
 */
abstract class OcrEngineTest(private val engine: OcrEngine) {
    private val assets = InstrumentationRegistry.getInstrumentation().context.assets

    private fun words(s: String) = s
        .lowercase()
        .split(Regex("""[^\p{L}\p{N}]+"""))
        .filter { it.isNotEmpty() }

    private fun lcs(a: List<String>, b: List<String>): Int {
        val dp = Array(a.size + 1) { IntArray(b.size + 1) }
        for (i in a.indices) {
            for (j in b.indices) {
                dp[i + 1][j + 1] = if (a[i] == b[j]) dp[i][j] + 1 else maxOf(dp[i][j + 1], dp[i + 1][j])
            }
        }
        return dp[a.size][b.size]
    }

    protected fun check(name: String) = runBlocking {
        val bmp = assets.open("ocr/$name.png").use { BitmapFactory.decodeStream(it) }
        val expected = assets.open("ocr/$name.txt").bufferedReader().readText()
        val result = engine.recognize(bmp)
        val exp = words(expected)
        val got = words(result.text)
        val recall = exp.count { it in got }.toDouble() / exp.size
        val order = lcs(exp, got).toDouble() / exp.size
        Log.i(
            "OcrTest",
            "$name: recall=%.2f order=%.2f %d ms\n%s".format(recall, order, result.millis, result.text)
        )
        assertTrue("$name recall $recall:\n${result.text}", recall >= 0.9)
        assertTrue("$name order $order:\n${result.text}", order >= 0.85)
    }

    @Test fun letter() = check("letter")

    @Test fun medicine() = check("medicine")

    @Test fun sign() = check("sign")

    @Test fun menu() = check("menu")

    @Test fun columns() = check("columns")

    /** Nutrition labels must be exact: a value read with the wrong nutrient is worse than none. */
    private fun checkExactly(name: String) = runBlocking<Unit> {
        val bmp = assets.open("ocr/$name.png").use { BitmapFactory.decodeStream(it) }
        val expected = assets.open("ocr/$name.txt").bufferedReader().readText()
        assertEquals(expected.trim(), engine.recognize(bmp).text)
    }

    @Test fun nutritionTilted() = checkExactly("nutrition")

    @Test fun nutritionOnACan() = checkExactly("nutrition_can")

    @Test fun nutritionPerServingAndContainer() = checkExactly("nutrition_dual")

    /** The same words in the same order; where lines and paragraphs break is up to the engine. */
    private fun checkWords(name: String) = runBlocking<Unit> {
        val bmp = assets.open("ocr/$name.png").use { BitmapFactory.decodeStream(it) }
        val expected = assets.open("ocr/$name.txt").bufferedReader().readText()
        assertEquals(words(expected).joinToString(" "), words(engine.recognize(bmp).text).joinToString(" "))
    }

    @Test fun prescriptionLabel() = checkWords("prescription")

    @Test fun drugFactsPanel() = checkWords("drug_facts")
}

/** One of each for all tests: JUnit makes a new test object per test, and the models are large. */
private object Engines {
    val mlKit by lazy { MlKitOcrEngine() }
    val paddle by lazy { PaddleOcrEngine(InstrumentationRegistry.getInstrumentation().targetContext) }
}

@RunWith(AndroidJUnit4::class)
class MlKitOcrEngineTest : OcrEngineTest(Engines.mlKit)

@RunWith(AndroidJUnit4::class)
class PaddleOcrEngineTest : OcrEngineTest(Engines.paddle) {
    /** Long lines of small capitals, at an angle: every ingredient must be there. */
    @Test fun ingredients() = check("ingredients")
}
