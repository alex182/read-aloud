package dev.readaloud.ui.photo

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.readaloud.ReadScreenService
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.voice.ButtonRow
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen

private const val OFF =
    "Read my screen reads the text you selected in any app, or the whole screen, when you press a button. " +
        "To turn it on, tap Open settings, " +
        "then choose Read my screen, and turn on both the service and its shortcut. " +
        "If Android says the setting is restricted, come back and tap App info. There, open the menu at the " +
        "top right, choose Allow restricted settings, and try again."
private const val ON =
    "Read my screen is on. In any app, press the accessibility button or the shortcut you chose. " +
        "If you selected some text, I read just that, and you stay in the app. Press again to stop. " +
        "If nothing is selected, press twice to read the whole screen: I take one picture of it. " +
        "Back takes you to that app again. " +
        "To choose the side the button is on, go to Settings, Buttons and keys. " +
        "To turn it off, tap Open settings."

/** How to turn on [ReadScreenService], which only the user can do, in Android's settings. */
@Composable
fun OtherAppSetupScreen(onBack: () -> Unit) {
    val on by ReadScreenService.on.collectAsState()
    OtherAppSetupContent(on, onBack)
}

@Composable
fun OtherAppSetupContent(on: Boolean, onBack: () -> Unit) {
    val context = LocalContext.current
    val text = if (on) ON else OFF
    VoiceScreen(
        title = if (on) "Other apps, on" else "Other apps, off",
        hint = text,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Text(
                "Other apps",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())
            )
            ButtonRow {
                VoiceButton(
                    "Open settings",
                    { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    Modifier.weight(1f).fillMaxHeight(),
                    hint = "Opens Android's accessibility settings. Choose Read my screen there."
                )
                if (!on) {
                    VoiceButton(
                        "App info",
                        {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                )
                            )
                        },
                        Modifier.weight(1f).fillMaxHeight(),
                        hint = "For when Android says the setting is restricted. Open the menu at the top right, " +
                            "and choose Allow restricted settings."
                    )
                }
            }
            ButtonRow {
                VoiceButton("Back", onBack, Modifier.weight(1f).fillMaxHeight(), hint = "Goes back.")
            }
        }
    }
}
