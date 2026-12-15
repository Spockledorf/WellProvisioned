package com.spockledorf.wellprovisioned.domain.repository

import com.spockledorf.wellprovisioned.domain.model.Aisle
import com.spockledorf.wellprovisioned.domain.model.Category
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import kotlinx.coroutines.flow.Flow

/** Categories, aisles and units. Editing them (Settings > Manage lists) comes with M6. */
public interface ReferenceDataRepository {
    public fun observeCategories(): Flow<List<Category>>

    public fun observeAisles(): Flow<List<Aisle>>

    public fun observeUnits(): Flow<List<UnitDef>>

    /** All units as a lookup, for parsing, formatting and the shopping-list engine. */
    public suspend fun unitCatalog(): UnitCatalog
}
