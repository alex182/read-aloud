package dev.readaloud

import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** "Read aloud" in Android's menu for selected text. */
@RunWith(AndroidJUnit4::class)
class SelectedTextTest {
    @get:Rule val rule = createEmptyComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun isOfferedForSelectedText() {
        val menu = Intent(Intent.ACTION_PROCESS_TEXT).setType("text/plain").setPackage(context.packageName)
        val offered = context.packageManager.queryIntentActivities(menu, 0)
        assertEquals(listOf("Read aloud"), offered.map { it.loadLabel(context.packageManager).toString() })
    }

    @Test
    fun readsTheSelectionAndGoesBackToTheOtherApp() {
        val selected =
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_PROCESS_TEXT)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_PROCESS_TEXT, "Milk\nTwo eggs")
        ActivityScenario.launch<MainActivity>(selected).use { scenario ->
            // Lines stay apart: they are list items, not wrapped print.
            rule.waitUntil(10_000) { rule.onAllNodesWithText("Milk").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Two eggs").assertExists()
            // There is no picture to read again with the other model.
            rule.onNodeWithContentDescription("More").assertExists()
            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            rule.waitUntil(10_000) { scenario.state == Lifecycle.State.CREATED }
        }
    }
}
