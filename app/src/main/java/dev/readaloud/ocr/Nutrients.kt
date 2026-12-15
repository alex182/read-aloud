package dev.readaloud.ocr

/**
 * A line of a US Nutrition Facts label. [daily] is the FDA daily value in [unit] (21 CFR 101.9),
 * used only to check which percentage belongs to which nutrient; null if none is printed.
 */
internal class Nutrient(val name: String, val unit: String, val daily: Double?, vararg spellings: String) {
    /** Labels print a percentage for this whenever they list it. Protein has a daily value but rarely shows one. */
    val percentExpected = daily != null && name != "Protein"

    /** Each way the name is printed, as words ready for comparing. */
    val spellings: List<List<String>> =
        (listOf(name) + spellings)
            .flatMap { listOf(it, it.replace(" ", "")) } // OCR can lose a space: "VitaminD"
            .distinct()
            .map { s -> s.split(' ').map { Nutrients.canon(it) } }
}

internal object Nutrients {
    const val ADDED_SUGARS = "Added Sugars"

    /** In the order the label prints them, which is also the order they are read. */
    val all =
        listOf(
            Nutrient("Total Fat", "g", 78.0),
            Nutrient("Saturated Fat", "g", 20.0, "Sat Fat"),
            Nutrient("Trans Fat", "g", null),
            Nutrient("Polyunsaturated Fat", "g", null),
            Nutrient("Monounsaturated Fat", "g", null),
            Nutrient("Cholesterol", "mg", 300.0, "Cholest"),
            Nutrient("Sodium", "mg", 2300.0),
            Nutrient("Total Carbohydrate", "g", 275.0, "Total Carb", "Total Carbs", "Total Carbohydrates"),
            Nutrient("Dietary Fiber", "g", 28.0, "Fiber"),
            Nutrient("Soluble Fiber", "g", null),
            Nutrient("Insoluble Fiber", "g", null),
            Nutrient("Total Sugars", "g", null, "Sugars"),
            Nutrient(ADDED_SUGARS, "g", 50.0),
            Nutrient("Sugar Alcohol", "g", null, "Sugar Alcohols"),
            Nutrient("Protein", "g", 50.0),
            Nutrient("Vitamin D", "mcg", 20.0, "Vit D"),
            Nutrient("Calcium", "mg", 1300.0),
            Nutrient("Iron", "mg", 18.0),
            Nutrient("Potassium", "mg", 4700.0, "Potas"),
            Nutrient("Vitamin A", "mcg", 900.0, "Vit A"),
            Nutrient("Vitamin C", "mg", 90.0, "Vit C"),
            Nutrient("Vitamin E", "mg", 15.0, "Vit E"),
            Nutrient("Vitamin K", "mcg", 120.0, "Vit K"),
            Nutrient("Thiamin", "mg", 1.2, "Thiamine"),
            Nutrient("Riboflavin", "mg", 1.3),
            Nutrient("Niacin", "mg", 16.0),
            Nutrient("Vitamin B6", "mg", 1.7),
            Nutrient("Folate", "mcg", 400.0),
            Nutrient("Vitamin B12", "mcg", 2.4),
            Nutrient("Biotin", "mcg", 30.0),
            Nutrient("Pantothenic Acid", "mg", 5.0),
            Nutrient("Phosphorus", "mg", 1250.0),
            Nutrient("Iodine", "mcg", 150.0),
            Nutrient("Magnesium", "mg", 420.0),
            Nutrient("Zinc", "mg", 11.0),
            Nutrient("Selenium", "mcg", 55.0),
            Nutrient("Copper", "mg", 0.9),
            Nutrient("Manganese", "mg", 2.3),
            Nutrient("Chromium", "mcg", 35.0),
            Nutrient("Molybdenum", "mcg", 45.0),
            Nutrient("Choline", "mg", 550.0)
        )

    /** Lowercase letters and digits only, with characters OCR confuses made equal (l, 1, I; 0, O). */
    fun canon(word: String) = word
        .lowercase()
        .filter { it.isLetterOrDigit() || it == '|' }
        .map {
            when (it) {
                'l', '1', '|' -> 'i'
                '0' -> 'o'
                else -> it
            }
        }.joinToString("")

    /** [word] is [target], allowing one wrong letter in five. Short words must match exactly. */
    fun same(word: String, target: String): Boolean {
        val allowed = target.length / 5
        if (word == target) return true
        if (allowed == 0 || kotlin.math.abs(word.length - target.length) > allowed) return false
        return distance(word, target) <= allowed
    }

    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val cur = IntArray(b.length + 1)
            cur[0] = i + 1
            for (j in b.indices) {
                cur[j + 1] = minOf(cur[j] + 1, prev[j + 1] + 1, prev[j] + if (a[i] == b[j]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }
}
