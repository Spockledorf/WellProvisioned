package com.spockledorf.wellprovisioned.domain.model

public data class Category(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val isBuiltIn: Boolean,
)

/** A store section. The shopping list is grouped and ordered by aisle. */
public data class Aisle(
    val id: String,
    val name: String,
    val sortOrder: Int,
)

/** An entry in the shared ingredient catalog. [normalizedName] is the identity key. */
public data class Ingredient(
    val id: String,
    val name: String,
    val normalizedName: String,
    val defaultAisleId: String? = null,
    val excludeFromShopping: Boolean = false,
    val isStaple: Boolean = false,
)
