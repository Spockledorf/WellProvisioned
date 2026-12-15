package com.spockledorf.wellprovisioned.domain.pantry

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import com.spockledorf.wellprovisioned.domain.shopping.AggregatedItem
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Cooked it": what cooking a recipe takes out of the pantry. */
class PantryUsageTest {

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

    @Test
    fun usedAmountsComeOffInThePantrysUnit() {
        val use = PantryUsage.plan(listOf(need("Flour", line(8.0, "tbsp"))), listOf(pantry("Flour", line(2.0, "cup")))).single()
        assertEquals(PantryUseKind.SUBTRACT, use.kind)
        assertEquals("cup", use.after!!.unit!!.id)
        assertEquals(1.5, use.after!!.quantity!!, 1.5e-4)
        assertEquals("p-Flour", use.after!!.id)
        assertTrue(use.selectedByDefault)
    }

    @Test
    fun usingAllOrMoreUsesItUp() {
        val uses = PantryUsage.plan(
            listOf(need("Milk", line(1.0, "cup")), need("Eggs", line(3.0, null))),
            listOf(pantry("Milk", line(16.0, "tbsp")), pantry("Eggs", line(2.0, null))),
        )
        assertEquals(listOf(PantryUseKind.USED_UP, PantryUseKind.USED_UP), uses.map { it.kind })
        assertTrue(uses.all { it.after == null && it.selectedByDefault })
    }

    @Test
    fun staplesAndThingsNotInThePantryAreLeftOut() {
        val uses = PantryUsage.plan(
            listOf(need("Salt", line(0.5, "tsp")), need("Tortillas", line(8.0, null))),
            listOf(pantry("Salt", always = true)),
        )
        assertTrue(uses.isEmpty())
    }

    @Test
    fun unknownAmountsAreOfferedButNotPicked() {
        val uses = PantryUsage.plan(
            listOf(
                need("Rice", line(1.0, "cup")),
                need("Black beans", line(1.5, "cup")),
                need("Pepper", unspecified = true),
            ),
            listOf(pantry("Rice"), pantry("Black beans", line(1.0, "can")), pantry("Pepper", line(1.0, "tsp"))),
        )
        assertEquals(List(3) { PantryUseKind.UNKNOWN }, uses.map { it.kind })
        assertTrue(uses.none { it.selectedByDefault })
        // Picking one removes it from the pantry.
        assertTrue(uses.all { it.after == null })
    }

    @Test
    fun usesFollowTheRecipeOrderAndSayWhatWasUsed() {
        val uses = PantryUsage.plan(
            listOf(need("Oil", line(2.0, "tbsp")), need("Flour", line(1.0, "cup"))),
            listOf(pantry("Flour", line(5.0, "cup")), pantry("Oil", line(1.0, "cup"))),
        )
        assertEquals(listOf("Oil", "Flour"), uses.map { it.before.displayName })
        assertEquals("tbsp", uses.first().used!!.unit!!.id)
        assertFalse(uses.any { it.kind == PantryUseKind.USED_UP })
        assertNull(PantryUsage.plan(emptyList(), emptyList()).firstOrNull())
    }
}
