package com.spockledorf.wellprovisioned.data.shopping

import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.ShoppingList
import com.spockledorf.wellprovisioned.domain.model.UnitPreference
import com.spockledorf.wellprovisioned.domain.model.newId
import com.spockledorf.wellprovisioned.domain.pantry.PantryDeduction
import com.spockledorf.wellprovisioned.domain.plan.DateRange
import com.spockledorf.wellprovisioned.domain.repository.IngredientRepository
import com.spockledorf.wellprovisioned.domain.repository.MealPlanRepository
import com.spockledorf.wellprovisioned.domain.repository.PantryRepository
import com.spockledorf.wellprovisioned.domain.repository.RecipeRepository
import com.spockledorf.wellprovisioned.domain.repository.ReferenceDataRepository
import com.spockledorf.wellprovisioned.domain.repository.SettingsRepository
import com.spockledorf.wellprovisioned.domain.repository.ShoppingListRepository
import com.spockledorf.wellprovisioned.domain.shopping.IngredientPlacement
import com.spockledorf.wellprovisioned.domain.shopping.PlanNeeds
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListAggregator
import com.spockledorf.wellprovisioned.domain.shopping.ShoppingListMerge
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.flow.first

/**
 * Builds the shopping list from the plan (SHOPPING_LIST_SPEC.md) and saves it. There is one
 * current list: generating again, for the same or another range, merges into it, so check marks
 * and manual items survive (section 7).
 */
public class ShoppingListGenerator @Inject constructor(
    private val plan: MealPlanRepository,
    private val recipes: RecipeRepository,
    private val ingredients: IngredientRepository,
    private val referenceData: ReferenceDataRepository,
    private val settings: SettingsRepository,
    private val shopping: ShoppingListRepository,
    private val pantry: PantryRepository,
    private val clock: Clock,
) {
    public data class Generated(val listId: String, val itemCount: Int)

    public suspend fun generate(range: DateRange): Result<Generated> = runCatching {
        val entries = plan.entries(range.start, range.end)
        val recipeIds = entries.filter { it.type == MealEntryType.RECIPE }.mapNotNull { it.recipeId }.toSet()
        val needs = PlanNeeds.needsFor(entries, recipes.shoppingRecipes(recipeIds))
        val metric = settings.settings.first().unitPreference == UnitPreference.METRIC
        val aggregated = ShoppingListAggregator(referenceData.unitCatalog(), preferMetric = metric).aggregate(needs)
        // What is at home comes off (docs/PLAN.md, M7).
        val stillNeeded = PantryDeduction.apply(aggregated, pantry.items())
        val catalog = ingredients.observeIngredients().first().associateBy { it.normalizedName }

        val current = shopping.observeCurrentList().first()
        val listId = current?.id ?: newId()
        val existing = current?.let { shopping.items(it.id) }.orEmpty()
        val merged = ShoppingListMerge.merge(
            existing = existing,
            aggregated = stillNeeded.items,
            listId = listId,
            placement = { key -> catalog[key]?.let { IngredientPlacement(it.id, it.defaultAisleId) } },
            startAtHome = stillNeeded.haveSomeKeys,
        )
        shopping.replaceList(ShoppingList(listId, range.start, range.end, clock.millis()), merged)
        Generated(listId, merged.size)
    }
}
