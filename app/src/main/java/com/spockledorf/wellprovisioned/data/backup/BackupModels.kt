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
import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.UnitSystem
import java.time.LocalDate
import kotlinx.serialization.Serializable

/**
 * The backup file (DATA_MODEL.md "Backup format"): every table plus settings. Field names are the
 * file format; change them only with a new [schemaVersion] and a reader for the old one. Dates
 * are ISO strings ("2026-12-14").
 */
@Serializable
internal data class BackupFile(
    val format: String,
    val schemaVersion: Int,
    val exportedAt: Long,
    val settings: BackupSettings,
    val categories: List<BackupCategory> = emptyList(),
    val aisles: List<BackupAisle> = emptyList(),
    val units: List<BackupUnit> = emptyList(),
    val tags: List<BackupTag> = emptyList(),
    val ingredients: List<BackupIngredient> = emptyList(),
    val recipes: List<BackupRecipe> = emptyList(),
    val recipeTags: List<BackupRecipeTag> = emptyList(),
    val recipeIngredients: List<BackupRecipeIngredient> = emptyList(),
    val mealPlanEntries: List<BackupPlanEntry> = emptyList(),
    val shoppingLists: List<BackupShoppingList> = emptyList(),
    val shoppingItems: List<BackupShoppingItem> = emptyList(),
    /** Since backup schemaVersion 2 (M7); absent in version 1 files. */
    val pantryItems: List<BackupPantryItem> = emptyList(),
    /** Since backup schemaVersion 3 (M8). */
    val lastPrices: List<BackupLastPrice> = emptyList(),
)

/** Settings as stored: week start "TODAY" or a day name; enums by name. */
@Serializable
internal data class BackupSettings(
    val weekStart: String,
    val visibleSlots: List<MealSlot>,
    val unitPreference: String,
    val themeMode: String,
    /** Since backup schemaVersion 3 (M8); absent in older files, which keep the current rate. */
    val salesTaxPercent: Double? = null,
)

@Serializable
internal data class BackupCategory(val id: String, val name: String, val sortOrder: Int, val isBuiltIn: Boolean = false) {
    fun toEntity() = CategoryEntity(id, name, sortOrder, isBuiltIn)

    companion object {
        fun of(e: CategoryEntity) = BackupCategory(e.id, e.name, e.sortOrder, e.isBuiltIn)
    }
}

@Serializable
internal data class BackupAisle(val id: String, val name: String, val sortOrder: Int) {
    fun toEntity() = AisleEntity(id, name, sortOrder)

    companion object {
        fun of(e: AisleEntity) = BackupAisle(e.id, e.name, e.sortOrder)
    }
}

@Serializable
internal data class BackupUnit(
    val id: String,
    val singular: String,
    val plural: String,
    val abbr: String,
    val dimension: Dimension,
    val toBase: Double? = null,
    val baseUnit: String? = null,
    val system: UnitSystem? = null,
    val isBuiltIn: Boolean,
) {
    fun toEntity() = UnitEntity(id, singular, plural, abbr, dimension, toBase, baseUnit, system, isBuiltIn)

    companion object {
        fun of(e: UnitEntity) = BackupUnit(e.id, e.singular, e.plural, e.abbr, e.dimension, e.toBase, e.baseUnit, e.system, e.isBuiltIn)
    }
}

@Serializable
internal data class BackupTag(val id: String, val name: String) {
    fun toEntity() = TagEntity(id, name)

    companion object {
        fun of(e: TagEntity) = BackupTag(e.id, e.name)
    }
}

@Serializable
internal data class BackupIngredient(
    val id: String,
    val name: String,
    val normalizedName: String,
    val defaultAisleId: String? = null,
    val excludeFromShopping: Boolean = false,
    val isStaple: Boolean = false,
) {
    fun toEntity() = IngredientEntity(id, name, normalizedName, defaultAisleId, excludeFromShopping, isStaple)

    companion object {
        fun of(e: IngredientEntity) =
            BackupIngredient(e.id, e.name, e.normalizedName, e.defaultAisleId, e.excludeFromShopping, e.isStaple)
    }
}

@Serializable
internal data class BackupRecipe(
    val id: String,
    val name: String,
    val categoryId: String? = null,
    val prepMinutes: Int? = null,
    val cookMinutes: Int? = null,
    val servings: Int? = null,
    val calories: Int? = null,
    /** JSON array of step strings, as stored. */
    val directionsJson: String = "[]",
    val notes: String = "",
    val sourceUrl: String? = null,
    val isFavorite: Boolean = false,
    val isComplete: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toEntity() = RecipeEntity(
        id, name, categoryId, prepMinutes, cookMinutes, servings, calories, directionsJson, notes, sourceUrl,
        isFavorite, isComplete, createdAt, updatedAt,
    )

    companion object {
        fun of(e: RecipeEntity) = BackupRecipe(
            e.id, e.name, e.categoryId, e.prepMinutes, e.cookMinutes, e.servings, e.calories, e.directionsJson,
            e.notes, e.sourceUrl, e.isFavorite, e.isComplete, e.createdAt, e.updatedAt,
        )
    }
}

@Serializable
internal data class BackupRecipeTag(val recipeId: String, val tagId: String) {
    fun toEntity() = RecipeTagCrossRef(recipeId, tagId)

    companion object {
        fun of(e: RecipeTagCrossRef) = BackupRecipeTag(e.recipeId, e.tagId)
    }
}

@Serializable
internal data class BackupRecipeIngredient(
    val id: String,
    val recipeId: String,
    val sortOrder: Int,
    val quantity: Double? = null,
    val unitId: String? = null,
    val ingredientId: String,
    val prep: String? = null,
) {
    fun toEntity() = RecipeIngredientEntity(id, recipeId, sortOrder, quantity, unitId, ingredientId, prep)

    companion object {
        fun of(e: RecipeIngredientEntity) =
            BackupRecipeIngredient(e.id, e.recipeId, e.sortOrder, e.quantity, e.unitId, e.ingredientId, e.prep)
    }
}

@Serializable
internal data class BackupPlanEntry(
    val id: String,
    val date: String,
    val slot: MealSlot,
    val type: MealEntryType,
    val recipeId: String? = null,
    val text: String? = null,
    val leftoversFromEntryId: String? = null,
    val servingsOverride: Int? = null,
    val createdAt: Long,
    val updatedAt: Long,
) {
    fun toEntity() = MealPlanEntryEntity(
        id, LocalDate.parse(date), slot, type, recipeId, text, leftoversFromEntryId, servingsOverride, createdAt, updatedAt,
    )

    companion object {
        fun of(e: MealPlanEntryEntity) = BackupPlanEntry(
            e.id, e.date.toString(), e.slot, e.type, e.recipeId, e.text, e.leftoversFromEntryId, e.servingsOverride,
            e.createdAt, e.updatedAt,
        )
    }
}

@Serializable
internal data class BackupShoppingList(val id: String, val startDate: String, val endDate: String, val generatedAt: Long) {
    fun toEntity() = ShoppingListEntity(id, LocalDate.parse(startDate), LocalDate.parse(endDate), generatedAt)

    companion object {
        fun of(e: ShoppingListEntity) = BackupShoppingList(e.id, e.startDate.toString(), e.endDate.toString(), e.generatedAt)
    }
}

@Serializable
internal data class BackupShoppingItem(
    val id: String,
    val listId: String,
    val key: String,
    val ingredientId: String? = null,
    val displayName: String,
    val aisleId: String? = null,
    /** JSON array of {"q", "unit"} lines, as stored. */
    val linesJson: String = "[]",
    val hasUnspecifiedAmount: Boolean = false,
    val status: ShoppingStatus,
    val isManual: Boolean = false,
    /** JSON array of recipe ids, as stored. */
    val sourceRecipeIdsJson: String = "[]",
    val createdAt: Long,
    val updatedAt: Long,
    /** Price (since backup schemaVersion 3, M8), stored as in the database. */
    val priceCents: Long? = null,
    val unitPriceCents: Long? = null,
    val priceAmount: Double? = null,
    val priceUnitId: String? = null,
) {
    fun toEntity() = ShoppingItemEntity(
        id, listId, key, ingredientId, displayName, aisleId, linesJson, hasUnspecifiedAmount, status, isManual,
        sourceRecipeIdsJson, createdAt, updatedAt, priceCents, unitPriceCents, priceAmount, priceUnitId,
    )

    companion object {
        fun of(e: ShoppingItemEntity) = BackupShoppingItem(
            e.id, e.listId, e.key, e.ingredientId, e.displayName, e.aisleId, e.linesJson, e.hasUnspecifiedAmount,
            e.status, e.isManual, e.sourceRecipeIdsJson, e.createdAt, e.updatedAt,
            e.priceCents, e.unitPriceCents, e.priceAmount, e.priceUnitId,
        )
    }
}

@Serializable
internal data class BackupLastPrice(
    val key: String,
    val priceCents: Long? = null,
    val unitPriceCents: Long? = null,
    val priceAmount: Double? = null,
    val priceUnitId: String? = null,
    val updatedAt: Long,
) {
    fun toEntity() = LastPriceEntity(key, priceCents, unitPriceCents, priceAmount, priceUnitId, updatedAt)

    companion object {
        fun of(e: LastPriceEntity) = BackupLastPrice(e.key, e.priceCents, e.unitPriceCents, e.priceAmount, e.priceUnitId, e.updatedAt)
    }
}

@Serializable
internal data class BackupPantryItem(
    val id: String,
    val key: String,
    val displayName: String,
    val ingredientId: String? = null,
    val aisleId: String? = null,
    val quantity: Double? = null,
    val unitId: String? = null,
    val alwaysHave: Boolean = false,
    val updatedAt: Long,
) {
    fun toEntity() = PantryItemEntity(id, key, displayName, ingredientId, aisleId, quantity, unitId, alwaysHave, updatedAt)

    companion object {
        fun of(e: PantryItemEntity) = BackupPantryItem(
            e.id, e.key, e.displayName, e.ingredientId, e.aisleId, e.quantity, e.unitId, e.alwaysHave, e.updatedAt,
        )
    }
}
