package com.spockledorf.wellprovisioned.data.repo

import com.spockledorf.wellprovisioned.data.db.dao.IngredientDao
import com.spockledorf.wellprovisioned.data.db.entity.IngredientEntity
import com.spockledorf.wellprovisioned.data.repo.Mappers.toDomain
import com.spockledorf.wellprovisioned.domain.model.Ingredient
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.repository.IngredientRepository
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

public class RoomIngredientRepository @Inject constructor(
    private val dao: IngredientDao,
) : IngredientRepository {

    override fun observeIngredients(): Flow<List<Ingredient>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun search(query: String, limit: Int): List<Ingredient> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        return dao.search("%${escapeLike(trimmed)}%", limit.coerceIn(1, 200)).map { it.toDomain() }
    }

    override suspend fun findOrCreate(name: String): Result<Ingredient> {
        val displayName = name.trim().replace(Regex("""\s+"""), " ")
        val key = IngredientNames.normalize(displayName)
        if (key.isEmpty()) return Result.failure(IllegalArgumentException("Ingredient name is blank"))
        dao.byNormalizedName(key)?.let { return Result.success(it.toDomain()) }

        val created = IngredientEntity(
            id = newId(), name = displayName, normalizedName = key, defaultAisleId = null,
            excludeFromShopping = false, isStaple = false,
        )
        dao.insert(created) // IGNORE: someone else may have created it meanwhile
        return Result.success((dao.byNormalizedName(key) ?: created).toDomain())
    }

    override suspend fun setDefaultAisle(ingredientId: String, aisleId: String?): Result<Unit> =
        catchingSql { dao.setDefaultAisle(ingredientId, aisleId) }

    internal companion object {
        fun escapeLike(text: String): String =
            text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
    }
}
