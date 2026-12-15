package com.spockledorf.wellprovisioned.domain.shopping

import com.spockledorf.wellprovisioned.domain.SeedUnits
import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.Price
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.quantity.QuantityLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** SHOPPING_LIST_SPEC.md sections 7 (regeneration), 8 (sorting) and 9 (sharing). */
class ShoppingListMergeTest {

    private fun line(q: Double, unitId: String?) = QuantityLine(q, unitId?.let(SeedUnits::unit))

    private fun fresh(name: String, vararg lines: QuantityLine, unspecified: Boolean = false, recipe: String = "r") =
        AggregatedItem(IngredientNames.normalize(name), name, lines.toList(), unspecified, setOf(recipe))

    private fun item(
        name: String,
        vararg lines: QuantityLine,
        status: ShoppingStatus = ShoppingStatus.NEED,
        aisleId: String? = null,
        manual: Boolean = false,
        id: String = "id-$name",
    ) = ShoppingItem(
        id = id,
        listId = "list",
        key = if (manual) ShoppingItem.MANUAL_KEY_PREFIX + name else IngredientNames.normalize(name),
        displayName = name,
        lines = lines.toList(),
        aisleId = aisleId,
        status = status,
        isManual = manual,
    )

    private val placements = mapOf(
        "garlic" to IngredientPlacement("ing-garlic", "produce"),
        "milk" to IngredientPlacement("ing-milk", "dairy"),
    )

    private fun merge(existing: List<ShoppingItem>, vararg fresh: AggregatedItem): List<ShoppingItem> {
        var n = 0
        return ShoppingListMerge.merge(existing, fresh.toList(), "list", placements::get, newId = { "new${n++}" })
    }

    @Test
    fun firstGenerationMakesNeedItemsWithAisles() {
        val result = merge(emptyList(), fresh("Garlic", line(3.0, "clove")), fresh("Paprika", line(1.0, "tsp")))
        val garlic = result.single { it.key == "garlic" }
        assertEquals(ShoppingStatus.NEED, garlic.status)
        assertEquals("ing-garlic", garlic.ingredientId)
        assertEquals("produce", garlic.aisleId)
        assertEquals("list", garlic.listId)
        assertEquals(listOf(line(3.0, "clove")), garlic.lines)
        assertNull(result.single { it.key == "paprika" }.aisleId)
    }

    @Test
    fun regenerationKeepsStatusAndIdAndUpdatesAmounts() {
        val existing = listOf(item("Garlic", line(3.0, "clove"), status = ShoppingStatus.HAVE_AT_HOME))
        val garlic = merge(existing, fresh("Garlic", line(5.0, "clove"), recipe = "tacos")).single()
        assertEquals("id-Garlic", garlic.id)
        assertEquals(ShoppingStatus.HAVE_AT_HOME, garlic.status)
        assertEquals(listOf(line(5.0, "clove")), garlic.lines)
        assertEquals(setOf("tacos"), garlic.sourceRecipeIds)
    }

    @Test
    fun regenerationKeepsAPriceEnteredAtTheStore() {
        val existing = listOf(item("Milk", line(1.0, "cup"), status = ShoppingStatus.BOUGHT).copy(price = Price.Total(249)))
        val milk = merge(existing, fresh("Milk", line(1.0, "cup"))).single()
        assertEquals(Price.Total(249), milk.price)
        assertEquals(ShoppingStatus.BOUGHT, milk.status)
    }

    @Test
    fun goneItemsDropUnlessBought() {
        val existing = listOf(
            item("Garlic", status = ShoppingStatus.NEED),
            item("Milk", status = ShoppingStatus.HAVE_AT_HOME),
            item("Eggs", status = ShoppingStatus.BOUGHT),
        )
        assertEquals(listOf("Eggs"), merge(existing).map { it.displayName })
    }

    @Test
    fun manualItemsAreNeverTouched() {
        val manual = item("Paper towels", manual = true, status = ShoppingStatus.BOUGHT)
        assertEquals(listOf(manual), merge(listOf(manual)))
        // A manual item does not absorb a generated one with the same name.
        val result = merge(listOf(item("Garlic", manual = true)), fresh("Garlic", line(1.0, "clove")))
        assertEquals(2, result.size)
    }

    @Test
    fun boughtFlipsBackToNeedOnlyWhenMoreIsNeeded() {
        fun after(old: QuantityLine?, new: QuantityLine?, newUnspecified: Boolean = false): ShoppingStatus {
            val existing = item("Milk", *listOfNotNull(old).toTypedArray(), status = ShoppingStatus.BOUGHT)
            return merge(listOf(existing), fresh("Milk", *listOfNotNull(new).toTypedArray(), unspecified = newUnspecified))
                .single().status
        }
        assertEquals(ShoppingStatus.BOUGHT, after(line(2.0, "cup"), line(2.0, "cup")))
        assertEquals(ShoppingStatus.BOUGHT, after(line(2.0, "cup"), line(1.0, "cup")))
        // Same base amount in other units is not more (1 cup = 16 tbsp).
        assertEquals(ShoppingStatus.BOUGHT, after(line(1.0, "cup"), line(16.0, "tbsp")))
        assertEquals(ShoppingStatus.NEED, after(line(1.0, "cup"), line(1.5, "cup")))
        assertEquals(ShoppingStatus.NEED, after(line(1.0, "cup"), line(1.0, "lb"))) // a new kind of amount
        assertEquals(ShoppingStatus.NEED, after(line(2.0, null), line(3.0, null)))
        assertEquals(ShoppingStatus.BOUGHT, after(line(1.0, "can"), line(1.0, "can")))
        assertEquals(ShoppingStatus.NEED, after(line(1.0, "can"), line(2.0, "can")))
        // Bought "to taste": an amount now is still not clearly more, keep it simple and ask again.
        assertEquals(ShoppingStatus.NEED, after(null, line(1.0, "tsp")))
        assertEquals(ShoppingStatus.BOUGHT, after(null, null, newUnspecified = true))
    }

    private val aisles = listOf(Aisle("dairy", "Dairy", 2), Aisle("produce", "Produce", 1))

    @Test
    fun arrangeGroupsByAisleOrderNameAndSinksBought() {
        val items = listOf(
            item("Onion", aisleId = "produce", status = ShoppingStatus.BOUGHT),
            item("milk", aisleId = "dairy"),
            item("Garlic", aisleId = "produce"),
            item("Basil", aisleId = "produce"),
            item("Paper towels", manual = true),
            item("Salt", aisleId = "gone-aisle"),
            item("Butter", aisleId = "dairy", status = ShoppingStatus.HAVE_AT_HOME),
        )
        val sections = arrangeShoppingList(items, aisles)
        assertEquals(listOf("produce", "dairy", null), sections.aisles.map { it.aisle?.id })
        assertEquals(listOf("Basil", "Garlic", "Onion"), sections.aisles[0].items.map { it.displayName })
        assertEquals(listOf("milk"), sections.aisles[1].items.map { it.displayName })
        // Unknown aisle and manual items go to "Other", at the end.
        assertEquals(listOf("Paper towels", "Salt"), sections.aisles[2].items.map { it.displayName })
        assertEquals(listOf("Butter"), sections.haveAtHome.map { it.displayName })
        assertEquals(5, sections.remainingCount) // Basil, Garlic, milk, Paper towels, Salt
        assertEquals(1, sections.boughtCount)
    }

    @Test
    fun emptyAislesAreLeftOut() {
        val sections = arrangeShoppingList(listOf(item("Milk", aisleId = "dairy")), aisles)
        assertEquals(listOf("dairy"), sections.aisles.map { it.aisle?.id })
        assertTrue(sections.haveAtHome.isEmpty())
    }

    @Test
    fun shareTextListsUncheckedItemsByAisle() {
        val items = listOf(
            item("Garlic", line(3.0, "clove"), aisleId = "produce"),
            item("Red onion", line(2.0, "small"), aisleId = "produce"),
            item("Onion", line(1.0, null), aisleId = "produce", status = ShoppingStatus.BOUGHT),
            item("Milk", line(1.0, "cup"), line(8.0, "oz"), aisleId = "dairy"),
            item("Butter", aisleId = "dairy", status = ShoppingStatus.HAVE_AT_HOME),
            item("Paper towels", manual = true),
        ).map { if (it.displayName == "Milk") it.copy(hasUnspecifiedAmount = true) else it }
        val text = ShoppingListText.format(
            title = "Well Provisioned: Shopping list (Dec 14 to Dec 20)",
            sections = arrangeShoppingList(items, aisles),
            otherAisleName = "Other",
            plusSome = "plus some",
        )
        val expected = """
            Well Provisioned: Shopping list (Dec 14 to Dec 20)

            PRODUCE
            [ ] Garlic: 3 cloves
            [ ] Red onion: 2 small

            DAIRY
            [ ] Milk: 1 cup, 8 oz, plus some

            OTHER
            [ ] Paper towels
        """.trimIndent()
        assertEquals(expected, text)
        assertFalse(text.contains("Butter"))
    }
}
