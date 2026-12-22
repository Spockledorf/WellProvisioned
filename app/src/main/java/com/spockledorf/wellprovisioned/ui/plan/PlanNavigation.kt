package com.spockledorf.wellprovisioned.ui.plan

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import androidx.navigation.toRoute
import com.spockledorf.wellprovisioned.ui.navigation.CookModeRoute
import com.spockledorf.wellprovisioned.ui.navigation.PlanGraph
import com.spockledorf.wellprovisioned.ui.navigation.PlanRecipeRoute
import com.spockledorf.wellprovisioned.ui.navigation.PlanRoute
import com.spockledorf.wellprovisioned.ui.navigation.RecipeEditorRoute
import com.spockledorf.wellprovisioned.ui.navigation.SlotEditorRoute
import com.spockledorf.wellprovisioned.ui.recipes.RecipeDetailScreen
import com.spockledorf.wellprovisioned.ui.recipes.deleteRecipeFromPlan

/** The Plan tab: week view, the editor for one item of a meal, and a planned recipe's page. */
public fun NavGraphBuilder.planGraph(
    navController: NavController,
    onOpenShop: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    navigation<PlanGraph>(startDestination = PlanRoute) {
        composable<PlanRoute> { entry ->
            val viewModel: PlanViewModel = hiltViewModel()
            val removeRequest by entry.savedStateHandle
                .getStateFlow<String?>(PlanViewModel.REMOVE_REQUEST_KEY, null)
                .collectAsStateWithLifecycle()
            LaunchedEffect(removeRequest) {
                removeRequest?.let { id ->
                    entry.savedStateHandle[PlanViewModel.REMOVE_REQUEST_KEY] = null
                    viewModel.removeEntry(id)
                }
            }
            PlanScreen(
                onEditItem = { date, slot, id -> navController.navigate(SlotEditorRoute(date.toEpochDay(), slot.name, id)) },
                onOpenRecipe = { id, servings -> navController.navigate(PlanRecipeRoute(id, servings ?: 0)) },
                onOpenShop = onOpenShop,
                onOpenSettings = onOpenSettings,
                viewModel = viewModel,
            )
        }
        composable<PlanRecipeRoute> { entry ->
            val route = entry.toRoute<PlanRecipeRoute>()
            RecipeDetailScreen(
                onBack = { navController.navigateUp() },
                onEdit = { id -> navController.navigate(RecipeEditorRoute(recipeId = id)) },
                onDuplicate = { id, copyName -> navController.navigate(RecipeEditorRoute(copyOfId = id, copyName = copyName)) },
                onDelete = { id -> navController.deleteRecipeFromPlan(id) },
                onCook = { id -> navController.navigate(CookModeRoute(id, route.servings)) },
            )
        }
        composable<SlotEditorRoute> {
            SlotEditorScreen(
                onClose = { navController.navigateUp() },
                onRemove = { id ->
                    // The plan screen removes it, so its undo snackbar outlives the editor.
                    val planEntry = runCatching { navController.getBackStackEntry<PlanRoute>() }.getOrNull()
                    planEntry?.savedStateHandle?.set(PlanViewModel.REMOVE_REQUEST_KEY, id)
                    navController.navigateUp()
                },
                onCook = { id, servings -> navController.navigate(CookModeRoute(id, servings ?: 0)) },
            )
        }
    }
}
