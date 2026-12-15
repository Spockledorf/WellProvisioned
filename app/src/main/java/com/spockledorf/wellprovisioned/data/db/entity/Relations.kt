package com.spockledorf.wellprovisioned.data.db.entity

import androidx.room.Embedded
import androidx.room.Junction
import androidx.room.Relation

public data class RecipeWithTags(
    @Embedded val recipe: RecipeEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(RecipeTagCrossRef::class, parentColumn = "recipeId", entityColumn = "tagId"),
    )
    val tags: List<TagEntity>,
)

public data class RecipeIngredientWithRefs(
    @Embedded val row: RecipeIngredientEntity,
    @Relation(parentColumn = "ingredientId", entityColumn = "id")
    val ingredient: IngredientEntity,
    @Relation(parentColumn = "unitId", entityColumn = "id")
    val unit: UnitEntity?,
)

public data class RecipeWithDetails(
    @Embedded val recipe: RecipeEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(RecipeTagCrossRef::class, parentColumn = "recipeId", entityColumn = "tagId"),
    )
    val tags: List<TagEntity>,
    @Relation(entity = RecipeIngredientEntity::class, parentColumn = "id", entityColumn = "recipeId")
    val ingredients: List<RecipeIngredientWithRefs>,
)
