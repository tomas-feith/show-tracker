package com.showtracker.app.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.showtracker.app.AppContainer
import com.showtracker.app.ui.detail.DetailScreen
import com.showtracker.app.ui.detail.ShowDetailViewModel
import com.showtracker.app.ui.discover.DiscoverScreen
import com.showtracker.app.ui.discover.DiscoverViewModel
import com.showtracker.app.ui.icons.AutoAwesome
import com.showtracker.app.ui.icons.VideoLibrary
import com.showtracker.app.ui.library.LibraryScreen
import com.showtracker.app.ui.search.SearchScreen
import com.showtracker.app.ui.search.SearchViewModel
import com.showtracker.app.ui.settings.SettingsScreen

private object Routes {
    const val LIBRARY = "library"
    const val SEARCH = "search"
    const val DISCOVER = "discover"
    const val SETTINGS = "settings"
    const val DETAIL = "detail/{showId}"

    fun detail(showId: Int) = "detail/$showId"
}

@Composable
fun ShowTrackerNavHost(
    container: AppContainer,
    navController: NavHostController = rememberNavController(),
) {
    // Scoped to the activity rather than to a screen: the library is shared by every
    // destination, and a per-screen instance would reopen the database subscription on each
    // navigation.
    val libraryViewModel: LibraryViewModel =
        viewModel(factory = LibraryViewModel.factory(container))

    // Also activity-scoped, so the suggestions survive opening a show and coming back.
    // Rebuilding them per visit would mean one TMDB request per followed show every time.
    val discoverViewModel: DiscoverViewModel =
        viewModel(factory = DiscoverViewModel.factory(container))

    // Refresh when the app comes to the foreground, not only on first composition. The
    // periodic worker is best-effort, so this is what actually keeps the library current.
    LifecycleResumeEffect(Unit) {
        libraryViewModel.refreshIfStale()
        onPauseOrDispose { }
    }

    val entry by navController.currentBackStackEntryAsState()
    val library by libraryViewModel.state.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        // The screens draw their own bars and own those insets; this one adds only the tabs.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            val route = entry?.destination?.route
            if (TopLevel.entries.any { it.route == route }) {
                TopLevelBar(
                    current = route,
                    // Until settings have been read there is no telling, and assuming no
                    // key would make the tab pop in a moment after every launch.
                    hasKey = !library.ready || library.apiKey != null,
                    onSelect = navController::openTab,
                )
            }
        },
    ) { padding ->
        Destinations(
            container = container,
            navController = navController,
            libraryViewModel = libraryViewModel,
            discoverViewModel = discoverViewModel,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        )
    }
}

/** The places reachable from anywhere, as the tabs along the bottom. */
private enum class TopLevel(
    val route: String,
    val label: String,
    val icon: ImageVector,
) {
    LIBRARY(Routes.LIBRARY, "Library", Icons.Default.VideoLibrary),
    DISCOVER(Routes.DISCOVER, "Discover", Icons.Default.AutoAwesome),
    SETTINGS(Routes.SETTINGS, "Settings", Icons.Default.Settings),
}

@Composable
private fun TopLevelBar(
    current: String?,
    hasKey: Boolean,
    onSelect: (String) -> Unit,
) {
    NavigationBar {
        TopLevel.entries
            // Everything in Discover is a TMDB call, and an empty screen saying so is
            // worse than not offering the trip.
            .filter { hasKey || it != TopLevel.DISCOVER }
            .forEach { tab ->
                NavigationBarItem(
                    selected = tab.route == current,
                    onClick = { onSelect(tab.route) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(tab.label) },
                )
            }
    }
}

/** Switch tabs without stacking them, so back from any tab goes to the library. */
private fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(Routes.LIBRARY) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun Destinations(
    container: AppContainer,
    navController: NavHostController,
    libraryViewModel: LibraryViewModel,
    discoverViewModel: DiscoverViewModel,
    modifier: Modifier = Modifier,
) {
    NavHost(
        navController = navController,
        startDestination = Routes.LIBRARY,
        modifier = modifier,
    ) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                viewModel = libraryViewModel,
                onOpenShow = { navController.navigate(Routes.detail(it)) },
                onAddShow = { navController.navigate(Routes.SEARCH) },
                onOpenSettings = { navController.openTab(Routes.SETTINGS) },
            )
        }

        composable(Routes.SEARCH) {
            val searchViewModel: SearchViewModel =
                viewModel(factory = SearchViewModel.factory(container))
            SearchScreen(
                searchViewModel = searchViewModel,
                libraryViewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.DISCOVER) {
            DiscoverScreen(
                viewModel = discoverViewModel,
                libraryViewModel = libraryViewModel,
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = libraryViewModel,
                onKeySaved = { navController.popBackStack() },
            )
        }

        composable(
            Routes.DETAIL,
            arguments = listOf(navArgument("showId") { type = NavType.IntType }),
        ) { entry ->
            // Scoped to this entry rather than to the activity, so the suggestions belong
            // to the show on screen: an activity-scoped one would carry the previous
            // show's list into the next one and only replace it once the fetch returned.
            val detailViewModel: ShowDetailViewModel =
                viewModel(factory = ShowDetailViewModel.factory(container))
            DetailScreen(
                showId = entry.arguments?.getInt("showId") ?: return@composable,
                viewModel = libraryViewModel,
                detailViewModel = detailViewModel,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
