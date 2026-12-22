package com.spockledorf.wellprovisioned.ui.navigation

import kotlinx.serialization.Serializable

/** Type-safe routes for Navigation Compose. */

/** The Plan tab: week view and slot editor. */
@Serializable
public data object PlanGraph

@Serializable
public data object PlanRoute

/**
 * Edits one item of a meal ([entryId]), or adds a new one to the meal when it is null (M12).
 * [epochDay] is the date as LocalDate.toEpochDay(), [slot] a MealSlot name.
 */
@Serializable
public data class SlotEditorRoute(val epochDay: Long, val slot: String, val entryId: String? = null)

/**
 * A recipe's page opened from the plan (M12). It belongs to the Plan tab, so Back returns to the
 * plan and the Recipes tab keeps its own list. [servings] is what is planned, for cook mode; 0
 * means the recipe's own. The page reads [recipeId] as [RecipeDetailRoute]'s.
 */
@Serializable
public data class PlanRecipeRoute(val recipeId: String, val servings: Int = 0)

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
    /** Opens the draft that "Import recipe" made (M9). */
    val fromImport: Boolean = false,
)

/** Import a recipe from pasted text or a link (M9); [text] is what was shared to the app. */
@Serializable
public data class ImportRoute(val text: String = "")

/** Cook mode (M9) for a recipe; [servings] 0 means the recipe's own. */
@Serializable
public data class CookModeRoute(val recipeId: String, val servings: Int = 0)

@Serializable
public data object PantryRoute

@Serializable
public data object ShopRoute

/** Settings, opened from the tabs' menus; not a tab itself. */
@Serializable
public data object SettingsRoute

/** Sync (M10), opened from Settings. */
@Serializable
public data object SyncRoute
