package dev.readaloud.ocr

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** A line of text in a picture: a rectangle turned by [angle] (radians, clockwise on screen). */
data class TextRegion(val cx: Double, val cy: Double, val width: Double, val height: Double, val angle: Double)

/** Geometry for [PaddleOcrEngine]: from the detector's text map to lines, and from lines to blocks. */
object TextRegions {
    private const val TEXT = 0.3f
    private const val MIN_SCORE = 0.5
    private const val MIN_PIXELS = 12

    /** The detector marks the middle of each line; this grows it back to the whole line. */
    private const val GROW = 1.6

    /**
     * Finds each connected patch of text in [map], [w] by [h] values from 0 to 1. [scaleX] and
     * [scaleY] turn map positions into picture positions.
     */
    fun find(map: FloatArray, w: Int, h: Int, scaleX: Double, scaleY: Double): List<TextRegion> {
        val seen = BooleanArray(w * h)
        val patch = IntArray(w * h) // the pixels of the current patch, also the queue of the fill
        val out = mutableListOf<TextRegion>()
        for (start in map.indices) {
            if (seen[start] || map[start] <= TEXT) continue
            var size = 0
            seen[start] = true
            patch[size++] = start
            var next = 0
            while (next < size) {
                val p = patch[next++]
                val x = p % w
                val y = p / w
                for (ny in maxOf(0, y - 1)..minOf(h - 1, y + 1)) {
                    for (nx in maxOf(0, x - 1)..minOf(w - 1, x + 1)) {
                        val n = ny * w + nx
                        if (!seen[n] && map[n] > TEXT) {
                            seen[n] = true
                            patch[size++] = n
                        }
                    }
                }
            }
            if (size < MIN_PIXELS) continue
            var sum = 0.0
            for (i in 0 until size) sum += map[patch[i]]
            if (sum / size >= MIN_SCORE) out += fit(patch, size, w, scaleX, scaleY)
        }
        return out
    }

    /** The rectangle along the main direction of a patch, grown to cover the whole line. */
    private fun fit(patch: IntArray, size: Int, w: Int, scaleX: Double, scaleY: Double): TextRegion {
        var mx = 0.0
        var my = 0.0
        for (i in 0 until size) {
            mx += patch[i] % w * scaleX
            my += patch[i] / w * scaleY
        }
        mx /= size
        my /= size
        var xx = 0.0
        var xy = 0.0
        var yy = 0.0
        for (i in 0 until size) {
            val x = patch[i] % w * scaleX - mx
            val y = patch[i] / w * scaleY - my
            xx += x * x
            xy += x * y
            yy += y * y
        }
        var angle = 0.5 * atan2(2 * xy, xx - yy)
        // A short patch ("7%") has no clear direction, and text is never read standing on end.
        val long = (xx + yy) / 2 + kotlin.math.hypot((xx - yy) / 2, xy)
        val short = (xx + yy) - long
        if (long < 4 * short || abs(angle) > PI / 4) angle = 0.0
        val c = cos(angle)
        val s = sin(angle)
        var minU = Double.MAX_VALUE
        var maxU = -Double.MAX_VALUE
        var minV = Double.MAX_VALUE
        var maxV = -Double.MAX_VALUE
        for (i in 0 until size) {
            val x = patch[i] % w * scaleX - mx
            val y = patch[i] / w * scaleY - my
            val u = x * c + y * s
            val v = -x * s + y * c
            minU = minOf(minU, u)
            maxU = maxOf(maxU, u)
            minV = minOf(minV, v)
            maxV = maxOf(maxV, v)
        }
        val width = maxU - minU + scaleX
        val height = maxV - minV + scaleY
        val grow = width * height * GROW / (width + height)
        val u = (minU + maxU) / 2
        val v = (minV + maxV) / 2
        return TextRegion(mx + u * c - v * s, my + u * s + v * c, width + grow, height + grow, angle)
    }

    /** Turns all regions so the page is level; the angles left are those of lines on a curve. */
    fun level(regions: List<TextRegion>): List<TextRegion> {
        val wide = regions.filter { it.width > 4 * it.height }.sortedBy { it.angle }
        if (wide.isEmpty()) return regions
        val half = wide.sumOf { it.width } / 2
        var sum = 0.0
        val page = wide.first {
            sum += it.width
            sum >= half
        }.angle
        val c = cos(-page)
        val s = sin(-page)
        return regions.map { r ->
            // Short regions were taken as level in the picture, so they are level here too.
            val angle = if (r.angle == 0.0) 0.0 else r.angle - page
            r.copy(cx = r.cx * c - r.cy * s, cy = r.cx * s + r.cy * c, angle = angle)
        }
    }

    /** Joins lines of one paragraph into a block: close together, the same size, and lined up. */
    fun blocks(lines: List<Pair<TextRegion, OcrLine>>): List<OcrBlock> {
        val groups = mutableListOf<MutableList<Pair<TextRegion, OcrLine>>>()
        for (line in lines.sortedBy { it.first.cy }) {
            val group = groups.filter { follows(it.last().first, line.first) }.maxByOrNull { it.last().first.cy }
            if (group == null) groups += mutableListOf(line) else group += line
        }
        return groups.map { g ->
            val l = g.map { it.second }
            OcrBlock(
                l,
                Box(
                    l.minOf { it.box.left },
                    l.minOf { it.box.top },
                    l.maxOf { it.box.right },
                    l.maxOf { it.box.bottom }
                )
            )
        }
    }

    private fun follows(above: TextRegion, below: TextRegion): Boolean {
        val height = (above.height + below.height) / 2
        val down = below.cy - above.cy
        val sameSize = maxOf(above.height, below.height) < 1.35 * minOf(above.height, below.height)
        val left = abs((above.cx - above.width / 2) - (below.cx - below.width / 2)) < 1.2 * height
        val centered = abs(above.cx - below.cx) < 0.5 * height
        return sameSize && down > 0.5 * height && down < 1.3 * height && (left || centered)
    }

    /** The upright box around a region, and its slope. */
    fun toLine(r: TextRegion, text: String, confidence: Float): OcrLine {
        val w = abs(r.width * cos(r.angle)) + abs(r.height * sin(r.angle))
        val h = abs(r.width * sin(r.angle)) + abs(r.height * cos(r.angle))
        return OcrLine(
            text,
            Box(
                (r.cx - w / 2).toInt(),
                (r.cy - h / 2).toInt(),
                (r.cx + w / 2).toInt(),
                (r.cy + h / 2).toInt()
            ),
            confidence,
            kotlin.math.tan(r.angle).toFloat()
        )
    }
}
