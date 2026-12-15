package dev.readaloud.bench

import android.graphics.BitmapFactory
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import dev.readaloud.ocr.MlKitOcrEngine
import dev.readaloud.ocr.OcrEngine
import dev.readaloud.ocr.PaddleOcrEngine
import dev.readaloud.speech.PiperSpeaker
import dev.readaloud.speech.SentenceSplitter
import dev.readaloud.speech.Voice
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * T13 benchmark, opt-in: only runs with the instrumentation argument bench=true, which
 * scripts/bench.sh passes after pushing the voice variants to /data/local/tmp/readaloud-bench.
 * Results go to logcat under ReadAloud.Bench; bench.sh collects them.
 */
@RunWith(AndroidJUnit4::class)
class PerfBenchmark {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val testAssets = instrumentation.context.assets

    @Before
    fun onlyWhenAsked() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("bench") == "true")
    }

    private fun report(line: String) {
        Log.i(TAG, line)
    }

    /** Copies a file the app itself cannot read, via the shell, into the app's cache. */
    private fun fromShell(path: String, dest: File): File {
        if (dest.exists()) return dest
        val pfd = instrumentation.uiAutomation.executeShellCommand("cat $path")
        val tmp = File(dest.path + ".part")
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { input -> tmp.outputStream().use { input.copyTo(it) } }
        check(tmp.length() > 1_000_000) { "$path missing or truncated (${tmp.length()} bytes): run scripts/bench.sh" }
        tmp.renameTo(dest)
        return dest
    }

    @Test
    fun voices() = runBlocking<Unit> {
        // Let the app's own speaker copy the espeak-ng data out of the APK.
        val speaker = PiperSpeaker(app)
        withTimeout(60_000) { speaker.state.first { it.ready } }
        val dataDir = File(app.filesDir, "tts/${Voice.DEFAULT.dir}/espeak-ng-data")
        val tokens = File(app.cacheDir, "bench-tokens.txt")
        app.assets.open("tts/${Voice.DEFAULT.dir}/tokens.txt").use { input ->
            tokens.outputStream().use { input.copyTo(it) }
        }
        val sentences = SentenceSplitter.split(PARAGRAPH)
        report("voice    threads  load_ms  first_ms  rtf    (${sentences.size} sentences)")
        for ((variant, provider) in VARIANTS) {
            val label = if (provider == "cpu") variant else "$variant/$provider"
            val model = fromShell("$DEVICE_DIR/$variant.onnx", File(app.cacheDir, "bench-$variant.onnx"))
            for (threads in listOf(1, 2, 4)) {
                val t0 = SystemClock.elapsedRealtime()
                val tts = runCatching {
                    OfflineTts(
                        assetManager = null,
                        config = OfflineTtsConfig(
                            model = OfflineTtsModelConfig(
                                vits = OfflineTtsVitsModelConfig(
                                    model = model.path,
                                    tokens = tokens.path,
                                    dataDir = dataDir.path
                                ),
                                numThreads = threads,
                                provider = provider
                            )
                        )
                    )
                }.getOrElse {
                    report("%-12s fails to load: %s".format(label, it.message?.take(160)))
                    break
                }
                val loadMs = SystemClock.elapsedRealtime() - t0
                tts.generate(sentences.first()) // warm-up
                var firstMs = Long.MAX_VALUE
                var bestRtf = Double.MAX_VALUE
                repeat(RUNS) {
                    var synthMs = 0L
                    var samples = 0L
                    val all = ArrayList<FloatArray>()
                    sentences.forEachIndexed { i, s ->
                        val t = SystemClock.elapsedRealtime()
                        val audio = tts.generate(s)
                        val ms = SystemClock.elapsedRealtime() - t
                        if (i == 0) firstMs = minOf(firstMs, ms)
                        synthMs += ms
                        samples += audio.samples.size
                        all += audio.samples
                    }
                    bestRtf = minOf(bestRtf, synthMs / 1000.0 / (samples.toDouble() / tts.sampleRate()))
                    if (threads == 2 && it == 0 && provider == "cpu") {
                        val joined = FloatArray(all.sumOf { a -> a.size })
                        var at = 0
                        for (a in all) {
                            a.copyInto(joined, at)
                            at += a.size
                        }
                        com.k2fsa.sherpa.onnx.GeneratedAudio(joined, tts.sampleRate())
                            .save(File(app.cacheDir, "bench-$variant.wav").path)
                    }
                }
                tts.release()
                report("%-12s %2d  %7d  %8d  %.3f".format(label, threads, loadMs, firstMs, bestRtf))
            }
        }
        report(
            "model sizes: " + listOf("full", "fp16", "int8").joinToString { v ->
                "$v %.1f MB".format(File(app.cacheDir, "bench-$v.onnx").length() / 1e6)
            }
        )
    }

    @Test
    fun ocr() = runBlocking<Unit> {
        for (engine in listOf(MlKitOcrEngine(), PaddleOcrEngine(app))) ocr(engine)
    }

    private suspend fun ocr(engine: OcrEngine) {
        report(engine.javaClass.simpleName)
        report("image     size        median_ms  min_ms")
        for (name in listOf("letter", "medicine", "sign", "menu", "columns")) {
            val bmp = testAssets.open("ocr/$name.png").use { BitmapFactory.decodeStream(it) }
            engine.recognize(bmp) // warm-up
            val times = List(RUNS * 2) { engine.recognize(bmp).millis }.sorted()
            report(
                "%-9s %-11s %9d  %6d".format(name, "${bmp.width}x${bmp.height}", times[times.size / 2], times.first())
            )
        }
    }

    private companion object {
        const val TAG = "ReadAloud.Bench"
        const val DEVICE_DIR = "/data/local/tmp/readaloud-bench"
        const val RUNS = 3
        val VARIANTS = listOf("full" to "cpu", "full" to "xnnpack", "fp16" to "cpu", "int8" to "cpu")
        const val PARAGRAPH =
            "Take one tablet by mouth twice a day with food. Do not drive or operate machinery " +
                "until you know how this medicine affects you. If you miss a dose, take it as soon " +
                "as you remember, unless it is almost time for the next one. Keep out of reach of children."
    }
}
