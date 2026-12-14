package dev.readaloud.ui.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.readaloud.ui.theme.Dimens
import dev.readaloud.ui.theme.Palette
import dev.readaloud.ui.theme.toColor

/**
 * A large self-voicing button: yellow border and label on a dark surface. The focused button
 * (last touched) gets a thick white outline and a lighter surface, so focus doesn't rely on
 * color alone.
 */
@Composable
fun VoiceButton(
    label: String,
    onActivate: () -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
    detail: String? = null
) {
    val focused = LocalVoiceTargets.current.focused?.label == label
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier =
            modifier
                .defaultMinSize(minHeight = Dimens.minTarget)
                .voiceTarget(label = label, hint = hint, onActivate = onActivate)
                .background((if (focused) Palette.SURFACE_ACTIVE else Palette.SURFACE).toColor(), shape)
                .border(
                    width = if (focused) 8.dp else Dimens.border,
                    color = (if (focused) Palette.WHITE else Palette.YELLOW).toColor(),
                    shape = shape
                ).padding(20.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = Palette.YELLOW.toColor(),
            textAlign = TextAlign.Center
        )
        if (detail != null) {
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = Palette.WHITE.toColor(),
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * A row of buttons along the bottom of a screen: at least 120 dp tall, and taller when large
 * system text needs it, with every button the same height.
 */
@Composable
fun ButtonRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier
            .fillMaxWidth()
            .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
            .heightIn(min = 120.dp),
        horizontalArrangement = Arrangement.spacedBy(Dimens.gap),
        content = content
    )
}
