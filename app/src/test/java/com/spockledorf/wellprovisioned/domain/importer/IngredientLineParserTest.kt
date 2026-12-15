package com.spockledorf.wellprovisioned.domain.importer

import com.spockledorf.wellprovisioned.domain.SeedUnits
import org.junit.Assert.assertEquals
import org.junit.Test

class IngredientLineParserTest {

    private val parser = IngredientLineParser(SeedUnits.catalog)

    private fun check(line: String, quantity: String, unitId: String?, name: String, prep: String = "") {
        val row = parser.parse(line)
        assertEquals(line, listOf(quantity, unitId, name, prep), listOf(row.quantity, row.unitId, row.name, row.prep))
    }

    @Test
    fun amountUnitNameAndPrep() {
        check("1 1/2 cups all-purpose flour, sifted", "1 1/2", "cup", "all-purpose flour", "sifted")
        check("2 tablespoons butter, melted", "2", "tbsp", "butter", "melted")
        check("½ tsp. salt", "1/2", "tsp", "salt")
        check("1½ lbs ground beef", "1 1/2", "lb", "ground beef")
        check("3 cloves garlic, minced", "3", "clove", "garlic", "minced")
        check("2 large eggs", "2", "large", "eggs")
        check("2 eggs", "2", null, "eggs")
        check("500 g pasta", "500", "g", "pasta")
        check("250ml milk", "250", "ml", "milk")
        check("8 fl oz cream", "8", "floz", "cream")
    }

    @Test
    fun capitalTIsATablespoonAndSmallTATeaspoon() {
        check("1 T olive oil", "1", "tbsp", "olive oil")
        check("1 t vanilla", "1", "tsp", "vanilla")
        check("2 c. sugar", "2", "cup", "sugar")
    }

    @Test
    fun bulletsOfAndParenthesesAreTidied() {
        check("- 2 cups of milk", "2", "cup", "milk")
        check("• 1 cup rice", "1", "cup", "rice")
        check("▢ 1 cup rice", "1", "cup", "rice")
        check("1 (14 oz) can diced tomatoes, drained", "1", "can", "diced tomatoes", "14 oz; drained")
    }

    @Test
    fun aRangeKeepsTheLargerAmount() {
        check("2-3 cups broth", "3", "cup", "broth", "2-3 cups")
        check("1 to 2 tbsp honey", "2", "tbsp", "honey", "1 to 2 tbsp")
    }

    @Test
    fun noAmountKeepsTheWholeLineAsTheName() {
        check("Salt and pepper, to taste", "", null, "Salt and pepper", "to taste")
        check("Fresh basil", "", null, "Fresh basil")
    }

    @Test
    fun aUnitWordWithoutANameIsNotAUnit() {
        // "can" alone after a number would leave no name: keep it as the name.
        check("2 cans", "2", null, "cans")
    }
}
