package com.spockledorf.wellprovisioned.ui.plan

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.compose.navigation
import com.spockledorf.wellprovisioned.domain.model.MealSlot
import com.spockledorf.wellprovisioned.ui.navigation.CookModeRoute
import com.spockledorf.wellprovisioned.ui.navigation.PlanGraph
import com.spockledorf.wellprovisioned.ui.navigation.PlanRoute
import com.spockledorf.wellprovisioned.ui.navigation.SlotEditorRoute
import java.time.LocalDate

/** The Plan tab: week view and slot editor. */
public fun NavGraphBuilder.planGraph(
    navController: NavController,
    onOpenShop: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    navigation<PlanGraph>(startDestination = PlanRoute) {
        composable<PlanRoute> { entry ->
            val viewModel: PlanViewModel = hiltViewModel()
            val clearRequest by entry.savedStateHandle
                .getStateFlow<String?>(PlanViewModel.CLEAR_REQUEST_KEY, null)
                .collectAsStateWithLifecycle()
            LaunchedEffect(clearRequest) {
                clearRequest?.let { request ->
                    entry.savedStateHandle[PlanViewModel.CLEAR_REQUEST_KEY] = null
                    val (day, slot) = request.split(':')
                    viewModel.clearSlot(LocalDate.ofEpochDay(day.toLong()), MealSlot.valueOf(slot))
                }
            }
            PlanScreen(
                onEditSlot = { date, slot -> navController.navigate(SlotEditorRoute(date.toEpochDay(), slot.name)) },
                onOpenShop = onOpenShop,
                onOpenSettings = onOpenSettings,
                viewModel = viewModel,
            )
        }
        composable<SlotEditorRoute> {
            SlotEditorScreen(
                onClose = { navController.navigateUp() },
                onClear = { date, slot ->
                    // The plan screen clears it, so its undo snackbar outlives the editor.
                    val planEntry = runCatching { navController.getBackStackEntry<PlanRoute>() }.getOrNull()
                    planEntry?.savedStateHandle?.set(PlanViewModel.CLEAR_REQUEST_KEY, "${date.toEpochDay()}:${slot.name}")
                    navController.navigateUp()
                },
                onCook = { id, servings -> navController.navigate(CookModeRoute(id, servings ?: 0)) },
            )
        }
    }
}
