package dev.readaloud.ui.reader

import dev.readaloud.product.LookupResult
import dev.readaloud.product.ProductLookup
import dev.readaloud.speech.Speaker
import dev.readaloud.ui.voice.Feedback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Barcodes on the camera screen, as numbers from Gtin.normalize: says what the product is. */
class ProductReading(
    speaker: Speaker,
    private val lookup: ProductLookup,
    private val feedback: Feedback,
    scope: CoroutineScope,
    clock: () -> Long
) : Spotting(speaker, scope, clock, memoryMillis = 5_000, agree = 2) {
    override val logName = "product"

    override suspend fun describe(thing: String): String = coroutineScope {
        shown.value = "Looking up the product"
        feedback.earcon(Feedback.Earcon.WORKING)
        val slow = launch {
            delay(SLOW_MILLIS)
            speaker.speak("Looking up the product.")
        }
        val result = lookup.find(thing)
        slow.cancel()
        when (result) {
            is LookupResult.Found -> result.product.spoken()
            LookupResult.Unknown -> UNKNOWN
            LookupResult.Failed -> FAILED
        }
    }

    companion object {
        const val UNKNOWN = "This barcode is not in the product list. Tap to read the package."
        const val FAILED = "I found a barcode, but could not look it up. Check the internet connection."
        private const val SLOW_MILLIS = 2_000L
    }
}

/**
 * Expiry dates on the camera screen, as sentences from ExpiryDate.spoken. Dot-printed digits are
 * easily misread, so more frames must agree.
 */
class DateReading(speaker: Speaker, scope: CoroutineScope, clock: () -> Long) :
    Spotting(speaker, scope, clock, memoryMillis = 5_000, agree = 3) {
    override val logName = "date"

    override suspend fun describe(thing: String) = thing
}
