package com.spockledorf.wellprovisioned.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.pantry.PantryScreen
import com.spockledorf.wellprovisioned.ui.plan.planGraph
import com.spockledorf.wellprovisioned.ui.recipes.CookModeScreen
import com.spockledorf.wellprovisioned.ui.recipes.recipesGraph
import com.spockledorf.wellprovisioned.ui.settings.SettingsScreen
import com.spockledorf.wellprovisioned.ui.settings.SyncScreen
import com.spockledorf.wellprovisioned.ui.shop.ShopScreen
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import kotlin.reflect.KClass

private enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    PLAN(PlanGraph, PlanGraph::class, R.string.nav_plan, Icons.Filled.DateRange),
    RECIPES(RecipesGraph, RecipesGraph::class, R.string.nav_recipes, Icons.AutoMirrored.Filled.List),
    PANTRY(PantryRoute, PantryRoute::class, R.string.nav_pantry, Icons.Filled.Home),
    SHOP(ShopRoute, ShopRoute::class, R.string.nav_shop, Icons.Filled.ShoppingCart),
}

/** Bottom-navigation shell with the four top-level destinations: Plan, Recipes, Pantry, Shop. */
@Composable
public fun WellProvisionedAppShell(modifier: Modifier = Modifier, sharedText: String? = null) {
    val navController = rememberNavController()
    LaunchedEffect(sharedText) {
        if (sharedText != null) navController.navigate(ImportRoute(sharedText.take(MAX_SHARED_CHARS)))
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // Editors get the whole screen (and room for the keyboard).
    val showBottomBar = currentDestination?.let {
        it.hasRoute(RecipeEditorRoute::class) || it.hasRoute(SlotEditorRoute::class) || it.hasRoute(SettingsRoute::class) ||
            it.hasRoute(CookModeRoute::class) || it.hasRoute(SyncRoute::class)
    } != true

    Scaffold(
        modifier = modifier,
        bottomBar = {
            if (showBottomBar) NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    val label = stringResource(destination.labelRes)
                    NavigationBarItem(
                        selected = currentDestination?.hierarchy?.any {
                            it.hasRoute(destination.routeClass)
                        } == true,
                        onClick = { navController.navigateToTab(destination.route) },
                        // The label already names the item for TalkBack.
                        icon = { Icon(destination.icon, contentDescription = null) },
                        label = { Text(label) },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = PlanGraph,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            val openSettings = { navController.navigate(SettingsRoute) { launchSingleTop = true } }
            planGraph(navController, onOpenShop = { navController.navigateToTab(ShopRoute) }, onOpenSettings = openSettings)
            recipesGraph(navController, onOpenSettings = openSettings)
            composable<PantryRoute> { PantryScreen(onOpenSettings = openSettings) }
            composable<ShopRoute> { ShopScreen(onOpenSettings = openSettings) }
            composable<SettingsRoute> {
                SettingsScreen(
                    onBack = { navController.navigateUp() },
                    onOpenSync = { navController.navigate(SyncRoute) { launchSingleTop = true } },
                )
            }
            composable<SyncRoute> { SyncScreen(onBack = { navController.navigateUp() }) }
            composable<CookModeRoute> { CookModeScreen(onClose = { navController.navigateUp() }) }
        }
    }
}

/** Switches tabs the way the bottom bar does: one copy of each tab, each keeping its state. */
internal fun NavController.navigateToTab(route: Any) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Preview(showBackground = true)
@Composable
private fun WellProvisionedAppShellPreview() {
    WellProvisionedTheme {
        WellProvisionedAppShell()
    }
}

/** Shared text is kept to a sane size; a recipe is far shorter. */
private const val MAX_SHARED_CHARS = 20_000
