package dev.readaloud.ui.theme

/**
 * Color tokens as 0xRRGGBB, so they can be unit-tested without Android. Every pair the UI draws
 * text or icons with is listed in [textPairs] and must reach 7:1 (WCAG AAA).
 */
object Palette {
    const val BLACK = 0x000000L
    const val WHITE = 0xFFFFFFL

    /** Main accent: buttons' borders and labels, focus, highlights. */
    const val YELLOW = 0xFFD600L

    /** Raised surfaces (buttons, cards). Text on them stays white or yellow. */
    const val SURFACE = 0x141414L

    /** Pressed / selected surface. */
    const val SURFACE_ACTIVE = 0x2A2A2AL

    /** Secondary text, still AAA on black and on surfaces. */
    const val MUTED = 0xCCCCCCL

    /** Errors: also always said aloud and written out, never color alone. */
    const val ERROR = 0xFF9E80L

    /** Highlight behind the sentence being read: black text on yellow. */
    const val HIGHLIGHT_BG = YELLOW
    const val HIGHLIGHT_FG = BLACK

    val textPairs: List<Triple<String, Long, Long>> =
        listOf(
            Triple("white on black", WHITE, BLACK),
            Triple("yellow on black", YELLOW, BLACK),
            Triple("muted on black", MUTED, BLACK),
            Triple("error on black", ERROR, BLACK),
            Triple("white on surface", WHITE, SURFACE),
            Triple("yellow on surface", YELLOW, SURFACE),
            Triple("muted on surface", MUTED, SURFACE),
            Triple("white on active surface", WHITE, SURFACE_ACTIVE),
            Triple("yellow on active surface", YELLOW, SURFACE_ACTIVE),
            Triple("highlight", HIGHLIGHT_FG, HIGHLIGHT_BG),
            Triple("highlight with yellow text setting", BLACK, WHITE)
        )
}
