package com.spockledorf.wellprovisioned.data.repo

import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.data.db.entity.PantryItemEntity
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.quantity.UnitCatalog
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

public class RoomPantryRepository @Inject constructor(
    db: WellProvisionedDatabase,
    private val referenceData: ReferenceDataRepository,
    private val clock: Clock,
) : PantryRepository {

    private val dao = db.pantryDao()
    private val ingredients = db.ingredientDao()

    override fun observePantry(): Flow<List<PantryItem>> = dao.observeAll().map { rows ->
        val catalog = referenceData.unitCatalog()
        rows.map { it.toDomain(catalog) }
    }

    override suspend fun items(): List<PantryItem> {
        val catalog = referenceData.unitCatalog()
        return dao.all().map { it.toDomain(catalog) }
    }

    override suspend fun item(id: String): PantryItem? = dao.byId(id)?.toDomain(referenceData.unitCatalog())

    override suspend fun save(item: PantryItem): Result<PantryItem> {
        val name = item.displayName.trim()
        if (name.isEmpty()) return Result.failure(IllegalArgumentException("Pantry item name is blank"))
        val key = IngredientNames.normalize(name)
        val known = ingredients.byNormalizedName(key)
        val quantity = item.quantity?.takeIf { it > 0.0 && it.isFinite() }
        val saved = item.copy(
            key = key,
            displayName = name,
            quantity = quantity,
            unit = item.unit.takeIf { quantity != null },
            ingredientId = known?.id ?: item.ingredientId.takeIf { item.key == key },
            aisleId = item.aisleId ?: known?.defaultAisleId,
            updatedAt = clock.millis(),
        )
        return catchingSql { dao.save(saved.toEntity()) }.map { saved }
    }

    override suspend fun saveAll(items: List<PantryItem>) {
        dao.upsert(items.map { it.toEntity() })
    }

    override suspend fun delete(ids: List<String>) {
        dao.deleteByIds(ids)
    }

    private fun PantryItem.toEntity() = PantryItemEntity(
        id = id,
        key = key,
        displayName = displayName,
        ingredientId = ingredientId,
        aisleId = aisleId,
        quantity = quantity,
        unitId = unit?.id,
        alwaysHave = alwaysHave,
        updatedAt = updatedAt,
    )

    private fun PantryItemEntity.toDomain(catalog: UnitCatalog) = PantryItem(
        id = id,
        key = key,
        displayName = displayName,
        quantity = quantity,
        unit = unitId?.let(catalog::byId),
        alwaysHave = alwaysHave,
        ingredientId = ingredientId,
        aisleId = aisleId,
        updatedAt = updatedAt,
    )
}
