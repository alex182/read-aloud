package dev.readaloud.product

import android.util.Log
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

/**
 * Looks barcodes up in Open Food Facts and its sister lists (cosmetics, pet food, other things).
 *
 * This is the only code in the app that uses the internet (TICKETS.md 0.1). It sends the barcode
 * number and the app's name, nothing else. res/xml/network_security_config.xml blocks other sites.
 */
class OpenFoodFacts(private val base: String = "https://world.openfoodfacts.org") : ProductLookup {
    /** Answers from this run of the app, so a product scanned again is instant. */
    private val known = ConcurrentHashMap<String, LookupResult>()

    override suspend fun find(code: String): LookupResult =
        known[code] ?: withContext(Dispatchers.IO) { fetch(code) }.also {
            if (it != LookupResult.Failed) known[code] = it
        }

    private fun fetch(code: String): LookupResult {
        // product_type=all: products in the sister lists are redirected to.
        val url = URL("$base/api/v2/product/$code?product_type=all&fields=product_name,product_name_en,brands,quantity")
        var http: HttpURLConnection? = null
        return try {
            http = url.openConnection() as HttpURLConnection
            http.connectTimeout = TIMEOUT_MILLIS
            http.readTimeout = TIMEOUT_MILLIS
            http.setRequestProperty("User-Agent", "ReadAloud (Android)")
            when (http.responseCode) {
                200 -> parse(http.inputStream.bufferedReader().use { it.readText() })
                404 -> LookupResult.Unknown
                else -> LookupResult.Failed
            }
        } catch (e: IOException) {
            // Not the code: what the user scans stays out of the log.
            Log.w(TAG, "lookup failed: ${e.javaClass.simpleName}")
            LookupResult.Failed
        } catch (e: JSONException) {
            Log.w(TAG, "lookup failed: unexpected answer")
            LookupResult.Failed
        } finally {
            http?.disconnect()
        }
    }

    companion object {
        private const val TAG = "ReadAloud.Product"
        private const val TIMEOUT_MILLIS = 6_000

        internal fun parse(json: String): LookupResult {
            val product = JSONObject(json).optJSONObject("product") ?: return LookupResult.Unknown
            fun text(key: String) =
                if (product.isNull(key)) "" else product.optString(key).trim().replace(Regex("\\s+"), " ")
            val brand = text("brands").substringBefore(',').trim()
            val name = text("product_name_en").ifEmpty { text("product_name") }.ifEmpty { brand }
            if (name.isEmpty()) return LookupResult.Unknown
            return LookupResult.Found(Product(name, brand, text("quantity")))
        }
    }
}
