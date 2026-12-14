package com.showtracker.app.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.showtracker.app.AppContainer
import com.showtracker.app.ui.detail.DetailScreen
import com.showtracker.app.ui.detail.ShowDetailViewModel
import com.showtracker.app.ui.discover.DiscoverScreen
import com.showtracker.app.ui.discover.DiscoverViewModel
import com.showtracker.app.ui.discover.MoviesViewModel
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
    val moviesViewModel: MoviesViewModel =
        viewModel(factory = MoviesViewModel.factory(container))

    // Refresh when the app comes to the foreground, not only on first composition. The
    // periodic worker is best-effort, so this is what actually keeps the library current.
    LifecycleResumeEffect(Unit) {
        libraryViewModel.refreshIfStale()
        onPauseOrDispose { }
    }

    NavHost(navController = navController, startDestination = Routes.LIBRARY) {
        composable(Routes.LIBRARY) {
            LibraryScreen(
                viewModel = libraryViewModel,
                onOpenShow = { navController.navigate(Routes.detail(it)) },
                onAddShow = { navController.navigate(Routes.SEARCH) },
                onDiscover = { navController.navigate(Routes.DISCOVER) },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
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
                moviesViewModel = moviesViewModel,
                libraryViewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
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
