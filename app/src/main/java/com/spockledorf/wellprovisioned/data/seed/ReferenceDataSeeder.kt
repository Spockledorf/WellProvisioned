package com.spockledorf.wellprovisioned.data.seed

import com.spockledorf.wellprovisioned.data.db.dao.ReferenceDataDao
import com.spockledorf.wellprovisioned.data.db.entity.AisleEntity
import com.spockledorf.wellprovisioned.data.db.entity.CategoryEntity
import com.spockledorf.wellprovisioned.data.db.entity.UnitEntity
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.UnitSystem
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import javax.inject.Inject
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException

/** Loads categories, units and aisles from seed/reference_data.json on first run. */
public class ReferenceDataSeeder @Inject constructor(
    private val dao: ReferenceDataDao,
    private val settings: SettingsRepository,
    private val source: SeedSource,
) {
    /**
     * Seeds once; later calls do nothing. Rows that already exist are left alone, so the user's
     * edits survive. Returns false if the seed file is missing or unreadable (nothing is marked
     * as seeded, so the next start tries again).
     */
    public suspend fun seedIfNeeded(): Boolean {
        if (settings.settings.first().hasSeededReferenceData) return true
        val seed = parse() ?: return false

        dao.insertCategories(
            seed.categories.mapIndexed { index, it ->
                CategoryEntity(categoryId(it.name), it.name.trim(), sortOrder = index + 1, isBuiltIn = true)
            },
        )
        dao.insertAisles(
            seed.aisles.mapIndexed { index, it ->
                AisleEntity(aisleId(it.name), it.name.trim(), sortOrder = it.sortOrder ?: (index + 1))
            },
        )
        dao.insertUnits(seed.units.mapNotNull { it.toEntity() })
        settings.setHasSeededReferenceData(true)
        return true
    }

    private fun parse(): ReferenceSeed? {
        val text = source.read(SeedSource.REFERENCE_DATA) ?: return null
        return try {
            SeedJson.json.decodeFromString<ReferenceSeed>(text)
        } catch (e: SerializationException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun UnitSeed.toEntity(): UnitEntity? {
        val dimension = Dimension.entries.firstOrNull { it.name == dimension } ?: return null
        return UnitEntity(
            id = id,
            singular = singular,
            plural = plural,
            abbr = abbr,
            dimension = dimension,
            toBase = toBase,
            baseUnit = base,
            system = UnitSystem.entries.firstOrNull { it.name == system },
            isBuiltIn = true,
        )
    }

    public companion object {
        public fun categoryId(name: String): String = SeedJson.stableId("category", name)

        public fun aisleId(name: String): String = SeedJson.stableId("aisle", name)
    }
}
