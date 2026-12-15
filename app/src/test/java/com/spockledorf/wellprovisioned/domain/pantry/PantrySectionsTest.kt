package com.spockledorf.wellprovisioned.domain.pantry

import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import org.junit.Assert.assertEquals
import org.junit.Test

class PantrySectionsTest {

    private fun item(name: String, aisleId: String?) = PantryItem(id = name, key = name.lowercase(), displayName = name, aisleId = aisleId)

    @Test
    fun groupsByAisleInStoreOrderWithOtherLast() {
        val aisles = listOf(Aisle("b", "Baking", 2), Aisle("p", "Produce", 1), Aisle("empty", "Frozen", 3))
        val sections = arrangePantry(
            listOf(item("sugar", "b"), item("Flour", "b"), item("Paper towels", null), item("Apples", "p"), item("Ghost", "gone")),
            aisles,
        )
        assertEquals(
            listOf("Produce" to listOf("Apples"), "Baking" to listOf("Flour", "sugar"), null to listOf("Ghost", "Paper towels")),
            sections.map { it.aisle?.name to it.items.map { item -> item.displayName } },
        )
    }
}
