package com.spockledorf.wellprovisioned.ui.recipes

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.spockledorf.wellprovisioned.ui.navigation.CookModeRoute
import com.spockledorf.wellprovisioned.ui.navigation.ImportRoute
import com.spockledorf.wellprovisioned.ui.navigation.PlanRecipeRoute
import com.spockledorf.wellprovisioned.ui.navigation.PlanRoute
import com.spockledorf.wellprovisioned.ui.navigation.RecipeDetailRoute
import com.spockledorf.wellprovisioned.ui.navigation.RecipeEditorRoute
import com.spockledorf.wellprovisioned.ui.navigation.RecipesGraph
import com.spockledorf.wellprovisioned.ui.navigation.RecipesRoute
import com.spockledorf.wellprovisioned.ui.navigation.navigateToTab

/** The Recipes tab: list, detail and editor. */
public fun NavGraphBuilder.recipesGraph(navController: NavController, onOpenSettings: () -> Unit) {
    navigation<RecipesGraph>(startDestination = RecipesRoute) {
        composable<RecipesRoute> { entry ->
            val viewModel: RecipeListViewModel = hiltViewModel()
            val deleteRequest by entry.savedStateHandle
                .getStateFlow<String?>(RecipeListViewModel.DELETE_REQUEST_KEY, null)
                .collectAsStateWithLifecycle()
            LaunchedEffect(deleteRequest) {
                deleteRequest?.let { id ->
                    entry.savedStateHandle[RecipeListViewModel.DELETE_REQUEST_KEY] = null
                    viewModel.delete(id)
                }
            }
            RecipeListScreen(
                onRecipeClick = { id -> navController.navigate(RecipeDetailRoute(id)) },
                onAddRecipe = { navController.navigate(RecipeEditorRoute()) },
                onOpenSettings = onOpenSettings,
                onImport = { navController.navigate(ImportRoute()) },
                viewModel = viewModel,
            )
        }
        composable<RecipeDetailRoute> {
            RecipeDetailScreen(
                onBack = { navController.navigateUp() },
                onEdit = { id -> navController.navigate(RecipeEditorRoute(recipeId = id)) },
                onDuplicate = { id, copyName ->
                    navController.navigate(RecipeEditorRoute(copyOfId = id, copyName = copyName))
                },
                onDelete = { id -> navController.deleteRecipeFromList(id) },
                onCook = { id -> navController.navigate(CookModeRoute(id)) },
            )
        }
        composable<ImportRoute> {
            ImportRecipeScreen(
                onBack = { navController.navigateUp() },
                // The editor replaces the import screen; Back from it returns to the list.
                onDraftReady = {
                    navController.navigate(RecipeEditorRoute(fromImport = true)) {
                        popUpTo<ImportRoute> { inclusive = true }
                    }
                },
            )
        }
        composable<RecipeEditorRoute> {
            RecipeEditorScreen(
                onClose = { navController.navigateUp() },
                onSaved = { id, wasNew ->
                    if (wasNew) {
                        // Show the new recipe; Back from there returns to where the editor opened.
                        // Without the recipe list below (a copy made from the plan), the page
                        // belongs to the Plan tab, or the Recipes tab would show it with no list.
                        val fromList = runCatching { navController.getBackStackEntry<RecipesRoute>() }.isSuccess
                        navController.navigate(if (fromList) RecipeDetailRoute(id) else PlanRecipeRoute(id)) {
                            popUpTo<RecipeEditorRoute> { inclusive = true }
                        }
                    } else {
                        navController.navigateUp()
                    }
                },
            )
        }
    }
}

/**
 * Returns to the recipe list and has its ViewModel delete the recipe, so the undo snackbar shows
 * there and undo still works after the detail screen is gone.
 */
private fun NavController.deleteRecipeFromList(id: String) {
    val listEntry = runCatching { getBackStackEntry<RecipesRoute>() }.getOrNull()
    if (listEntry != null) {
        popBackStack<RecipesRoute>(inclusive = false)
        listEntry.savedStateHandle[RecipeListViewModel.DELETE_REQUEST_KEY] = id
    } else {
        navigate(RecipesRoute) { popUpTo<RecipesGraph> { inclusive = false } }
        currentBackStackEntry?.savedStateHandle?.set(RecipeListViewModel.DELETE_REQUEST_KEY, id)
    }
}

/** Deletes a recipe opened from the plan: on to the Recipes tab's list, whose snackbar offers undo. */
internal fun NavController.deleteRecipeFromPlan(id: String) {
    popBackStack<PlanRoute>(inclusive = false)
    navigateToTab(RecipesGraph)
    deleteRecipeFromList(id)
}
