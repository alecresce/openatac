package it.atacmerda.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AltRoute
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import it.atacmerda.app.ui.theme.motionTween
import it.atacmerda.app.data.Place
import it.atacmerda.app.ui.screens.HomeScreen
import it.atacmerda.app.ui.screens.LineDetailScreen
import it.atacmerda.app.ui.screens.LinesScreen
import it.atacmerda.app.ui.screens.NavigationScreen
import it.atacmerda.app.ui.screens.PlannerScreen
import it.atacmerda.app.ui.screens.SavedScreen
import it.atacmerda.app.ui.screens.SearchScreen
import it.atacmerda.app.ui.screens.SettingsScreen
import it.atacmerda.app.ui.screens.StopDetailScreen

object Routes {
    const val HOME = "home"
    const val LINES = "lines"
    const val PLANNER = "planner"
    const val SAVED = "saved"
    const val SEARCH = "search"
    const val NAVIGATION = "navigation"
    const val SETTINGS = "settings"
    const val STOP_PATTERN = "stop/{stopId}"
    const val LINE_PATTERN = "line/{lineId}"
    fun stop(stopId: String): String = "stop/$stopId"
    fun line(lineId: String): String = "line/$lineId"
}

private enum class BottomTab(val route: String, val label: String, val icon: ImageVector) {
    NEARBY(Routes.HOME, "Vicino", Icons.Rounded.NearMe),
    LINES(Routes.LINES, "Linee", Icons.Rounded.DirectionsBus),
    PLANNER(Routes.PLANNER, "Pianifica", Icons.Rounded.AltRoute),
    SAVED(Routes.SAVED, "Salvati", Icons.Rounded.Star),
}

@Composable
fun AtacMerdaRoot(vm: TransitViewModel = viewModel()) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = BottomTab.entries.any { it.route == currentRoute }
    val favoritesCount by vm.favoritesCount.collectAsStateWithLifecycle()
    val dataState by vm.dataState.collectAsStateWithLifecycle()
    val activity = androidx.compose.ui.platform.LocalContext.current as? androidx.activity.ComponentActivity
    LaunchedEffect(Unit) {
        if (activity?.intent?.getBooleanExtra("open_settings", false) == true) {
            activity.intent.removeExtra("open_settings")
            if (currentRoute != Routes.SETTINGS) navController.navigate(Routes.SETTINGS)
        }
    }

    if (dataState.version == 0) {
        DataLoadingScreen(
            loading = dataState.loading,
            error = dataState.error,
            onRetry = { vm.retryLoadData() },
        )
        return
    }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            AnimatedVisibility(
                visible = showBottomBar,
                enter = slideInVertically(motionTween(240)) { it } + fadeIn(motionTween(200)),
                exit = slideOutVertically(motionTween(180)) { it } + fadeOut(motionTween(140)),
            ) {
                BottomBar(
                    currentRoute = currentRoute,
                    favoritesCount = favoritesCount,
                    onSelect = { route -> navController.navigateTopLevel(route) },
                )
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = padding.calculateBottomPadding()),
            enterTransition = {
                slideInHorizontally(motionTween(260)) { it / 5 } + fadeIn(motionTween(220))
            },
            exitTransition = {
                slideOutHorizontally(motionTween(220)) { -it / 10 } + fadeOut(motionTween(160))
            },
            popEnterTransition = {
                slideInHorizontally(motionTween(240)) { -it / 5 } + fadeIn(motionTween(200))
            },
            popExitTransition = {
                slideOutHorizontally(motionTween(220)) { it / 5 } + fadeOut(motionTween(150))
            },
        ) {
            composable(Routes.HOME) {
                HomeScreen(
                    vm = vm,
                    onStopClick = { navController.navigate(Routes.stop(it)) },
                    onSearch = { navController.navigate(Routes.SEARCH) },
                    onSettings = { navController.navigate(Routes.SETTINGS) },
                )
            }
            composable(Routes.LINES) {
                LinesScreen(
                    vm = vm,
                    onLineClick = { navController.navigate(Routes.line(it)) },
                    onSearch = { navController.navigate(Routes.SEARCH) },
                )
            }
            composable(Routes.PLANNER) {
                PlannerScreen(
                    vm = vm,
                    onNavigateToNavigation = { navController.navigate(Routes.NAVIGATION) },
                )
            }
            composable(Routes.SAVED) {
                SavedScreen(
                    vm = vm,
                    onStopClick = { navController.navigate(Routes.stop(it)) },
                    onLineClick = { navController.navigate(Routes.line(it)) },
                    onRouteClick = { route ->
                        vm.planSavedRoute(route)
                        navController.navigateTopLevel(Routes.PLANNER)
                    },
                    onSearch = { navController.navigate(Routes.SEARCH) },
                )
            }
            composable(Routes.SEARCH) {
                SearchScreen(
                    vm = vm,
                    onBack = { navController.popBackStack() },
                    onStopClick = { navController.navigate(Routes.stop(it)) },
                    onLineClick = { navController.navigate(Routes.line(it)) },
                    onLandmarkClick = { place: Place ->
                        vm.setDestination(place)
                        navController.navigateTopLevel(Routes.PLANNER)
                    },
                )
            }
            composable(
                route = Routes.STOP_PATTERN,
                arguments = listOf(navArgument("stopId") { type = NavType.StringType }),
            ) { entry ->
                StopDetailScreen(
                    vm = vm,
                    stopId = entry.arguments?.getString("stopId").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onLineClick = { navController.navigate(Routes.line(it)) },
                )
            }
            composable(
                route = Routes.LINE_PATTERN,
                arguments = listOf(navArgument("lineId") { type = NavType.StringType }),
            ) { entry ->
                LineDetailScreen(
                    vm = vm,
                    lineId = entry.arguments?.getString("lineId").orEmpty(),
                    onBack = { navController.popBackStack() },
                    onStopClick = { navController.navigate(Routes.stop(it)) },
                )
            }
            composable(Routes.NAVIGATION) {
                NavigationScreen(
                    vm = vm,
                    onExit = { navController.popBackStack() },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    vm = vm,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}

@Composable
private fun BottomBar(
    currentRoute: String?,
    favoritesCount: Int,
    onSelect: (String) -> Unit,
) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
    ) {
        BottomTab.entries.forEach { tab ->
            val selected = currentRoute == tab.route
            NavigationBarItem(
                selected = selected,
                onClick = { if (!selected) onSelect(tab.route) },
                icon = {
                    if (tab == BottomTab.SAVED && favoritesCount > 0) {
                        BadgedBox(badge = { Badge { Text(favoritesCount.toString()) } }) {
                            Icon(tab.icon, contentDescription = tab.label)
                        }
                    } else {
                        Icon(tab.icon, contentDescription = tab.label)
                    }
                },
                label = { Text(tab.label) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            )
        }
    }
}

private fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}


@Composable
private fun DataLoadingScreen(
    loading: Boolean,
    error: String?,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text = "ATAC merda",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
            )
            if (loading || error == null) {
                CircularProgressIndicator()
                Text(
                    text = "Caricamento dei dati GTFS…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
                Button(onClick = onRetry) {
                    Text("Riprova")
                }
            }
        }
    }
}
