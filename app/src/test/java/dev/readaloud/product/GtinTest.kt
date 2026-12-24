package dev.readaloud.product

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GtinTest {
    @Test
    fun upcAndEanBecomeThirteenDigits() {
        assertEquals("0049000006346", Gtin.normalize("049000006346"))
        assertEquals("0049000006346", Gtin.normalize("0049000006346"))
        assertEquals("96385074", Gtin.normalize("96385074"))
    }

    @Test
    fun shortUpcIsExpanded() {
        assertEquals("0042100005264", Gtin.normalize("04252614", upcE = true))
        assertEquals("0012345000058", Gtin.normalize("01234558", upcE = true))
        // Already expanded by the scanner.
        assertEquals("0042100005264", Gtin.normalize("042100005264", upcE = true))
    }

    @Test
    fun wrongNumbersAreRefused() {
        for (s in listOf("", "049000006347", "12345", "04900000634X")) assertNull(s, Gtin.normalize(s))
    }

    @Test
    fun productsAreSaidWithoutRepeatingTheBrand() {
        assertEquals("Coca cola cherry, 355 g", Product("Coca cola cherry", "Coca-Cola", "355g").spoken())
        assertEquals("Heinz, Tomato soup", Product("Tomato soup", "Heinz", "1").spoken())
        assertEquals("Oats", Product("Oats").spoken())
    }
}
