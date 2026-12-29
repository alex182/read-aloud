package dev.readaloud

import android.app.NotificationManager
import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** "Speak" in Android's menu for selected text. */
@RunWith(AndroidJUnit4::class)
class SelectedTextTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val speech get() = (context.applicationContext as ReadAloudApp).plainSpeaker.state.value
    private val player
        get() = context.getSystemService(NotificationManager::class.java).activeNotifications.singleOrNull()

    private fun select(text: String) = context.startActivity(
        Intent(context, ReadSelectionActivity::class.java)
            .setAction(Intent.ACTION_PROCESS_TEXT)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    private fun waitFor(what: String, condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 30_000
        while (!condition()) {
            assertTrue("$what: $speech", SystemClock.elapsedRealtime() < end)
            SystemClock.sleep(50)
        }
    }

    private fun press(button: String) = player!!.notification.actions.first { it.title == button }.actionIntent.send()

    @After
    fun quiet() = instrumentation.runOnMainSync { SelectionService.end() }

    @Test
    fun isOfferedForSelectedText() {
        val menu = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(context.packageName)
        val offered = context.packageManager.queryIntentActivities(menu, 0)
        assertEquals(listOf("Speak"), offered.map { it.loadLabel(context.packageManager).toString() })
    }

    @Test
    fun readsWithoutOpeningTheApp() {
        val app = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
        select("Milk\nTwo eggs")
        // Lines stay apart: they are list items, not wrapped print.
        waitFor("reading") { speech.speaking && speech.sentences == listOf("Milk", "Two eggs") }
        waitFor("player") { player != null }
        waitFor("finished") { !speech.speaking && speech.currentSentence == 1 }
        waitFor("player gone") { player == null }
        assertEquals(0, app.hits)
    }

    @Test
    fun thePlayerPausesResumesAndStops() {
        select(LONG)
        waitFor("reading") { speech.speaking }
        waitFor("pause button") { player?.notification?.actions?.any { it.title == "Pause" } == true }
        press("Pause")
        waitFor("paused") { !speech.speaking }
        waitFor("resume button") { player?.notification?.actions?.any { it.title == "Resume" } == true }
        press("Resume")
        waitFor("resumed") { speech.speaking }
        press("Stop")
        waitFor("stopped") { !speech.speaking && player == null }
    }

    @Test
    fun newTextReplacesTheOld() {
        select(LONG)
        waitFor("reading") { speech.speaking }
        select("Something else.")
        waitFor("the new text") { speech.speaking && speech.sentences == listOf("Something else.") }
        // Right after the end, while the service may still be closing.
        waitFor("finished") { !speech.speaking }
        select("Once more.")
        waitFor("the last text") { speech.speaking && speech.sentences == listOf("Once more.") }
    }

    @Test
    fun openingTheAppEndsIt() {
        select(LONG)
        waitFor("reading") { speech.speaking && player != null }
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        waitFor("player gone") { player == null }
        waitFor("quiet") { !speech.speaking || !LONG.startsWith(speech.sentences.first()) }
    }

    private companion object {
        const val LONG = "One is the first sentence of this text. Two is the second sentence of this text. " +
            "Three is the third sentence of this text. Four is the fourth sentence of this text."
    }
}
