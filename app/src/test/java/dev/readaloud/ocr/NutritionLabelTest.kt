package dev.readaloud.ocr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The .ocr files are what ML Kit returned for the test images: block|text|box|slope. */
class NutritionLabelTest {
    private fun fixture(name: String): List<OcrBlock> =
        javaClass.getResource("/ocr/$name.ocr")!!.readText().trim().lines()
            .map { it.split('|') }
            .groupBy({ it[0] }) { (_, text, box, slope) ->
                val (l, t, r, b) = box.split(',').map { it.toInt() }
                OcrLine(text, Box(l, t, r, b), slope = slope.toFloat())
            }.values.map { block(it) }

    private fun block(lines: List<OcrLine>) = OcrBlock(
        lines,
        Box(
            lines.minOf { it.box.left },
            lines.minOf { it.box.top },
            lines.maxOf { it.box.right },
            lines.maxOf { it.box.bottom }
        )
    )

    private fun line(text: String, left: Int, top: Int, right: Int) =
        block(listOf(OcrLine(text, Box(left, top, right, top + 30))))

    private fun read(blocks: List<OcrBlock>, vararg first: String) =
        NutritionLabel.read(blocks, first.toList())?.map { p ->
            p.joinToString(" ") { it.text }
        }

    private val facts =
        listOf(
            "Nutrition Facts", "8 servings per container", "Serving size 2/3 cup (55g)", "Calories 230",
            "Total Fat 8g, 10% of daily value", "Saturated Fat 1g, 5%", "Trans Fat 0g", "Cholesterol 0mg, 0%",
            "Sodium 160mg, 7%", "Total Carbohydrate 37g, 13%", "Dietary Fiber 4g, 14%", "Total Sugars 12g",
            "Includes 10g Added Sugars, 20%", "Protein 3g", "Vitamin D 2mcg, 10%", "Calcium 260mg, 20%",
            "Iron 8mg, 45%", "Potassium 240mg, 6%"
        )

    @Test
    fun tiltedLabel() = assertEquals(facts, read(fixture("nutrition")))

    @Test
    fun labelOnACan() = assertEquals(facts, read(fixture("nutrition_can")))

    @Test
    fun perServingThenPerContainer() {
        assertEquals(
            listOf(
                "Nutrition Facts", "2 servings per container", "Serving size 1 cup (255g)",
                "Per serving", "Calories 220", "Total Fat 5g, 6% of daily value", "Saturated Fat 2g, 10%",
                "Trans Fat 0g", "Cholesterol 15mg, 5%", "Sodium 350mg, 15%", "Total Carbohydrate 35g, 13%",
                "Dietary Fiber 6g, 21%", "Total Sugars 7g", "Protein 9g", "Calcium 200mg, 15%", "Iron 1mg, 6%",
                "Per container", "Calories 440", "Total Fat 10g, 13% of daily value", "Saturated Fat 4g, 20%",
                "Trans Fat 0g", "Cholesterol 30mg, 10%", "Sodium 700mg, 30%", "Total Carbohydrate 70g, 25%",
                "Dietary Fiber 12g, 43%", "Total Sugars 14g", "Protein 18g", "Calcium 400mg, 30%", "Iron 2mg, 10%"
            ),
            read(fixture("nutrition_dual"))
        )
    }

    @Test
    fun unreadableAmountIsSaidToBeUnclear() {
        val blocks = fixture("nutrition").map { b ->
            block(b.lines.map { if (it.text == "Sodium 160mg") it.copy(text = "Sodium") else it })
        }
        assertTrue("Sodium, 7%" in read(blocks)!!)
        val neither = blocks.filter { it.lines[0].text != "7%" }
        assertTrue("Sodium, amount not clear" in read(neither)!!)
    }

    private fun withText(from: String, to: String) = read(
        fixture("nutrition").map { b -> block(b.lines.map { if (it.text == from) it.copy(text = to) else it }) }
    )!!

    @Test
    fun misreadAmountsAreFlaggedNotTrusted() {
        assertTrue("Calcium 2600mg, 20%, please check" in withText("Calcium 260mg", "Calcium 2600mg"))
    }

    @Test
    fun commonMisreadingsAreCorrected() {
        assertEquals(facts, withText("2/3 cup (55g)", "213 cup (559)"))
        assertEquals(facts, withText("Vitamin D 2mcg", "VitaminD 2mcg"))
        assertEquals(facts, withText("% Daily Value*", "96 Daily Value"))
    }

    @Test
    fun lostPercentagesAreMentioned() {
        val noSodium = read(fixture("nutrition").filter { it.lines[0].text != "7%" })!!
        assertTrue("$noSodium", "Sodium 160mg, percentage not clear" in noSodium)
        assertTrue("Protein 3g" in noSodium && "Trans Fat 0g" in noSodium) // these never had one
        assertEquals(1, noSodium.count { "not clear" in it })
        // When most are lost, one sentence says so.
        val none = read(fixture("nutrition").filter { !it.lines[0].text.matches(Regex("""\d+%""")) })!!
        assertTrue("Sodium 160mg" in none)
        assertEquals(listOf("Some percentages were not clear."), none.filter { "not clear" in it })
    }

    @Test
    fun chosenNutrientsComeFirst() {
        val said = read(fixture("nutrition"), "Sodium", "Added Sugars", "Cholesterol")!!
        assertEquals(
            listOf(
                "Sodium 160mg, 7% of daily value",
                "Includes 10g Added Sugars, 20%",
                "Cholesterol 0mg, 0%",
                "Calories 230",
                "Total Fat 8g, 10%"
            ),
            said.subList(3, 8)
        )
        assertEquals(facts.size, said.size) // moved, not repeated
        assertEquals("Vitamin C not found", read(fixture("nutrition"), "Vitamin C")!![3])
        // On a two-column label, first in each column.
        val dual = read(fixture("nutrition_dual"), "Sodium")!!
        assertEquals("Sodium 350mg, 15% of daily value", dual[dual.indexOf("Per serving") + 1])
        assertEquals("Sodium 700mg, 30% of daily value", dual[dual.indexOf("Per container") + 1])
    }

    @Test
    fun ingredientsAreReadAfterTheLabel() {
        val ingredients = line("Ingredients: Whole oats, sugar, niacin, iron.", 200, 1450, 900)
        assertEquals(facts + ingredients.lines[0].text, read(listOf(ingredients) + fixture("nutrition")))
    }

    @Test
    fun otherTextIsNotALabel() {
        assertNull(
            read(
                listOf(
                    line("Ingredients: flour, niacin, iron,", 0, 0, 600),
                    line("Niacin, Iron, Riboflavin", 0, 40, 600),
                    line("Calcium 500mg", 0, 100, 300),
                    line("Take one tablet daily.", 0, 140, 500)
                )
            )
        )
        assertFalse(NutritionLabel.read(emptyList()) != null)
    }
}
