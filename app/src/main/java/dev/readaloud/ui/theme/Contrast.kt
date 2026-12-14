package dev.readaloud.ui.theme

import kotlin.math.pow

/** WCAG 2.x contrast ratio between two opaque sRGB colors given as 0xRRGGBB. */
fun contrastRatio(a: Long, b: Long): Double {
    val la = relativeLuminance(a)
    val lb = relativeLuminance(b)
    val (hi, lo) = if (la > lb) la to lb else lb to la
    return (hi + 0.05) / (lo + 0.05)
}

fun relativeLuminance(rgb: Long): Double {
    fun channel(shift: Int): Double {
        val c = ((rgb shr shift) and 0xFF) / 255.0
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}
