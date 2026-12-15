package com.spockledorf.wellprovisioned.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe routes for Navigation Compose. */
@Serializable
public data object PlanRoute

/** The Recipes tab: list, detail and editor. */
@Serializable
public data object RecipesGraph

@Serializable
public data object RecipesRoute

@Serializable
public data class RecipeDetailRoute(val recipeId: String)

/**
 * The editor: a new recipe (no arguments), an existing one ([recipeId]), or a copy of one
 * ([copyOfId], saved as a new recipe named [copyName]).
 */
@Serializable
public data class RecipeEditorRoute(
    val recipeId: String? = null,
    val copyOfId: String? = null,
    val copyName: String? = null,
)

@Serializable
public data object ShopRoute
