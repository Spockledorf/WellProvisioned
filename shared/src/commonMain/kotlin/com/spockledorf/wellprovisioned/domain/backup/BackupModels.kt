package com.spockledorf.wellprovisioned.domain.backup

import com.spockledorf.wellprovisioned.domain.model.Dimension
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import com.spockledorf.wellprovisioned.domain.model.UnitSystem
import kotlinx.serialization.Serializable

/**
 * The backup file (DATA_MODEL.md "Backup format"): every table plus settings. Field names are the
 * file format; change them only with a new [schemaVersion] and a reader for the old one. Dates
 * are ISO strings ("2026-12-14").
 */
@Serializable
public data class BackupFile(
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
public data class BackupSettings(
    val weekStart: String,
    val visibleSlots: List<MealSlot>,
    val unitPreference: String,
    val themeMode: String,
    /** Since backup schemaVersion 3 (M8); absent in older files, which keep the current rate. */
    val salesTaxPercent: Double? = null,
)

@Serializable
public data class BackupCategory(val id: String, val name: String, val sortOrder: Int, val isBuiltIn: Boolean = false) {
    public companion object
}

@Serializable
public data class BackupAisle(val id: String, val name: String, val sortOrder: Int) {
    public companion object
}

@Serializable
public data class BackupUnit(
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
    public companion object
}

@Serializable
public data class BackupTag(val id: String, val name: String) {
    public companion object
}

@Serializable
public data class BackupIngredient(
    val id: String,
    val name: String,
    val normalizedName: String,
    val defaultAisleId: String? = null,
    val excludeFromShopping: Boolean = false,
    val isStaple: Boolean = false,
) {
    public companion object
}

@Serializable
public data class BackupRecipe(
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
    public companion object
}

@Serializable
public data class BackupRecipeTag(val recipeId: String, val tagId: String) {
    public companion object
}

@Serializable
public data class BackupRecipeIngredient(
    val id: String,
    val recipeId: String,
    val sortOrder: Int,
    val quantity: Double? = null,
    val unitId: String? = null,
    val ingredientId: String,
    val prep: String? = null,
) {
    public companion object
}

@Serializable
public data class BackupPlanEntry(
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
    /** Order within the meal (since backup schemaVersion 4, M12); absent in older files, where each meal had one item. */
    val position: Int = 0,
) {
    public companion object
}

@Serializable
public data class BackupShoppingList(val id: String, val startDate: String, val endDate: String, val generatedAt: Long) {
    public companion object
}

@Serializable
public data class BackupShoppingItem(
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
    public companion object
}

@Serializable
public data class BackupLastPrice(
    val key: String,
    val priceCents: Long? = null,
    val unitPriceCents: Long? = null,
    val priceAmount: Double? = null,
    val priceUnitId: String? = null,
    val updatedAt: Long,
) {
    public companion object
}

@Serializable
public data class BackupPantryItem(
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
    public companion object
}
