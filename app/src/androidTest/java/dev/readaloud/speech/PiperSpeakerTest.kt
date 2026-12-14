package dev.readaloud.speech

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.RandomAccessFile
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PiperSpeakerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun synthesizesAudibleSpeechAndPlaysIt() = runBlocking<Unit> {
        val speaker = PiperSpeaker(context)
        val t0 = System.nanoTime()
        val text = "Hello. This is Read Aloud, speaking entirely on your phone."
        val (samples, rate) = speaker.synthesize(text)
        Log.i(
            "PiperSpeakerTest",
            "load + synth: ${(System.nanoTime() - t0) / 1_000_000} ms, ${samples.size} samples"
        )

        // About 4 seconds of speech, and not silence.
        val seconds = samples.size.toDouble() / rate
        assertTrue("duration $seconds s", seconds in 2.0..10.0)
        val rms = sqrt(samples.sumOf { (it * it).toDouble() } / samples.size)
        assertTrue("rms $rms", rms > 0.02)

        // Saved for listening: adb pull /sdcard/Android/data/dev.readaloud/files/tts-sample.wav
        writeWav(File(context.getExternalFilesDir(null), "tts-sample.wav"), samples, rate)

        // Playback runs through and returns to idle.
        speaker.speak("Testing.")
        withTimeout(15_000) { speaker.state.first { it.speaking } }
        withTimeout(15_000) { speaker.state.first { !it.speaking } }
    }

    @Test
    fun stopEndsSpeechQuickly() = runBlocking<Unit> {
        val speaker = PiperSpeaker(context)
        speaker.speak(
            "This is a long sentence that would take several seconds to read out loud. And another one after it."
        )
        withTimeout(30_000) { speaker.state.first { it.speaking } }
        val t0 = System.nanoTime()
        speaker.stop()
        withTimeout(2_000) { speaker.state.first { !it.speaking } }
        assertTrue((System.nanoTime() - t0) / 1_000_000 < 1_000)
    }

    private fun writeWav(file: File, samples: FloatArray, rate: Int) {
        RandomAccessFile(file, "rw").use { f ->
            f.setLength(0)
            val dataLen = samples.size * 2
            fun i32(v: Int) =
                f.write(byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte(), (v shr 24).toByte()))
            fun i16(v: Int) = f.write(byteArrayOf(v.toByte(), (v shr 8).toByte()))
            f.writeBytes("RIFF")
            i32(36 + dataLen)
            f.writeBytes("WAVEfmt ")
            i32(16)
            i16(1)
            i16(1)
            i32(rate)
            i32(rate * 2)
            i16(2)
            i16(16)
            f.writeBytes("data")
            i32(dataLen)
            val buf = ByteArray(dataLen)
            samples.forEachIndexed { i, s ->
                val v = (s.coerceIn(-1f, 1f) * 32767).toInt()
                buf[2 * i] = v.toByte()
                buf[2 * i + 1] = (v shr 8).toByte()
            }
            f.write(buf)
        }
    }
}
