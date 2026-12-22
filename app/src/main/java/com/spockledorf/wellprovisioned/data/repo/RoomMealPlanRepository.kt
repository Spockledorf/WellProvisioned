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
        checkRecipe(entry)?.let { return Result.failure(it) }
        return catchingSql {
            db.withTransaction {
                val now = clock.millis()
                val meal = dao.inMeal(entry.date, entry.slot)
                val existing = dao.byId(entry.id)
                when {
                    existing != null -> {
                        val sameMeal = existing.date == entry.date && existing.slot == entry.slot
                        val position = if (sameMeal) existing.position else nextPosition(meal)
                        dao.update(clean(entry, existing.createdAt, now, position))
                    }
                    meal.isEmpty() -> dao.insert(clean(entry, entry.createdAt.takeIf { it > 0 } ?: now, now, 0))
                    else -> {
                        val first = meal.first()
                        dao.deleteByIds(listOf(first.id))
                        dao.insert(clean(entry, entry.createdAt.takeIf { it > 0 } ?: now, now, first.position))
                    }
                }
            }
        }
    }

    override suspend fun addEntry(entry: MealPlanEntry): Result<MealPlanEntry> {
        checkRecipe(entry)?.let { return Result.failure(it) }
        return catchingSql {
            db.withTransaction {
                val now = clock.millis()
                val saved = clean(entry, now, now, nextPosition(dao.inMeal(entry.date, entry.slot)))
                dao.insert(saved)
                saved.toDomain()
            }
        }
    }

    override suspend fun moveEntry(id: String, by: Int) {
        db.withTransaction {
            val entry = dao.byId(id) ?: return@withTransaction
            val meal = dao.inMeal(entry.date, entry.slot).toMutableList()
            val from = meal.indexOfFirst { it.id == id }
            val to = from + by
            if (from < 0 || to !in meal.indices || by == 0) return@withTransaction
            meal.add(to, meal.removeAt(from))
            val now = clock.millis()
            meal.forEachIndexed { index, row -> if (row.position != index || row.id == id) dao.setPosition(row.id, index, now) }
        }
    }

    override suspend fun removeEntry(id: String): MealPlanEntry? = db.withTransaction {
        val entry = dao.byId(id) ?: return@withTransaction null
        dao.deleteByIds(listOf(id))
        entry.toDomain()
    }

    override suspend fun clearSlot(date: LocalDate, slot: MealSlot): List<MealPlanEntry> = db.withTransaction {
        val meal = dao.inMeal(date, slot)
        dao.deleteSlot(date, slot)
        meal.map { it.toDomain() }
    }

    override suspend fun restoreEntries(entries: List<MealPlanEntry>): Int = db.withTransaction {
        val now = clock.millis()
        entries.count { entry ->
            val ok = dao.byId(entry.id) == null && checkRecipe(entry) == null
            if (ok) {
                // A leftovers source that is gone too is dropped, as deleting it did.
                val source = entry.leftoversFromEntryId?.takeIf { dao.byId(it) != null }
                dao.insert(entry.copy(leftoversFromEntryId = source, updatedAt = now).toEntity())
            }
            ok
        }
    }

    override suspend fun addEntries(entries: List<MealPlanEntry>): List<MealPlanEntry> = db.withTransaction {
        val now = clock.millis()
        val occupied = entries.map { it.date to it.slot }.distinct()
            .filterTo(HashSet()) { (date, slot) -> dao.inMeal(date, slot).isNotEmpty() }
        entries.filter { entry ->
            val recipeOk = entry.type != MealEntryType.RECIPE ||
                entry.recipeId?.let { db.recipeDao().byId(it) } != null
            recipeOk && (entry.date to entry.slot) !in occupied
        }.map { entry ->
            val saved = entry.copy(createdAt = now, updatedAt = now)
            dao.insert(saved.toEntity())
            saved
        }
    }

    override suspend fun deleteEntries(ids: Collection<String>) {
        ids.chunked(MAX_IDS_PER_QUERY).forEach { dao.deleteByIds(it) }
    }

    private suspend fun checkRecipe(entry: MealPlanEntry): Exception? {
        if (entry.type != MealEntryType.RECIPE) return null
        val recipeId = entry.recipeId ?: return IllegalArgumentException("A recipe entry needs a recipe")
        return if (db.recipeDao().byId(recipeId) == null) NoSuchElementException("No recipe $recipeId") else null
    }

    private fun nextPosition(meal: List<MealPlanEntryEntity>): Int = (meal.maxOfOrNull { it.position } ?: -1) + 1

    /** Keeps only the fields that belong to the entry's type, as the slot editor does. */
    private fun clean(entry: MealPlanEntry, createdAt: Long, now: Long, position: Int) = MealPlanEntryEntity(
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
        createdAt = createdAt,
        updatedAt = now,
        position = position,
    )

    private companion object {
        const val MAX_IDS_PER_QUERY = 500
    }
}
