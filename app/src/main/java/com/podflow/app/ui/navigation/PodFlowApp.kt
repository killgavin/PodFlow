package com.podflow.app.ui.navigation

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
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
import com.podflow.app.R
import com.podflow.app.di.AppContainer
import com.podflow.app.ui.components.MiniPlayer
import com.podflow.app.ui.screens.AddFeedScreen
import com.podflow.app.ui.screens.DownloadsScreen
import com.podflow.app.ui.screens.LibraryScreen
import com.podflow.app.ui.screens.PlayerScreen
import com.podflow.app.ui.screens.PodcastDetailScreen
import com.podflow.app.ui.screens.SettingsScreen
import com.podflow.app.viewmodel.AddFeedViewModel
import com.podflow.app.viewmodel.DownloadsViewModel
import com.podflow.app.viewmodel.LibraryViewModel
import com.podflow.app.viewmodel.PlayerViewModel
import com.podflow.app.viewmodel.PodFlowViewModelFactory
import com.podflow.app.viewmodel.PodcastDetailViewModel
import com.podflow.app.viewmodel.SettingsViewModel

object Routes {
    const val LIBRARY = "library"
    const val ADD_FEED = "add_feed"
    const val PODCAST_ARG = "podcastId"
    const val PODCAST = "podcast/{$PODCAST_ARG}"
    const val PLAYER = "player"
    const val DOWNLOADS = "downloads"
    const val SETTINGS = "settings"

    fun podcast(podcastId: String): String = "podcast/${Uri.encode(podcastId)}"

    val topLevel = setOf(LIBRARY, DOWNLOADS, SETTINGS)
}

@Composable
fun PodFlowApp(container: AppContainer) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val playback by container.playbackConnection.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        container.playbackConnection.connect()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (currentRoute in Routes.topLevel) {
                Column {
                    if (playback.episodeId != null) {
                        MiniPlayer(
                            state = playback,
                            onClick = { navController.navigate(Routes.PLAYER) { launchSingleTop = true } },
                            onTogglePlayPause = { container.playbackConnection.togglePlayPause() },
                        )
                    }
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == Routes.LIBRARY,
                            onClick = { navController.navigateTopLevel(Routes.LIBRARY) },
                            icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_library)) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.DOWNLOADS,
                            onClick = { navController.navigateTopLevel(Routes.DOWNLOADS) },
                            icon = { Icon(Icons.Default.Download, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_downloads)) },
                        )
                        NavigationBarItem(
                            selected = currentRoute == Routes.SETTINGS,
                            onClick = { navController.navigateTopLevel(Routes.SETTINGS) },
                            icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                            label = { Text(stringResource(R.string.nav_settings)) },
                        )
                    }
                }
            }
        },
        floatingActionButton = {
            if (currentRoute == Routes.LIBRARY) {
                FloatingActionButton(onClick = { navController.navigate(Routes.ADD_FEED) { launchSingleTop = true } }) {
                    Icon(Icons.Default.Add, contentDescription = stringResource(R.string.action_add_feed))
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.LIBRARY,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(Routes.LIBRARY) {
                val vm: LibraryViewModel = viewModel(factory = PodFlowViewModelFactory(container))
                LibraryScreen(
                    viewModel = vm,
                    snackbarHostState = snackbarHostState,
                    onAddFeed = { navController.navigate(Routes.ADD_FEED) { launchSingleTop = true } },
                    onOpenPodcast = { navController.navigate(Routes.podcast(it)) },
                    onOpenSettings = { navController.navigateTopLevel(Routes.SETTINGS) },
                )
            }

            composable(Routes.ADD_FEED) {
                val vm: AddFeedViewModel = viewModel(factory = PodFlowViewModelFactory(container))
                AddFeedScreen(
                    viewModel = vm,
                    onBack = { navController.popBackStack() },
                    onOpenPodcast = { podcastId ->
                        navController.navigate(Routes.podcast(podcastId)) {
                            popUpTo(Routes.ADD_FEED) { inclusive = true }
                        }
                    },
                )
            }

            composable(
                route = Routes.PODCAST,
                arguments = listOf(navArgument(Routes.PODCAST_ARG) { type = NavType.StringType }),
            ) { entry ->
                val podcastId = entry.arguments?.getString(Routes.PODCAST_ARG).orEmpty()
                val vm: PodcastDetailViewModel = viewModel(
                    key = "detail-$podcastId",
                    factory = PodFlowViewModelFactory(container, podcastId),
                )
                PodcastDetailScreen(
                    viewModel = vm,
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.PLAYER) {
                val vm: PlayerViewModel = viewModel(factory = PodFlowViewModelFactory(container))
                PlayerScreen(
                    viewModel = vm,
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.DOWNLOADS) {
                val vm: DownloadsViewModel = viewModel(factory = PodFlowViewModelFactory(container))
                DownloadsScreen(viewModel = vm, snackbarHostState = snackbarHostState)
            }

            composable(Routes.SETTINGS) {
                val vm: SettingsViewModel = viewModel(factory = PodFlowViewModelFactory(container))
                SettingsScreen(viewModel = vm)
            }
        }
    }
}

private fun NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
