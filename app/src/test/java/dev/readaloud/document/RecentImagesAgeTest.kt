package dev.readaloud.document

import org.junit.Assert.assertEquals
import org.junit.Test

class RecentImagesAgeTest {
    private fun age(s: Long) = RecentImages.age(1_000_000 - s, 1_000_000)

    @Test
    fun ages() {
        assertEquals("just now", age(30))
        assertEquals("1 minute ago", age(90))
        assertEquals("5 minutes ago", age(300))
        assertEquals("2 hours ago", age(7300))
        assertEquals("yesterday", age(90_000))
        assertEquals("3 days ago", age(3 * 86_400 + 5))
    }
}
