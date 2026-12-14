package dev.readaloud.ui.reader

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen

private fun Context.hasCamera() =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/**
 * Shows [content] once the camera permission is granted. Until then, a self-voicing screen
 * explains why it's needed and how to answer Android's (not self-voicing) permission dialog.
 */
@Composable
fun CameraPermissionGate(onBack: () -> Unit, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val speaker = LocalSpeaker.current
    var granted by remember { mutableStateOf(context.hasCamera()) }
    var blocked by remember { mutableStateOf(false) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            granted = ok
            if (!ok) {
                // After a denial Android stops showing the dialog if the user also chose "don't ask
                // again", or on the second denial; then only Settings can turn it on.
                val activity = context.activity()
                blocked =
                    activity == null ||
                    !activity.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)
            }
        }
    // Re-check when coming back from the system Settings app.
    LifecycleResumeEffect(Unit) {
        granted = context.hasCamera()
        onPauseOrDispose {}
    }

    if (granted) {
        content()
        return
    }
    if (!blocked) {
        PermissionScreen(
            title = "Camera needed",
            hint =
                "Read Aloud needs the camera to see text. Tap Allow camera, at the top. " +
                    "Android will then ask you; choose the top button of its three, While using the app.",
            body = "Read Aloud needs the camera to see text. Nothing leaves your phone.",
            actionLabel = "Allow camera",
            actionHint = "Asks Android for the camera. Choose While using the app, the top button.",
            onAction = {
                speaker.speak("Choose the top button, While using the app.")
                launcher.launch(Manifest.permission.CAMERA)
            },
            onBack = onBack
        )
    } else {
        PermissionScreen(
            title = "Camera is off",
            hint =
                "The camera is turned off for Read Aloud. Tap Open settings, at the top. " +
                    "In Settings choose Permissions, then Camera, then Allow only while using the app. Then come back.",
            body = "The camera is turned off for Read Aloud. Turn it on in Settings, under Permissions, Camera.",
            actionLabel = "Open settings",
            actionHint = "Opens this app's page in Android Settings.",
            onAction = {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            },
            onBack = onBack
        )
    }
}

@Composable
private fun PermissionScreen(
    title: String,
    hint: String,
    body: String,
    actionLabel: String,
    actionHint: String,
    onAction: () -> Unit,
    onBack: () -> Unit
) {
    VoiceScreen(title = title, hint = hint, modifier = Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().padding(Dimens.screenPadding),
            verticalArrangement = Arrangement.spacedBy(Dimens.gap)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { heading() }
            )
            Text(body, style = MaterialTheme.typography.bodyLarge)
            VoiceButton(actionLabel, onAction, Modifier.fillMaxWidth().weight(2f), hint = actionHint)
            VoiceButton("Back", onBack, Modifier.fillMaxWidth().weight(1f), hint = "Goes back to the main screen.")
        }
    }
}
