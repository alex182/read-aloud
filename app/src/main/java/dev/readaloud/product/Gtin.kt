package dev.readaloud.product

/** Product barcode numbers. Plain Kotlin. */
object Gtin {
    /**
     * The 13-digit form of a UPC-A, UPC-E, EAN-13 or EAN-8 number, which product lists use, or
     * null if [digits] isn't one. EAN-8 keeps its 8 digits. [upcE] tells the short UPC from an
     * EAN-8, which can also have 8 digits.
     */
    fun normalize(digits: String, upcE: Boolean = false): String? {
        if (digits.isEmpty() || digits.any { it !in '0'..'9' }) return null
        val full = if (upcE && digits.length == 8) expand(digits) else digits
        if (full.length !in listOf(8, 12, 13) || !checks(full)) return null
        return if (full.length == 12) "0$full" else full
    }

    /** UPC-E leaves out zeros of the UPC-A number; its last digit but one says which. */
    private fun expand(e: String): String {
        val d = e.substring(1, 7)
        val body =
            when (val last = d[5]) {
                '0', '1', '2' -> "${d.take(2)}${last}0000${d.substring(2, 5)}"
                '3' -> "${d.take(3)}00000${d.substring(3, 5)}"
                '4' -> "${d.take(4)}00000${d[4]}"
                else -> "${d.take(5)}0000$last"
            }
        return "${e[0]}$body${e[7]}"
    }

    /** The last digit is a checksum: from the right, digits count once and three times in turn. */
    private fun checks(code: String) =
        code.reversed().mapIndexed { i, c -> (c - '0') * if (i % 2 == 0) 1 else 3 }.sum() % 10 == 0
}
