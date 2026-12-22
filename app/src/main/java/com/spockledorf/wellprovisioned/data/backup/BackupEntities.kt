package com.spockledorf.wellprovisioned.data.backup

import com.spockledorf.wellprovisioned.data.db.entity.AisleEntity
import com.spockledorf.wellprovisioned.data.db.entity.CategoryEntity
import com.spockledorf.wellprovisioned.data.db.entity.IngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.LastPriceEntity
import com.spockledorf.wellprovisioned.data.db.entity.MealPlanEntryEntity
import com.spockledorf.wellprovisioned.data.db.entity.PantryItemEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeIngredientEntity
import com.spockledorf.wellprovisioned.data.db.entity.RecipeTagCrossRef
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingItemEntity
import com.spockledorf.wellprovisioned.data.db.entity.ShoppingListEntity
import com.spockledorf.wellprovisioned.data.db.entity.TagEntity
import com.spockledorf.wellprovisioned.data.db.entity.UnitEntity
import com.spockledorf.wellprovisioned.domain.backup.BackupAisle
import com.spockledorf.wellprovisioned.domain.backup.BackupCategory
import com.spockledorf.wellprovisioned.domain.backup.BackupIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupLastPrice
import com.spockledorf.wellprovisioned.domain.backup.BackupPantryItem
import com.spockledorf.wellprovisioned.domain.backup.BackupPlanEntry
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipe
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeIngredient
import com.spockledorf.wellprovisioned.domain.backup.BackupRecipeTag
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingItem
import com.spockledorf.wellprovisioned.domain.backup.BackupShoppingList
import com.spockledorf.wellprovisioned.domain.backup.BackupTag
import com.spockledorf.wellprovisioned.domain.backup.BackupUnit
import java.time.LocalDate

// Backup rows to and from Room entities. The rows are the file format and live in shared/
// (domain/backup) for the web app; Room is Android-only, so the conversions stay here.

internal fun BackupCategory.toEntity() = CategoryEntity(id, name, sortOrder, isBuiltIn)

internal fun BackupCategory.Companion.of(e: CategoryEntity) =
    BackupCategory(e.id, e.name, e.sortOrder, e.isBuiltIn)

internal fun BackupAisle.toEntity() = AisleEntity(id, name, sortOrder)

internal fun BackupAisle.Companion.of(e: AisleEntity) =
    BackupAisle(e.id, e.name, e.sortOrder)

internal fun BackupUnit.toEntity() = UnitEntity(id, singular, plural, abbr, dimension, toBase, baseUnit, system, isBuiltIn)

internal fun BackupUnit.Companion.of(e: UnitEntity) =
    BackupUnit(e.id, e.singular, e.plural, e.abbr, e.dimension, e.toBase, e.baseUnit, e.system, e.isBuiltIn)

internal fun BackupTag.toEntity() = TagEntity(id, name)

internal fun BackupTag.Companion.of(e: TagEntity) =
    BackupTag(e.id, e.name)

internal fun BackupIngredient.toEntity() = IngredientEntity(id, name, normalizedName, defaultAisleId, excludeFromShopping, isStaple)

internal fun BackupIngredient.Companion.of(e: IngredientEntity) =
    BackupIngredient(e.id, e.name, e.normalizedName, e.defaultAisleId, e.excludeFromShopping, e.isStaple)

internal fun BackupRecipe.toEntity() = RecipeEntity(
    id, name, categoryId, prepMinutes, cookMinutes, servings, calories, directionsJson, notes, sourceUrl,
    isFavorite, isComplete, createdAt, updatedAt,
)

internal fun BackupRecipe.Companion.of(e: RecipeEntity) =
    BackupRecipe(
        e.id, e.name, e.categoryId, e.prepMinutes, e.cookMinutes, e.servings, e.calories, e.directionsJson,
        e.notes, e.sourceUrl, e.isFavorite, e.isComplete, e.createdAt, e.updatedAt,
    )

internal fun BackupRecipeTag.toEntity() = RecipeTagCrossRef(recipeId, tagId)

internal fun BackupRecipeTag.Companion.of(e: RecipeTagCrossRef) =
    BackupRecipeTag(e.recipeId, e.tagId)

internal fun BackupRecipeIngredient.toEntity() = RecipeIngredientEntity(id, recipeId, sortOrder, quantity, unitId, ingredientId, prep)

internal fun BackupRecipeIngredient.Companion.of(e: RecipeIngredientEntity) =
    BackupRecipeIngredient(e.id, e.recipeId, e.sortOrder, e.quantity, e.unitId, e.ingredientId, e.prep)

internal fun BackupPlanEntry.toEntity() = MealPlanEntryEntity(
    id, LocalDate.parse(date), slot, type, recipeId, text, leftoversFromEntryId, servingsOverride, createdAt, updatedAt, position,
)

internal fun BackupPlanEntry.Companion.of(e: MealPlanEntryEntity) =
    BackupPlanEntry(
        e.id, e.date.toString(), e.slot, e.type, e.recipeId, e.text, e.leftoversFromEntryId, e.servingsOverride,
        e.createdAt, e.updatedAt, e.position,
    )

internal fun BackupShoppingList.toEntity() = ShoppingListEntity(id, LocalDate.parse(startDate), LocalDate.parse(endDate), generatedAt)

internal fun BackupShoppingList.Companion.of(e: ShoppingListEntity) =
    BackupShoppingList(e.id, e.startDate.toString(), e.endDate.toString(), e.generatedAt)

internal fun BackupShoppingItem.toEntity() = ShoppingItemEntity(
    id, listId, key, ingredientId, displayName, aisleId, linesJson, hasUnspecifiedAmount, status, isManual,
    sourceRecipeIdsJson, createdAt, updatedAt, priceCents, unitPriceCents, priceAmount, priceUnitId,
)

internal fun BackupShoppingItem.Companion.of(e: ShoppingItemEntity) =
    BackupShoppingItem(
        e.id, e.listId, e.key, e.ingredientId, e.displayName, e.aisleId, e.linesJson, e.hasUnspecifiedAmount,
        e.status, e.isManual, e.sourceRecipeIdsJson, e.createdAt, e.updatedAt,
        e.priceCents, e.unitPriceCents, e.priceAmount, e.priceUnitId,
    )

internal fun BackupLastPrice.toEntity() = LastPriceEntity(key, priceCents, unitPriceCents, priceAmount, priceUnitId, updatedAt)

internal fun BackupLastPrice.Companion.of(e: LastPriceEntity) =
    BackupLastPrice(e.key, e.priceCents, e.unitPriceCents, e.priceAmount, e.priceUnitId, e.updatedAt)

internal fun BackupPantryItem.toEntity() = PantryItemEntity(id, key, displayName, ingredientId, aisleId, quantity, unitId, alwaysHave, updatedAt)

internal fun BackupPantryItem.Companion.of(e: PantryItemEntity) =
    BackupPantryItem(
        e.id, e.key, e.displayName, e.ingredientId, e.aisleId, e.quantity, e.unitId, e.alwaysHave, e.updatedAt,
    )
