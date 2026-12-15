package com.spockledorf.wellprovisioned.domain.pantry

import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.PantryItem

/** One aisle's pantry items; [aisle] is null for the "Other" group. */
public data class PantrySection(val aisle: Aisle?, val items: List<PantryItem>)

/** Groups the pantry by aisle in store order, "Other" last, items by name within each. */
public fun arrangePantry(items: List<PantryItem>, aisles: List<Aisle>): List<PantrySection> {
    val known = aisles.associateBy { it.id }
    val byAisle = items.groupBy { item -> item.aisleId?.takeIf { it in known } }
    val sorted = aisles.sortedWith(compareBy({ it.sortOrder }, { it.name }))
    return (sorted.map { it.id } + listOf(null))
        .mapNotNull { id ->
            byAisle[id]?.let { group ->
                PantrySection(id?.let(known::getValue), group.sortedBy { it.displayName.lowercase() })
            }
        }
}
