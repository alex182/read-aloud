package dev.readaloud.speech

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.produce
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A Piper voice bundled under assets/tts/<dir>/. */
data class Voice(val dir: String, val model: String) {
    companion object {
        val DEFAULT = Voice("vits-piper-en_US-lessac-medium", "en_US-lessac-medium.onnx")
    }
}

/**
 * Local neural TTS: sherpa-onnx running a Piper (VITS) voice, played with AudioTrack.
 *
 * Text is split into sentences; the next sentence is synthesized while the current one plays,
 * so speech starts after the first sentence instead of the whole text.
 */
class PiperSpeaker(context: Context, private val voice: Voice = Voice.DEFAULT, private val numThreads: Int = 2) :
    Speaker {
    private val appContext = context.applicationContext

    // sherpa-onnx's OfflineTts is not thread-safe: every call goes through this one thread.
    private val synth = Executors.newSingleThreadExecutor { Thread(it, "tts-synth") }.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val _state = MutableStateFlow(SpeechState())
    override val state: StateFlow<SpeechState> = _state.asStateFlow()

    @Volatile
    override var rate: Float = 1.0f

    private val tts: Deferred<OfflineTts> = scope.async(synth) { load() }

    private class Utterance(val text: String, val startSentence: Int)

    private val queue = Channel<Utterance>(Channel.UNLIMITED)
    private val lock = Any()

    @Volatile
    private var current: Job? = null

    init {
        scope.launch {
            for (u in queue) {
                val job = launch { play(u) }
                current = job
                job.join()
                current = null
            }
        }
    }

    override fun speak(text: String, interrupt: Boolean, startSentence: Int) {
        synchronized(lock) {
            if (interrupt) dropAll()
            queue.trySend(Utterance(text, startSentence))
        }
    }

    override fun stop() {
        synchronized(lock) { dropAll() }
        _state.update { it.copy(speaking = false) }
    }

    private fun dropAll() {
        while (queue.tryReceive().isSuccess) {
            // drain
        }
        current?.cancel()
    }

    private fun load(): OfflineTts {
        val t0 = SystemClock.elapsedRealtime()
        try {
            val dataDir = copyEspeakData()
            val base = "tts/${voice.dir}"
            val config =
                OfflineTtsConfig(
                    model =
                        OfflineTtsModelConfig(
                            vits =
                                OfflineTtsVitsModelConfig(
                                    model = "$base/${voice.model}",
                                    tokens = "$base/tokens.txt",
                                    dataDir = dataDir.absolutePath
                                ),
                            numThreads = numThreads,
                            provider = "cpu"
                        )
                )
            val tts = OfflineTts(assetManager = appContext.assets, config = config)
            Log.i(TAG, "voice ${voice.dir} loaded in ${SystemClock.elapsedRealtime() - t0} ms, ${tts.sampleRate()} Hz")
            _state.update { it.copy(ready = true, error = null) }
            return tts
        } catch (t: Throwable) {
            Log.e(TAG, "voice failed to load", t)
            _state.update { it.copy(error = "Voice failed to load: ${t.message}") }
            throw t
        }
    }

    /**
     * espeak-ng (the phonemizer inside sherpa-onnx 1.x) reads its data from files, not assets.
     * Copy it once per app version.
     */
    private fun copyEspeakData(): File {
        val dest = File(appContext.filesDir, "tts/${voice.dir}/espeak-ng-data")
        val marker = File(dest, ".copied-${appVersion()}")
        if (marker.exists()) return dest
        dest.deleteRecursively()
        copyAssetDir("tts/${voice.dir}/espeak-ng-data", dest)
        marker.writeText("")
        return dest
    }

    private fun copyAssetDir(path: String, dest: File) {
        val children = appContext.assets.list(path).orEmpty()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            appContext.assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
        } else {
            dest.mkdirs()
            children.forEach { copyAssetDir("$path/$it", File(dest, it)) }
        }
    }

    @Suppress("DEPRECATION")
    private fun appVersion(): Long = appContext.packageManager.getPackageInfo(appContext.packageName, 0).longVersionCode

    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun play(u: Utterance) {
        val engine = tts.await()
        val sentences = SentenceSplitter.split(u.text)
        if (sentences.isEmpty()) return
        val requested = SystemClock.elapsedRealtime()
        val first = u.startSentence.coerceIn(0, sentences.lastIndex)
        _state.update { it.copy(speaking = true, sentences = sentences, currentSentence = first) }
        val track = newTrack(engine.sampleRate())
        var framesWritten = 0L
        try {
            coroutineScope {
                // Synthesize one sentence ahead of playback.
                val audio =
                    produce(capacity = 1) {
                        for (i in first..sentences.lastIndex) {
                            val samples =
                                withContext(synth) {
                                    engine.generate(SpokenText.of(sentences[i]), sid = 0, speed = rate).samples
                                }
                            send(i to samples)
                        }
                    }
                track.play()
                for ((index, samples) in audio) {
                    if (index == first) Log.i(TAG, "first audio after ${SystemClock.elapsedRealtime() - requested} ms")
                    _state.update { it.copy(currentSentence = index) }
                    framesWritten += write(track, samples)
                }
                // Wait for the last buffer to finish playing.
                while (track.playbackHeadPosition.toLong() and 0xFFFFFFFFL < framesWritten) {
                    ensureActive()
                    delay(20)
                }
            }
        } finally {
            track.pause()
            track.flush()
            track.release()
            if (current?.isCancelled != true) _state.update { it.copy(speaking = false) }
        }
    }

    /** Writes in ~100 ms chunks so that stop() takes effect quickly. */
    private suspend fun write(track: AudioTrack, samples: FloatArray): Int {
        val chunk = track.sampleRate / 10
        var offset = 0
        while (offset < samples.size) {
            currentCoroutineContext().ensureActive()
            val n = minOf(chunk, samples.size - offset)
            val written = track.write(samples, offset, n, AudioTrack.WRITE_BLOCKING)
            if (written < 0) error("AudioTrack.write failed: $written")
            offset += written
        }
        return samples.size
    }

    private fun newTrack(sampleRate: Int): AudioTrack {
        val format =
            AudioFormat
                .Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setSampleRate(sampleRate)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .build()
        val minBuffer =
            AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack
            .Builder()
            .setAudioAttributes(
                AudioAttributes
                    .Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            ).setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(minBuffer, sampleRate * 4 / 5)) // >= 200 ms
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /** Synthesizes [text] without playing it (tests, diagnostics). */
    suspend fun synthesize(text: String): Pair<FloatArray, Int> {
        val engine = tts.await()
        return withContext(synth) { engine.generate(text, sid = 0, speed = rate).samples } to engine.sampleRate()
    }

    companion object {
        const val TAG = "ReadAloud.TTS"
    }
}
