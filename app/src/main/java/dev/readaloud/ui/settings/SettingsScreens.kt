package dev.readaloud.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.readaloud.settings.SettingsCatalog
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.voice.LocalSpeaker
import dev.readaloud.ui.voice.LocalVoiceSettings
import dev.readaloud.ui.voice.VoiceButton
import dev.readaloud.ui.voice.VoiceScreen
import dev.readaloud.ui.voice.VoiceSettings

/** Settings: the three sections and Back. */
@Composable
fun SettingsScreen(onSection: (Int) -> Unit, onBack: () -> Unit) {
    val sections = SettingsCatalog.sections
    VoiceScreen(
        title = "Settings",
        hint = "Four buttons, top to bottom: ${sections.joinToString(", ") { it.name }}, Back.",
        modifier = Modifier.fillMaxSize()
    ) {
        ButtonColumn("Settings") {
            sections.forEachIndexed { i, section ->
                VoiceButton(section.name, { onSection(i) }, Modifier.fillMaxWidth().weight(1f), hint = section.hint)
            }
            VoiceButton("Back", onBack, Modifier.fillMaxWidth().weight(1f), hint = "Goes back to the main screen.")
        }
    }
}

/**
 * One settings section. Each button shows and says its current value; a tap moves to the next
 * value, applies it at once, and says it (a new speaking speed is heard at the new speed).
 */
@Composable
fun SettingsSectionScreen(index: Int, onChange: (VoiceSettings) -> Unit, onBack: () -> Unit) {
    val section = SettingsCatalog.sections[index]
    val settings = LocalVoiceSettings.current
    val speaker = LocalSpeaker.current
    VoiceScreen(
        title = section.name,
        hint = section.items.joinToString(". ", postfix = ". Tap a setting to change it.") { it.label(settings) },
        modifier = Modifier.fillMaxSize()
    ) {
        ButtonColumn(section.name) {
            for (item in section.items) {
                VoiceButton(
                    label = item.label(settings),
                    hint = item.hint,
                    onActivate = {
                        val changed = item.next(settings)
                        onChange(changed)
                        if (changed.speaksControls) speaker.speak(item.label(changed))
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
            }
            VoiceButton("Back", onBack, Modifier.fillMaxWidth().weight(1f), hint = "Goes back to Settings.")
        }
    }
}

@Composable
private fun ButtonColumn(
    title: String,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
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
        content()
    }
}
