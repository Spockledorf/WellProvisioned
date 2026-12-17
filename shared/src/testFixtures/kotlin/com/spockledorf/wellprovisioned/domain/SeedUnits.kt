package com.spockledorf.wellprovisioned.domain

import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.UnitDef
import com.spockledorf.wellprovisioned.domain.model.UnitSystem
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Test fixture: the real units from seed/reference_data.json, so tests use the seed data. The
 * file is compiled in as [REFERENCE_DATA_JSON] (generated), so this works on JavaScript too.
 */
object SeedUnits {
    @Serializable
    private data class SeedFile(val units: List<SeedUnit>)

    @Serializable
    private data class SeedUnit(
        val id: String,
        val singular: String,
        val plural: String,
        val abbr: String,
        val dimension: String,
        val toBase: Double? = null,
        val system: String? = null,
    )

    val catalog: UnitCatalog by lazy {
        val seed = Json { ignoreUnknownKeys = true }.decodeFromString<SeedFile>(REFERENCE_DATA_JSON)
        UnitCatalog(
            seed.units.map {
                UnitDef(
                    id = it.id,
                    singular = it.singular,
                    plural = it.plural,
                    abbr = it.abbr,
                    dimension = Dimension.valueOf(it.dimension),
                    toBase = it.toBase,
                    system = it.system?.let(UnitSystem::valueOf),
                )
            },
        )
    }

    fun unit(id: String): UnitDef = requireNotNull(catalog.byId(id)) { "No seed unit '$id'" }
}
