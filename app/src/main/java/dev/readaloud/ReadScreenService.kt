package dev.readaloud

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import dev.readaloud.ui.voice.Feedback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reads the screen of whatever app is open (T28). Android's accessibility button or shortcut takes
 * one picture of the screen, and Read Aloud opens with its text. It does nothing at other times.
 */
class ReadScreenService : AccessibilityService() {
    private val app get() = application as ReadAloudApp
    private val pressed =
        object : AccessibilityButtonController.AccessibilityButtonCallback() {
            override fun onClicked(controller: AccessibilityButtonController) = readScreen()
        }

    override fun onServiceConnected() {
        accessibilityButtonController.registerAccessibilityButtonCallback(pressed)
        _on.value = true
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _on.value = false
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    private fun readScreen() = takeScreenshot(
        Display.DEFAULT_DISPLAY,
        mainExecutor,
        object : TakeScreenshotCallback {
            override fun onSuccess(screenshot: ScreenshotResult) {
                val picture =
                    screenshot.hardwareBuffer.use { buffer ->
                        Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    }
                if (picture == null) return onFailure(ERROR_TAKE_SCREENSHOT_INTERNAL_ERROR)
                app.feedback.earcon(Feedback.Earcon.CAPTURED)
                app.screenPicture = picture.withoutBars()
                startActivity(
                    Intent(this@ReadScreenService, MainActivity::class.java)
                        .setAction(MainActivity.ACTION_READ_SCREEN)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }

            override fun onFailure(errorCode: Int) {
                // Pressed twice: the first press is being handled.
                if (errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return
                Log.w("ReadAloud.Screen", "no picture of the screen: $errorCode")
                app.voice.speak("I can't read this screen.")
            }
        }
    )

    /** Leaves out the clock and the navigation buttons. */
    private fun Bitmap.withoutBars(): Bitmap {
        val bars =
            getSystemService(WindowManager::class.java).currentWindowMetrics.windowInsets
                .getInsets(WindowInsets.Type.systemBars())
        val w = width - bars.left - bars.right
        val h = height - bars.top - bars.bottom
        return if (w <= 0 || h <= 0) this else Bitmap.createBitmap(this, bars.left, bars.top, w, h)
    }

    companion object {
        private val _on = MutableStateFlow(false)

        /** Whether it is turned on in Android's settings. */
        val on: StateFlow<Boolean> = _on.asStateFlow()
    }
}
