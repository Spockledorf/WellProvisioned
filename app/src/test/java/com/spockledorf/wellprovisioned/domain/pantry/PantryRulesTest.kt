package com.spockledorf.wellprovisioned.domain.pantry

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.shopping.AggregatedItem
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The M7 pantry rules in docs/PLAN.md. */
class PantryRulesTest {

    private fun line(q: Double, unitId: String?) = QuantityLine(q, unitId?.let(SeedUnits::unit))

    private fun need(name: String, vararg lines: QuantityLine, unspecified: Boolean = false) =
        AggregatedItem(IngredientNames.normalize(name), name, lines.toList(), unspecified, setOf("r"))

    private fun pantry(name: String, amount: QuantityLine? = null, always: Boolean = false) = PantryItem(
        id = "p-$name",
        key = IngredientNames.normalize(name),
        displayName = name,
        quantity = amount?.quantity,
        unit = amount?.unit,
        alwaysHave = always,
    )

    private fun deduct(needs: List<AggregatedItem>, vararg pantry: PantryItem) =
        PantryDeduction.apply(needs, pantry.toList())

    private fun assertLine(expected: QuantityLine, actual: QuantityLine) {
        assertEquals(expected.unit?.id, actual.unit?.id)
        // Unit factors are rounded to a few digits, so conversions are close, not exact.
        assertEquals(expected.quantity, actual.quantity, expected.quantity * 1e-4)
    }

    // Deduction

    @Test
    fun alwaysHaveItemsNeverGoOnTheList() {
        val result = deduct(listOf(need("Salt", line(0.5, "tsp")), need("Flour", line(2.0, "cup"))), pantry("Salt", always = true))
        assertEquals(listOf("flour"), result.items.map { it.ingredientKey })
        assertTrue(result.haveSomeKeys.isEmpty())
    }

    @Test
    fun anAmountIsSubtracted() {
        val result = deduct(listOf(need("Flour", line(2.0, "cup"))), pantry("Flour", line(0.5, "cup")))
        assertLine(line(1.5, "cup"), result.items.single().lines.single())
    }

    @Test
    fun subtractionConvertsUnitsOfTheSameKind() {
        // 1 cup is 16 tbsp; 8 tbsp at home leaves half a cup.
        val volume = deduct(listOf(need("Milk", line(1.0, "cup"))), pantry("Milk", line(8.0, "tbsp")))
        assertLine(line(0.5, "cup"), volume.items.single().lines.single())
        // 1 lb (453.6 g) at home covers 400 g.
        val weight = deduct(listOf(need("Chicken", line(400.0, "g"))), pantry("Chicken", line(1.0, "lb")))
        assertTrue(weight.items.isEmpty())
    }

    @Test
    fun enoughAtHomeTakesTheItemOff() {
        val result = deduct(listOf(need("Eggs", line(3.0, null))), pantry("Eggs", line(6.0, null)))
        assertTrue(result.items.isEmpty())
    }

    @Test
    fun exactlyEnoughCountsAsEnough() {
        // Unit factors are rounded: 1 cup at home must cover 16 tbsp.
        val result = deduct(listOf(need("Sugar", line(16.0, "tbsp"))), pantry("Sugar", line(1.0, "cup")))
        assertTrue(result.items.isEmpty())
    }

    @Test
    fun onlyTheMatchingKindIsSubtracted() {
        val result = deduct(
            listOf(need("Garlic", line(2.0, "clove"), line(1.0, "tsp"))),
            pantry("Garlic", line(5.0, "clove")),
        )
        assertLine(line(1.0, "tsp"), result.items.single().lines.single())
    }

    @Test
    fun aToTasteNeedIsCoveredByAnyAmountLeftOver() {
        val toTaste = deduct(listOf(need("Pepper", unspecified = true)), pantry("Pepper", line(1.0, "tsp")))
        assertTrue(toTaste.items.isEmpty())
        // All of it goes to the measured need, so "plus some" stays.
        val usedUp = deduct(
            listOf(need("Oil", line(2.0, "tbsp"), unspecified = true)),
            pantry("Oil", line(2.0, "tbsp")),
        )
        val left = usedUp.items.single()
        assertTrue(left.lines.isEmpty())
        assertTrue(left.hasUnspecifiedAmount)
    }

    @Test
    fun someWithoutAnAmountStaysButIsMarkedHaveSome() {
        val result = deduct(listOf(need("Rice", line(1.0, "cup"))), pantry("Rice"))
        assertLine(line(1.0, "cup"), result.items.single().lines.single())
        assertEquals(setOf("rice"), result.haveSomeKeys)
    }

    @Test
    fun anAmountThatCannotBeComparedIsMarkedHaveSome() {
        // A can of beans at home against cups in the recipe: the user decides.
        val result = deduct(listOf(need("Black beans", line(1.5, "cup"))), pantry("Black beans", line(1.0, "can")))
        assertLine(line(1.5, "cup"), result.items.single().lines.single())
        assertEquals(setOf(IngredientNames.normalize("Black beans")), result.haveSomeKeys)
    }

    @Test
    fun itemsNotInThePantryAreUntouched() {
        val needs = listOf(need("Tortillas", line(8.0, null)))
        val result = deduct(needs, pantry("Flour", line(1.0, "cup")))
        assertSame(needs.single(), result.items.single())
    }

    // Restocking from bought items

    private fun bought(name: String, vararg lines: QuantityLine) = ShoppingItem(
        id = "s-$name",
        listId = "list",
        key = IngredientNames.normalize(name),
        displayName = name,
        lines = lines.toList(),
        ingredientId = "ing-$name",
        aisleId = "aisle-$name",
        status = ShoppingStatus.BOUGHT,
    )

    @Test
    fun boughtItemsStartAPantryEntry() {
        val added = PantryRestock.add(null, bought("Flour", line(2.0, "cup")), newId = { "new" }, now = 5L)
        assertEquals("new", added.id)
        assertEquals("flour", added.key)
        assertEquals("aisle-Flour", added.aisleId)
        assertEquals("ing-Flour", added.ingredientId)
        assertLine(line(2.0, "cup"), QuantityLine(added.quantity!!, added.unit))
        assertEquals(5L, added.updatedAt)
    }

    @Test
    fun boughtAmountsAddToWhatIsThereInItsUnit() {
        val added = PantryRestock.add(pantry("Flour", line(1.0, "cup")), bought("Flour", line(8.0, "tbsp")), now = 1L)
        assertEquals("p-Flour", added.id)
        assertLine(line(1.5, "cup"), QuantityLine(added.quantity!!, added.unit))
    }

    @Test
    fun aDifferentKindReplacesTheAmount() {
        val added = PantryRestock.add(pantry("Beans", line(1.0, "cup")), bought("Beans", line(2.0, "can")), now = 1L)
        assertLine(line(2.0, "can"), QuantityLine(added.quantity!!, added.unit))
    }

    @Test
    fun someWithoutAnAmountTakesTheBoughtAmount() {
        val added = PantryRestock.add(pantry("Rice"), bought("Rice", line(2.0, "lb")), now = 1L)
        assertLine(line(2.0, "lb"), QuantityLine(added.quantity!!, added.unit))
    }

    @Test
    fun boughtWithoutAnAmountKeepsWhatIsThereOrSaysSome() {
        assertNull(PantryRestock.add(null, bought("Basil"), newId = { "n" }, now = 1L).quantity)
        val kept = PantryRestock.add(pantry("Basil", line(1.0, "bunch")), bought("Basil"), now = 1L)
        assertLine(line(1.0, "bunch"), QuantityLine(kept.quantity!!, kept.unit))
    }

    @Test
    fun alwaysHaveItemsAreLeftAsTheyAre() {
        val salt = pantry("Salt", always = true)
        assertSame(salt, PantryRestock.add(salt, bought("Salt", line(1.0, "box")), now = 1L))
    }
}
