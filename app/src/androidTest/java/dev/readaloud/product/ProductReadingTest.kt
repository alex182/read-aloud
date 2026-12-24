package dev.readaloud.product

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.readaloud.FakeSpeaker
import dev.readaloud.ui.reader.ProductReading
import dev.readaloud.ui.voice.NoFeedback
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ProductReadingTest {
    private val speaker = FakeSpeaker()
    private val scope = TestScope()
    private val asked = mutableListOf<String>()
    private var answer = CompletableDeferred<LookupResult>(LookupResult.Found(Product("Tomato soup")))
    private var now = 10_000L
    private val reading =
        ProductReading(
            speaker,
            {
                asked += it
                answer.await()
            },
            NoFeedback,
            scope,
            { now }
        )

    private fun see(vararg codes: String, frames: Int = 1) = repeat(frames) {
        now += 350
        reading.onFrame(codes.toList())
        scope.runCurrent()
    }

    @Test
    fun saysAProductOnceWhileItIsInView() {
        see(A)
        assertEquals(emptyList<String>(), asked)
        see(A)
        assertEquals(listOf("Tomato soup"), speaker.spoken)
        assertEquals("Tomato soup", reading.text.value)
        speaker.finish()
        see(A, frames = 60)
        see(frames = 5) // missed for a moment
        see(A, frames = 5)
        assertEquals(listOf(A), asked)
        // Gone for a while, then back.
        see(frames = 20)
        assertEquals("", reading.text.value)
        see(A, frames = 2)
        assertEquals(listOf(A, A), asked)
    }

    @Test
    fun anotherProductIsSaidAtOnce() {
        see(A, frames = 2)
        see(B, frames = 2)
        assertEquals(listOf(A, B), asked)
    }

    @Test
    fun aCodeSeenOnlyOnceIsNotTrusted() {
        see(A)
        see(B)
        see(A)
        assertEquals(emptyList<String>(), asked)
    }

    @Test
    fun aCancelledLookupSaysNothing() {
        answer = CompletableDeferred()
        see(A, frames = 2)
        assertTrue(reading.busy)
        reading.cancel()
        answer.complete(LookupResult.Unknown)
        scope.runCurrent()
        assertFalse(reading.busy)
        assertEquals(emptyList<String>(), speaker.spoken)
        // Back on the camera: still not heard, so it is looked up again.
        see(A, frames = 2)
        assertEquals(listOf(ProductReading.UNKNOWN), speaker.spoken)
    }

    @Test
    fun saysWhenItCannotLookUp() {
        answer = CompletableDeferred(LookupResult.Failed)
        see(A, frames = 2)
        assertEquals(listOf(ProductReading.FAILED), speaker.spoken)
    }

    private companion object {
        const val A = "0049000006346"
        const val B = "0012345678905"
    }
}
