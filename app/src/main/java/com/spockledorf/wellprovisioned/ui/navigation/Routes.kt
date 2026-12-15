package com.spockledorf.wellprovisioned.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe routes for Navigation Compose. Nested routes are added with their screens. */
@Serializable
public data object PlanRoute

@Serializable
public data object RecipesRoute

@Serializable
public data object ShopRoute
