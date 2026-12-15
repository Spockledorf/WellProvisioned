package com.spockledorf.wellprovisioned.data.db.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "recipes",
    foreignKeys = [
        ForeignKey(
            entity = CategoryEntity::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("name"), Index("categoryId")],
)
public data class RecipeEntity(
    @PrimaryKey val id: String,
    val name: String,
    val categoryId: String?,
    val prepMinutes: Int?,
    val cookMinutes: Int?,
    val servings: Int?,
    val calories: Int?,
    /** Ordered direction steps as a JSON array of strings. */
    val directionsJson: String,
    val notes: String,
    val sourceUrl: String?,
    val isFavorite: Boolean,
    val isComplete: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

@Entity(
    tableName = "recipe_tags",
    primaryKeys = ["recipeId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
public data class RecipeTagCrossRef(
    val recipeId: String,
    val tagId: String,
)

@Entity(
    tableName = "recipe_ingredients",
    foreignKeys = [
        ForeignKey(
            entity = RecipeEntity::class,
            parentColumns = ["id"],
            childColumns = ["recipeId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = IngredientEntity::class,
            parentColumns = ["id"],
            childColumns = ["ingredientId"],
        ),
        ForeignKey(
            entity = UnitEntity::class,
            parentColumns = ["id"],
            childColumns = ["unitId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("recipeId"), Index("ingredientId"), Index("unitId")],
)
public data class RecipeIngredientEntity(
    @PrimaryKey val id: String,
    val recipeId: String,
    val sortOrder: Int,
    val quantity: Double?,
    val unitId: String?,
    val ingredientId: String,
    val prep: String?,
)
