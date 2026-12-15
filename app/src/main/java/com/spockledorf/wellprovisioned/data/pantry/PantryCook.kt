package com.spockledorf.wellprovisioned.data.pantry

import androidx.room.withTransaction
import com.spockledorf.wellprovisioned.data.db.WellProvisionedDatabase
import com.spockledorf.wellprovisioned.domain.model.PantryItem
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.pantry.PantryUsage
import com.spockledorf.wellprovisioned.domain.pantry.PantryUse
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.shopping.PlanNeeds
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListAggregator
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/** "Cooked it: update pantry" on a recipe, and its undo (docs/PLAN.md, M7). */
public class PantryCook @Inject constructor(
    private val db: WellProvisionedDatabase,
    private val recipes: RecipeRepository,
    private val referenceData: ReferenceDataRepository,
    private val settings: SettingsRepository,
    private val pantry: PantryRepository,
    private val clock: Clock,
) {
    /** What an update changed, kept for undo. */
    public data class Used(val count: Int, val pantryBefore: List<PantryItem>)

    /** The pantry items cooking [recipeId] for [servings] uses; empty when it uses none. */
    public suspend fun preview(recipeId: String, servings: Int?): Result<List<PantryUse>> = runCatching {
        val recipe = recipes.shoppingRecipes(listOf(recipeId))[recipeId] ?: return@runCatching emptyList()
        val metric = settings.settings.first().unitPreference == UnitPreference.METRIC
        val needs = ShoppingListAggregator(referenceData.unitCatalog(), preferMetric = metric)
            .aggregate(PlanNeeds.needsForCooking(recipe, servings))
        PantryUsage.plan(needs, pantry.items())
    }

    /** Applies [uses] in one transaction: smaller amounts are saved, used-up items removed. */
    public suspend fun apply(uses: List<PantryUse>): Result<Used> = runCatching {
        db.withTransaction {
            val now = clock.millis()
            pantry.saveAll(uses.mapNotNull { it.after?.copy(updatedAt = now) })
            pantry.delete(uses.filter { it.after == null }.map { it.before.id })
            Used(uses.size, uses.map { it.before })
        }
    }

    /** Puts the pantry back as it was before [used]. */
    public suspend fun undo(used: Used) {
        db.withTransaction { pantry.saveAll(used.pantryBefore) }
    }
}
