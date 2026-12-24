package dev.readaloud.product

data class Product(val name: String, val brand: String = "", val quantity: String = "") {
    /** "Coca-Cola, Cherry, 355 g". */
    fun spoken(): String {
        // The list often repeats the brand in the name.
        val named = brand.isEmpty() || bare(brand).let { it.isNotEmpty() && it in bare(name) }
        // "355g" -> "355 g". A bare number says nothing useful.
        val size = quantity.replace(Regex("""(\d)(\p{L})"""), "$1 $2").takeIf { it.any(Char::isLetter) }
        return listOfNotNull(brand.takeIf { !named }, name, size).joinToString(", ")
    }

    private fun bare(s: String) = s.lowercase().filter(Char::isLetterOrDigit)
}

sealed interface LookupResult {
    data class Found(val product: Product) : LookupResult

    data object Unknown : LookupResult

    /** No answer: no internet, or the product list is down. */
    data object Failed : LookupResult
}

/** Finds the product for a barcode number from [Gtin.normalize]. */
fun interface ProductLookup {
    suspend fun find(code: String): LookupResult
}
