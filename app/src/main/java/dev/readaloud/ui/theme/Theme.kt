package dev.readaloud.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun Long.toColor() = Color(0xFF000000L or this)

private val colors =
    darkColorScheme(
        primary = Palette.YELLOW.toColor(),
        onPrimary = Palette.BLACK.toColor(),
        secondary = Palette.WHITE.toColor(),
        onSecondary = Palette.BLACK.toColor(),
        background = Palette.BLACK.toColor(),
        onBackground = Palette.WHITE.toColor(),
        surface = Palette.BLACK.toColor(),
        onSurface = Palette.WHITE.toColor(),
        surfaceVariant = Palette.SURFACE.toColor(),
        onSurfaceVariant = Palette.MUTED.toColor(),
        error = Palette.ERROR.toColor(),
        onError = Palette.BLACK.toColor(),
        outline = Palette.YELLOW.toColor()
    )

/** Large sizes throughout (TICKETS.md 0.3): body >= 24sp, buttons >= 28sp; all in sp so they scale. */
private val typography =
    Typography(
        displayLarge = TextStyle(fontSize = 44.sp, lineHeight = 52.sp, fontWeight = FontWeight.Bold),
        headlineLarge = TextStyle(fontSize = 36.sp, lineHeight = 44.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
        bodyLarge = TextStyle(fontSize = 26.sp, lineHeight = 36.sp, fontWeight = FontWeight.Medium),
        bodyMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium),
        labelLarge = TextStyle(fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
    )

object Dimens {
    /** Smallest touch target anywhere in the app. */
    val minTarget = 72.dp
    val border = 4.dp
    val gap = 16.dp
    val screenPadding = 16.dp
}

@Composable
fun ReadAloudTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
