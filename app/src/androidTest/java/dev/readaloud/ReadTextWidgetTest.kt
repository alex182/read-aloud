package dev.readaloud

import android.appwidget.AppWidgetManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReadTextWidgetTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Test
    fun isOfferedToTheHomeScreen() {
        val offered = AppWidgetManager.getInstance(context).getInstalledProvidersForPackage(context.packageName, null)
        assertEquals(listOf(ReadTextWidget::class.java.name), offered.map { it.provider.className })
    }

    @Test
    fun isOneLabelledButtonAtEverySize() {
        val density = context.resources.displayMetrics.density
        for ((w, h) in listOf(45 to 45, 57 to 57, 70 to 90, 110 to 50, 180 to 50, 181 to 180, 360 to 180)) {
            instrumentation.runOnMainSync {
                val view = ReadTextWidget.views(context).apply(context, FrameLayout(context))
                assertTrue(view.hasOnClickListeners())
                assertEquals("Read text with the camera", view.contentDescription)
                val width = (w * density).toInt()
                val height = (h * density).toInt()
                view.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                )
                view.layout(0, 0, width, height)
                // Both words are whole, at most one to a line.
                val words = ((view as ViewGroup).getChildAt(0) as TextView).layout
                assertTrue("$w x $h: too tall", words.height <= height)
                val lines = (0 until words.lineCount).map {
                    words.text.substring(words.getLineStart(it), words.getLineEnd(it)).trim()
                }
                assertTrue("$w x $h: $lines", lines == listOf("Read text") || lines == listOf("Read", "text"))
                val picture = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(picture))
                File(context.cacheDir, "widget-$w.png").outputStream().use {
                    picture.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
        }
    }

    @Test
    fun tappingItOpensTheCameraScreen() {
        val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
        instrumentation.runOnMainSync {
            ReadTextWidget.views(context).apply(context, FrameLayout(context)).performClick()
        }
        val opened = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
        assertEquals(MainActivity.ACTION_READ_TEXT, opened?.intent?.action)
        opened.finish()
    }
}
