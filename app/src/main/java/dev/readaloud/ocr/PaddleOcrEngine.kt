package dev.readaloud.ocr

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * PaddleOCR's PP-OCRv6 small, run with ONNX Runtime: one model marks where the lines of text are,
 * a second reads each line. The models are in the APK (scripts/fetch-models.sh).
 */
class PaddleOcrEngine(private val context: Context, private val nutrientsFirst: () -> List<String> = { emptyList() }) :
    OcrEngine {
    private class Models(val find: OrtSession, val read: OrtSession, val characters: List<String>)

    private val env by lazy { OrtEnvironment.getEnvironment() }
    private val mutex = Mutex()
    private var models: Models? = null

    override suspend fun prepare() = withContext(Dispatchers.Default) {
        mutex.withLock { load() }
        Unit
    }

    private fun load(): Models = models ?: run {
        val t0 = SystemClock.elapsedRealtime()
        val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(THREADS) }
        val find = env.createSession(asset("ocr/det.onnx"), options)
        val read = env.createSession(asset("ocr/rec.onnx"), options)
        val characters = read.metadata.customMetadata.getValue("character").split("\n")
        Log.i(TAG, "PaddleOCR loaded in ${SystemClock.elapsedRealtime() - t0} ms")
        Models(find, read, characters).also { models = it }
    }

    /** Maps a model straight from the APK, where it is stored uncompressed. */
    private fun asset(name: String): ByteBuffer = context.assets.openFd(name).use { fd ->
        fd.createInputStream().use { it.channel.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength) }
    }

    override suspend fun recognize(bitmap: Bitmap): OcrResult = withContext(Dispatchers.Default) {
        mutex.withLock {
            val t0 = SystemClock.elapsedRealtime()
            val m = load()
            val regions = findText(m, bitmap)
            val found = SystemClock.elapsedRealtime() - t0
            val lines = regions.zip(TextRegions.level(regions)).mapNotNull { (inPicture, level) ->
                ensureActive()
                val (text, confidence) = readLine(m, bitmap, inPicture)
                if (text.isBlank()) null else level to TextRegions.toLine(level, text, confidence)
            }
            val ms = SystemClock.elapsedRealtime() - t0
            Log.i(TAG, "PaddleOCR ${bitmap.width}x${bitmap.height}: ${lines.size} lines in $ms ms (finding $found)")
            readingResult(TextRegions.blocks(lines), bitmap, ms, nutrientsFirst())
        }
    }

    private fun findText(m: Models, bitmap: Bitmap): List<TextRegion> {
        val long = maxOf(bitmap.width, bitmap.height)
        val side = if (long > 2000) FIND_SIDE_LARGE else FIND_SIDE
        fun size(n: Int) = ((n.toDouble() * side / long / 32).roundToInt() * 32).coerceAtLeast(32)
        val w = size(bitmap.width)
        val h = size(bitmap.height)
        val small = shrink(bitmap, w, h)
        val map = run(m.find, small)
        if (small !== bitmap) small.recycle()
        return TextRegions.find(map, w, h, bitmap.width.toDouble() / w, bitmap.height.toDouble() / h)
    }

    /** Halves the picture until it is near the target, so thin strokes of small print survive. */
    private fun shrink(bitmap: Bitmap, w: Int, h: Int): Bitmap {
        var b = bitmap
        while (b.width >= 2 * w && b.height >= 2 * h) {
            val half = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
            if (b !== bitmap) b.recycle()
            b = half
        }
        val out = Bitmap.createScaledBitmap(b, w, h, true)
        if (b !== bitmap && b !== out) b.recycle()
        return out
    }

    private fun readLine(m: Models, bitmap: Bitmap, r: TextRegion): Pair<String, Float> {
        val width = (LINE_HEIGHT * r.width / r.height).roundToInt().coerceIn(16, MAX_LINE_WIDTH)
        val line = Bitmap.createBitmap(width, LINE_HEIGHT, Bitmap.Config.ARGB_8888)
        val matrix = Matrix().apply {
            postTranslate(-r.cx.toFloat(), -r.cy.toFloat())
            postRotate(-Math.toDegrees(r.angle).toFloat())
            postScale((width / r.width).toFloat(), (LINE_HEIGHT / r.height).toFloat())
            postTranslate(width / 2f, LINE_HEIGHT / 2f)
        }
        Canvas(line).drawBitmap(bitmap, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        val scores = run(m.read, line)
        line.recycle()
        // One row of scores per step along the line. Class 0 is "no character"; a character
        // counts once however many steps it spans. The class after the last character is a space.
        val classes = m.characters.size + 2
        val text = StringBuilder()
        var total = 0f
        var count = 0
        var last = 0
        for (step in 0 until scores.size / classes) {
            val from = step * classes
            var best = 0
            for (c in 1 until classes) if (scores[from + c] > scores[from + best]) best = c
            if (best != 0 && best != last) {
                text.append(m.characters.getOrElse(best - 1) { " " })
                total += scores[from + best]
                count++
            }
            last = best
        }
        return plain(text.toString()) to if (count == 0) 0f else total / count
    }

    /** The model also knows Chinese, and sometimes gives its wide forms of Latin punctuation. */
    private fun plain(s: String) =
        s.map { if (it in '！'..'～') it - 0xFEE0 else it }.joinToString("").replace('　', ' ').trim()

    /** Runs a model on a picture: blue, green, red planes, each from -1 to 1. */
    private fun run(session: OrtSession, b: Bitmap): FloatArray {
        val n = b.width * b.height
        val pixels = IntArray(n)
        b.getPixels(pixels, 0, b.width, 0, 0, b.width, b.height)
        val input: FloatBuffer = ByteBuffer.allocateDirect(n * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (shift in intArrayOf(0, 8, 16)) {
            for (p in pixels) input.put(((p shr shift) and 0xFF) / 127.5f - 1f)
        }
        input.rewind()
        val shape = longArrayOf(1, 3, b.height.toLong(), b.width.toLong())
        return OnnxTensor.createTensor(env, input, shape).use { tensor ->
            session.run(mapOf(session.inputNames.first() to tensor)).use { result ->
                val out = (result[0] as OnnxTensor).floatBuffer
                FloatArray(out.remaining()).also { out.get(it) }
            }
        }
    }

    private companion object {
        const val TAG = "ReadAloud.OCR"
        const val THREADS = 4
        const val FIND_SIDE = 1280
        const val FIND_SIDE_LARGE = 1600
        const val LINE_HEIGHT = 48
        const val MAX_LINE_WIDTH = 3200
    }
}
