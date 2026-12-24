package dev.readaloud.ui.photo

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.readaloud.document.RecentImages
import dev.readaloud.ui.reader.PermissionCopy
import dev.readaloud.ui.reader.PermissionGate
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen

private val PHOTOS_COPY =
    PermissionCopy(
        neededTitle = "Photos needed",
        neededHint =
            "To find your newest screenshot or photo, Read Aloud needs to see your pictures. " +
                "Tap Allow photos, at the top. Android will then ask; choose Allow all.",
        neededBody = "To find your newest screenshot or photo, Read Aloud needs to see your pictures. " +
            "Nothing leaves your phone.",
        allowLabel = "Allow photos",
        allowHint = "Asks Android to let Read Aloud see your pictures. Choose Allow all.",
        beforeDialog = "Choose Allow all.",
        offTitle = "Photos are off",
        offHint =
            "Read Aloud can't see your pictures. Tap Open settings, at the top. " +
                "In Settings choose Permissions, then Photos and videos, then Allow all. Then come back.",
        offBody = "Read Aloud can't see your pictures. Turn it on in Settings, under Permissions, Photos and videos."
    )

/** Choose what to read: the newest screenshot, the newest photo, or any picture or PDF. */
@Composable
fun PhotoScreen(onOpen: (uri: Uri, intro: String?) -> Unit, onOtherApps: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val speaker = LocalSpeaker.current
    var wantRecent by remember { mutableStateOf<RecentImages.Kind?>(null) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) onOpen(uri, null) else speaker.speak("Nothing chosen.")
        }

    val kind = wantRecent
    if (kind != null) {
        // Only the "newest" buttons need the photos permission; the file picker doesn't.
        PermissionGate(Manifest.permission.READ_MEDIA_IMAGES, PHOTOS_COPY, onBack = { wantRecent = null }) {
            LaunchedEffect(kind) {
                val found = RecentImages.newest(context, kind)
                wantRecent = null
                if (found == null) {
                    speaker.speak("There is no ${kind.noun} on this phone.")
                } else {
                    onOpen(found.uri, "Reading the ${kind.noun} from ${RecentImages.age(found.addedEpochSeconds)}.")
                }
            }
        }
        return
    }

    VoiceScreen(
        title = "Read a photo",
        hint = "Five buttons, top to bottom: Newest screenshot, Newest photo, Choose a file, Other apps, Back.",
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Text(
                "Read a photo",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
            VoiceButton(
                "Newest screenshot",
                { wantRecent = RecentImages.Kind.SCREENSHOT },
                Modifier.fillMaxWidth().weight(1f),
                hint = "Reads the last screenshot you took."
            )
            VoiceButton(
                "Newest photo",
                { wantRecent = RecentImages.Kind.PHOTO },
                Modifier.fillMaxWidth().weight(1f),
                hint = "Reads the last photo taken with the camera app."
            )
            VoiceButton(
                "Choose a file",
                {
                    speaker.speak("Opening Android's file picker. It does not speak, so you may need help to choose.")
                    picker.launch(arrayOf("image/*", "application/pdf"))
                },
                Modifier.fillMaxWidth().weight(1f),
                hint = "Opens Android's file picker to choose a picture or PDF. The picker does not speak."
            )
            VoiceButton(
                "Other apps",
                onOtherApps,
                Modifier.fillMaxWidth().weight(1f),
                hint = "Sets up a button that reads the screen of any app you are in."
            )
            VoiceButton("Back", onBack, Modifier.fillMaxWidth().weight(1f), hint = "Goes back to the main screen.")
        }
    }
}
