package com.spockledorf.wellprovisioned.data.repo

import androidx.room.withTransaction
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.data.db.entity.MealPlanEntryEntity
import com.spockledorf.wellprovisioned.data.repo.Mappers.toDomain
import com.spockledorf.wellprovisioned.data.repo.Mappers.toEntity
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealPlanEntry
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

public class RoomMealPlanRepository @Inject constructor(
    private val db: WellProvisionedDatabase,
    private val clock: Clock,
) : MealPlanRepository {

    private val dao = db.mealPlanDao()

    override fun observeEntries(start: LocalDate, end: LocalDate): Flow<List<MealPlanEntry>> =
        dao.observeRange(start, end).map { rows -> rows.map { it.toDomain() } }

    override suspend fun entries(start: LocalDate, end: LocalDate): List<MealPlanEntry> =
        dao.range(start, end).map { it.toDomain() }

    override suspend fun setEntry(entry: MealPlanEntry): Result<Unit> {
        if (entry.type == MealEntryType.RECIPE) {
            val recipeId = entry.recipeId
                ?: return Result.failure(IllegalArgumentException("A recipe entry needs a recipe"))
            if (db.recipeDao().byId(recipeId) == null) {
                return Result.failure(NoSuchElementException("No recipe $recipeId"))
            }
        }
        return catchingSql {
            db.withTransaction {
                val now = clock.millis()
                val previous = dao.inSlot(entry.date, entry.slot)
                dao.replaceSlot(
                    MealPlanEntryEntity(
                        id = entry.id,
                        date = entry.date,
                        slot = entry.slot,
                        type = entry.type,
                        recipeId = entry.recipeId.takeIf { entry.type == MealEntryType.RECIPE },
                        text = entry.text?.trim()?.ifEmpty { null },
                        leftoversFromEntryId = entry.leftoversFromEntryId
                            ?.takeIf { entry.type == MealEntryType.LEFTOVERS && it != entry.id },
                        servingsOverride = entry.servingsOverride
                            ?.takeIf { entry.type == MealEntryType.RECIPE && it > 0 },
                        createdAt = previous?.takeIf { it.id == entry.id }?.createdAt
                            ?: entry.createdAt.takeIf { it > 0 } ?: now,
                        updatedAt = now,
                    ),
                )
            }
        }
    }

    override suspend fun clearSlot(date: LocalDate, slot: MealSlot) {
        dao.deleteSlot(date, slot)
    }

    override suspend fun addEntries(entries: List<MealPlanEntry>): List<MealPlanEntry> = db.withTransaction {
        val now = clock.millis()
        entries.filter { entry ->
            val recipeOk = entry.type != MealEntryType.RECIPE ||
                entry.recipeId?.let { db.recipeDao().byId(it) } != null
            recipeOk && dao.inSlot(entry.date, entry.slot) == null
        }.map { entry ->
            val saved = entry.copy(createdAt = now, updatedAt = now)
            dao.insert(saved.toEntity())
            saved
        }
    }

    override suspend fun deleteEntries(ids: Collection<String>) {
        ids.chunked(MAX_IDS_PER_QUERY).forEach { dao.deleteByIds(it) }
    }

    private companion object {
        const val MAX_IDS_PER_QUERY = 500
    }
}
