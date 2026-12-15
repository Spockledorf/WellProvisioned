package com.spockledorf.wellprovisioned.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.spockledorf.wellprovisioned.R
import com.spockledorf.wellprovisioned.ui.plan.PlanScreen
import com.spockledorf.wellprovisioned.ui.recipes.recipesGraph
import com.spockledorf.wellprovisioned.ui.shop.ShopScreen
import com.spockledorf.wellprovisioned.ui.theme.WellProvisionedTheme
import kotlin.reflect.KClass

private enum class TopLevelDestination(
    val route: Any,
    val routeClass: KClass<*>,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    PLAN(PlanRoute, PlanRoute::class, R.string.nav_plan, Icons.Filled.DateRange),
    RECIPES(RecipesGraph, RecipesGraph::class, R.string.nav_recipes, Icons.AutoMirrored.Filled.List),
    SHOP(ShopRoute, ShopRoute::class, R.string.nav_shop, Icons.Filled.ShoppingCart),
}

/** Bottom-navigation shell with the three top-level destinations: Plan, Recipes, Shop. */
@Composable
public fun WellProvisionedAppShell(modifier: Modifier = Modifier) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination
    // The editor gets the whole screen (and room for the keyboard).
    val showBottomBar = currentDestination?.hasRoute(RecipeEditorRoute::class) != true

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
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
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
            startDestination = PlanRoute,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding),
        ) {
            composable<PlanRoute> { PlanScreen() }
            recipesGraph(navController)
            composable<ShopRoute> { ShopScreen() }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun WellProvisionedAppShellPreview() {
    WellProvisionedTheme {
        WellProvisionedAppShell()
    }
}
