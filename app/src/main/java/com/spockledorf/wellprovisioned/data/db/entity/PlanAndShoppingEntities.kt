package com.spockledorf.wellprovisioned.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.spockledorf.wellprovisioned.domain.model.MealEntryType
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.domain.model.ShoppingStatus
import java.time.LocalDate

/** One item of a meal; a meal (date, slot) holds any number since database version 4 (M12), in [position] order. */
@Entity(
    tableName = "meal_plan_entries",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = MealPlanEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["leftoversFromEntryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["date", "slot"]),
        Index("recipeId"),
        Index("leftoversFromEntryId"),
    ],
)
public data class MealPlanEntryEntity(
    @PrimaryKey val id: String,
    val date: LocalDate,
    val slot: MealSlot,
    val type: MealEntryType,
    val recipeId: String?,
    val text: String?,
    val leftoversFromEntryId: String?,
    val servingsOverride: Int?,
    val createdAt: Long,
    val updatedAt: Long,
    /** Order within the meal, from 0. */
    @ColumnInfo(defaultValue = "0") val position: Int = 0,
)

@Entity(tableName = "shopping_lists", indices = [Index("generatedAt")])
public data class ShoppingListEntity(
    @PrimaryKey val id: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val generatedAt: Long,
)

@Entity(
    tableName = "shopping_items",
    foreignKeys = [
        ForeignKey(
            entity = ShoppingListEntity::class,
            parentColumns = ["id"],
            childColumns = ["listId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IngredientEntity::class,
            parentColumns = ["id"],
            childColumns = ["ingredientId"],
            onDelete = ForeignKey.SET_NULL,
        ),
        ForeignKey(
            entity = AisleEntity::class,
            parentColumns = ["id"],
            childColumns = ["aisleId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["listId", "key"], unique = true),
        Index("ingredientId"),
        Index("aisleId"),
    ],
)
public data class ShoppingItemEntity(
    @PrimaryKey val id: String,
    val listId: String,
    /** Normalized ingredient name, or `manual:<uuid>`; stable across regeneration. */
    val key: String,
    val ingredientId: String?,
    val displayName: String,
    val aisleId: String?,
    /** Quantity lines as JSON: `[{"q":1.5,"unit":"tsp"}]`. */
    val linesJson: String,
    val hasUnspecifiedAmount: Boolean,
    val status: ShoppingStatus,
    val isManual: Boolean,
    val sourceRecipeIdsJson: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Price (schema version 3, M8): see [LastPriceEntity] for how the four columns are used. */
    val priceCents: Long? = null,
    val unitPriceCents: Long? = null,
    val priceAmount: Double? = null,
    val priceUnitId: String? = null,
)
