package dev.readaloud.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Real text detection on test images framed well and badly, through [AimingAdvisor]. */
@RunWith(AndroidJUnit4::class)
class AimingAdvisorDeviceTest {
    private val engine = MlKitOcrEngine()

    private fun asset(name: String): Bitmap =
        InstrumentationRegistry.getInstrumentation().context.assets.open("ocr/$name.png").use {
            BitmapFactory.decodeStream(it)
        }

    private fun advise(b: Bitmap): Advice = runBlocking {
        val r = engine.recognize(b)
        AimingAdvisor.advise(b.width, b.height, r.blocks.flatMap { it.lines }.map { it.box })
    }

    /** The image small in the middle of a big gray frame: like holding the phone too far away. */
    private fun far(b: Bitmap, factor: Int): Bitmap {
        val out = Bitmap.createBitmap(b.width * factor, b.height * factor, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.rgb(90, 80, 70))
            drawBitmap(b, (out.width - b.width) / 2f, (out.height - b.height) / 2f, null)
        }
        return out
    }

    @Test fun wellFramedLabelIsGood() = assertEquals(Advice.GOOD, advise(asset("medicine")))

    @Test fun textCutOffAtTheTopSaysMoveUp() {
        val sign = asset("sign")
        // Crop through the middle of "PLATFORM 2".
        assertEquals(Advice.MOVE_UP, advise(Bitmap.createBitmap(sign, 0, 260, sign.width, sign.height - 260)))
    }

    @Test fun textCutOffAtTheRightSaysMoveRight() {
        val sign = asset("sign")
        assertEquals(Advice.MOVE_RIGHT, advise(Bitmap.createBitmap(sign, 0, 0, 900, sign.height)))
    }

    @Test fun tinyTextSaysMoveCloser() = assertEquals(Advice.MOVE_CLOSER, advise(far(asset("letter"), 3)))

    @Test fun blankSaysNoText() = assertEquals(
        Advice.NO_TEXT,
        advise(Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) })
    )
}
