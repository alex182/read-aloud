package dev.readaloud.speech

/**
 * Rewrites what the voice would say badly: "2mcg" as "2 micrograms", "2/3 cup" as "two thirds cup".
 * Only for the voice; the screen keeps showing what is printed.
 */
object SpokenText {
    private val units =
        mapOf(
            "g" to "gram",
            "mg" to "milligram",
            "mcg" to "microgram",
            "µg" to "microgram",
            "kg" to "kilogram",
            "ml" to "milliliter",
            "oz" to "ounce",
            "tsp" to "teaspoon",
            "tbsp" to "tablespoon",
            "kcal" to "kilocalorie"
        )

    // A capital G alone is not grams: "5G". Other units are printed in either case: "500 MG".
    private val amount =
        Regex("""(?<![\p{L}\d.,/])(\d+(?:[.,]\d+)*)\s?(g|(?i:mg|mcg|µg|kg|ml|oz|tsp|tbsp|kcal))(?![\p{L}\d])""")

    private val fractions =
        mapOf(
            "1/2" to "one half",
            "1/3" to "one third",
            "2/3" to "two thirds",
            "1/4" to "one quarter",
            "3/4" to "three quarters",
            "1/8" to "one eighth"
        )

    // Only before a measure: 1/2 on its own may be a date.
    private val fraction =
        Regex(
            """(?<![\d/])(\d+\s+)?(1/2|1/3|2/3|1/4|3/4|1/8)""" +
                """(?=\s*(?i:cups?|tsp|tbsp|teaspoons?|tablespoons?|oz|ounces?|pounds?|lbs?|package|pkg|bar|pizza|container|bottle|can|tablets?|pieces?)\b)"""
        )

    private val lessThan = Regex("""<\s*(?=\d)""")

    fun of(text: String): String = text
        .replace(lessThan, "less than ")
        .replace(fraction) { m ->
            (if (m.groupValues[1].isEmpty()) "" else m.groupValues[1].trim() + " and ") +
                fractions.getValue(m.groupValues[2])
        }.replace(amount) { m ->
            val (n, unit) = m.destructured
            "$n ${units.getValue(unit.lowercase())}" + if (n == "1") "" else "s"
        }
}
