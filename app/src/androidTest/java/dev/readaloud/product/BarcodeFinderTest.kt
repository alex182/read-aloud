package dev.readaloud.product

import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import dev.readaloud.camera.BarcodeFinder
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BarcodeFinderTest {
    private fun codes(asset: String): List<String> {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val picture = assets.open("barcode/$asset.png").use(BitmapFactory::decodeStream)
        val finder = BarcodeFinder()
        return try {
            BarcodeFinder.codes(Tasks.await(finder.process(InputImage.fromBitmap(picture, 0))))
        } finally {
            finder.close()
        }
    }

    @Test
    fun findsAUpc() = assertEquals(listOf("0049000006346"), codes("upc_a"))

    @Test
    fun findsAShortUpcAsTheFullNumber() = assertEquals(listOf("0042100005264"), codes("upc_e"))
}
