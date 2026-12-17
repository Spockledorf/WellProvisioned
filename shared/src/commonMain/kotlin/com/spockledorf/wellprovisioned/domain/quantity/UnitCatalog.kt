package com.spockledorf.wellprovisioned.domain.quantity

import com.spockledorf.wellprovisioned.domain.model.UnitDef

/** Lookup of the units the app knows about, by id. */
public class UnitCatalog(units: Collection<UnitDef>) {
    public val all: List<UnitDef> = units.toList()

    private val byId: Map<String, UnitDef> = all.associateBy { it.id }

    public fun byId(id: String): UnitDef? = byId[id]
}
