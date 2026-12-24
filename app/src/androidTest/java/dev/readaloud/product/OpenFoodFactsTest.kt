package dev.readaloud.product

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/** The answers are samples: tests don't call the real product list. */
@RunWith(AndroidJUnit4::class)
class OpenFoodFactsTest {
    @Test
    fun readsNameBrandAndSize() {
        val json =
            """{"product":{"brands":"Heinz, Kraft","product_name":"Soupe","product_name_en":"Tomato  soup",""" +
                """"quantity":"400 g"},"status":1}"""
        assertEquals(LookupResult.Found(Product("Tomato soup", "Heinz", "400 g")), OpenFoodFacts.parse(json))
    }

    @Test
    fun missingNamesFallBackToTheBrandOrAreUnknown() {
        assertEquals(
            LookupResult.Found(Product("Heinz", "Heinz")),
            OpenFoodFacts.parse("""{"product":{"brands":"Heinz","product_name":null}}""")
        )
        assertEquals(LookupResult.Unknown, OpenFoodFacts.parse("""{"product":{}}"""))
        assertEquals(LookupResult.Unknown, OpenFoodFacts.parse("""{"status":0}"""))
    }

    @Test
    fun noConnectionIsAFailureNotAnUnknownProduct() = runBlocking<Unit> {
        assertEquals(LookupResult.Failed, OpenFoodFacts("https://localhost:9").find("0049000006346"))
    }

    /** Passes without internet too, so scripts/e2e.sh also checks that the real list can be reached. */
    @Test
    fun otherSitesAreBlocked() {
        val other = URL("https://example.com/").openConnection() as HttpsURLConnection
        other.connectTimeout = 6_000
        assertThrows(IOException::class.java) { other.responseCode }
    }
}
