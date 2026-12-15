package com.spockledorf.wellprovisioned.data.pantry

import androidx.room.withTransaction
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingItem
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.pantry.PantryRestock
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.domain.shopping.IngredientNames
import java.time.Clock
import javax.inject.Inject

/** "Move checked items to pantry" on the Shop tab, and its undo (docs/PLAN.md, M7). */
public class PantryStocker @Inject constructor(
    private val db: WellProvisionedDatabase,
    private val pantry: PantryRepository,
    private val shopping: ShoppingListRepository,
    private val clock: Clock,
) {
    /** What a move changed, kept for undo. */
    public data class Moved(
        val count: Int,
        val removedFromList: List<ShoppingItem>,
        val pantryBefore: List<PantryItem>,
        val createdIds: List<String>,
    )

    /** Adds every checked item on [listId] to the pantry and takes it off the list, in one transaction. */
    public suspend fun moveBought(listId: String): Result<Moved> = runCatching {
        db.withTransaction {
            val bought = shopping.items(listId).filter { it.status == ShoppingStatus.BOUGHT }
            val existing = pantry.items().associateBy { it.key }
            val now = clock.millis()
            val updated = bought
                // Manual items have a manual:<uuid> key; in the pantry they go by their name.
                .map { if (it.isManual) it.copy(key = IngredientNames.normalize(it.displayName)) else it }
                .filter { it.key.isNotBlank() }
                .groupBy { it.key }
                .map { (key, items) -> items.fold(existing[key]) { held, item -> PantryRestock.add(held, item, now) }!! }
            pantry.saveAll(updated)
            shopping.clearBought(listId)
            Moved(
                count = bought.size,
                removedFromList = bought,
                pantryBefore = updated.mapNotNull { existing[it.key] },
                createdIds = updated.filter { it.key !in existing }.map { it.id },
            )
        }
    }

    /** Puts the list and the pantry back as they were before [moved]. */
    public suspend fun undo(moved: Moved) {
        db.withTransaction {
            pantry.delete(moved.createdIds)
            pantry.saveAll(moved.pantryBefore)
            shopping.restoreItems(moved.removedFromList)
        }
    }
}
