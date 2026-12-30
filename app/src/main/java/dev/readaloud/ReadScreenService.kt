package dev.readaloud

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.Display
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import dev.readaloud.ui.voice.Feedback
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Android's accessibility button or shortcut, or the app's own [FloatingButton], in any app. Does
 * what "Speak" in Android's menu for selected text does (T30). With nothing selected it says so;
 * only a second press takes a picture of the screen and opens Read Aloud with its text (T28).
 */
class ReadScreenService : AccessibilityService() {
    private val app get() = application as ReadAloudApp
    private val pressed =
        object : AccessibilityButtonController.AccessibilityButtonCallback() {
            override fun onClicked(controller: AccessibilityButtonController) = read()
        }

    private val button by lazy { FloatingButton(this, { app.settings.haptics }, ::read) }

    /** The button must not cover text in the picture. */
    private val takingPicture = MutableStateFlow(false)
    private val scope = MainScope()
    private var reading: Job? = null

    /** Until when another press reads the whole screen. */
    private var screenUntil = 0L
    private var showing: Job? = null

    override fun onServiceConnected() {
        // Views are remembered until an event says they changed, and this service gets no events.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) isCacheEnabled = false
        accessibilityButtonController.registerAccessibilityButtonCallback(pressed)
        _on.value = true
        showing = scope.launch {
            combine(app.settingsFlow, MainActivity.inFront, takingPicture) { settings, inFront, picture ->
                settings.buttonSide.takeIf { !inFront && !picture }
            }.collect(button::show)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        _on.value = false
        showing?.cancel()
        button.show(null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    /** Pressed again while selected text is being read, with nothing new selected: stops it. */
    private fun read() {
        // Two taps in a row are one press: the second would undo the first.
        if (reading?.isActive == true) return
        reading = scope.launch {
            val selected = SelectedText(this@ReadScreenService)
            val text = selected.reported()
            when {
                selected.speakFromMenu() -> log("menu")

                SelectionService.end() -> log("stop")

                text != null -> {
                    log("selection")
                    startForegroundService(SelectionService.read(this@ReadScreenService, text))
                }

                SystemClock.elapsedRealtime() > screenUntil -> {
                    log("nothing")
                    screenUntil = SystemClock.elapsedRealtime() + SCREEN_OFFER_MS
                    app.helpVoice.speak(NOTHING)
                    Toast.makeText(this@ReadScreenService, NOTHING, Toast.LENGTH_LONG).show()
                }

                else -> {
                    log("screen")
                    screenUntil = 0
                    takingPicture.value = true
                    delay(HIDE_MS)
                    readScreen()
                }
            }
            delay(DOUBLE_PRESS_MS)
            takingPicture.value = false
        }
    }

    /** scripts/e2e.sh checks this line. */
    private fun log(what: String) {
        if (BuildConfig.DEBUG) Log.i("ReadAloud.Screen", "pressed: $what")
    }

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
        private const val NOTHING = "No text is selected. Press again to read the whole screen."
        private const val SCREEN_OFFER_MS = 10_000L
        private const val HIDE_MS = 150L
        private const val DOUBLE_PRESS_MS = 1_000L
        private val _on = MutableStateFlow(false)

        /** Whether it is turned on in Android's settings. */
        val on: StateFlow<Boolean> = _on.asStateFlow()
    }
}
