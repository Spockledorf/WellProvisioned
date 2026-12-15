package com.spockledorf.wellprovisioned.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/** What is kept at home (schema version 2). One row per ingredient [key]. */
@Entity(
    tableName = "pantry_items",
    foreignKeys = [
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
        ForeignKey(
            entity = UnitEntity::class,
            parentColumns = ["id"],
            childColumns = ["unitId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["key"], unique = true),
        Index("ingredientId"),
        Index("aisleId"),
        Index("unitId"),
    ],
)
public data class PantryItemEntity(
    @PrimaryKey val id: String,
    /** Normalized ingredient name, the same key the shopping list uses. */
    val key: String,
    val displayName: String,
    val ingredientId: String?,
    val aisleId: String?,
    /** Null means "some", amount unknown. */
    val quantity: Double?,
    val unitId: String?,
    val alwaysHave: Boolean,
    val updatedAt: Long,
)
