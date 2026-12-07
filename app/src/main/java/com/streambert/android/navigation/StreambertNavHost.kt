package com.streambert.android.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.streambert.android.R
import com.streambert.android.core.designsystem.LocalStreambertPalette
import com.streambert.android.core.i18n.LocalAppStrings
import com.streambert.android.core.storage.PlaybackSettings
import com.streambert.android.di.AppContainer
import com.streambert.android.feature.detail.DetailScreen
import com.streambert.android.feature.detail.DetailViewModel
import com.streambert.android.feature.downloads.DownloadsScreen
import com.streambert.android.feature.downloads.DownloadsViewModel
import com.streambert.android.feature.home.HomeScreen
import com.streambert.android.feature.home.HomeViewModel
import com.streambert.android.feature.library.LibraryScreen
import com.streambert.android.feature.library.LibraryViewModel
import com.streambert.android.feature.player.PlayerActivity
import com.streambert.android.feature.search.SearchScreen
import com.streambert.android.feature.search.SearchViewModel
import com.streambert.android.feature.settings.SettingsScreen
import com.streambert.android.feature.settings.SettingsViewModel
import com.streambert.android.feature.setup.AppStartDestination
import com.streambert.android.feature.setup.SetupScreen
import com.streambert.android.feature.setup.SetupViewModel

private const val ROUTE_DETAIL = "detail/{mediaType}/{tmdbId}"

enum class MainTab(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
) {
    HOME("home", R.string.tab_home, Icons.Rounded.Home),
    SEARCH("search", R.string.tab_search, Icons.Rounded.Search),
    LIBRARY("library", R.string.tab_library, Icons.Rounded.VideoLibrary),
    DOWNLOADS("downloads", R.string.tab_downloads, Icons.Rounded.Download),
    SETTINGS("settings", R.string.tab_settings, Icons.Rounded.Settings),
}

@Composable
fun StreambertRoot(
    setupViewModel: SetupViewModel,
    appContainer: AppContainer,
) {
    val uiState by setupViewModel.uiState.collectAsStateWithLifecycle()
    val palette = LocalStreambertPalette.current

    when (uiState.startDestination) {
        AppStartDestination.LOADING -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(palette.background),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = palette.accent)
            }
        }

        AppStartDestination.SETUP -> {
            SetupScreen(
                uiState = uiState,
                onTokenChanged = setupViewModel::onTokenChanged,
                onSubmit = setupViewModel::submitToken,
                onSkip = setupViewModel::skipSetup,
            )
        }

        AppStartDestination.MAIN -> {
            MainShellScaffold(
                appContainer = appContainer,
                onAppResetCompleted = setupViewModel::resetToSetup,
            )
        }
    }
}

@Composable
private fun MainShellScaffold(
    appContainer: AppContainer,
    onAppResetCompleted: () -> Unit,
) {
    val palette = LocalStreambertPalette.current
    val strings = LocalAppStrings.current
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination
    val showBottomBar = currentDestination?.route?.startsWith("detail/") != true
    val playbackSettings by appContainer.userPreferencesRepository.playbackSettings
        .collectAsStateWithLifecycle(initialValue = PlaybackSettings())

    Scaffold(
        containerColor = palette.background,
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    containerColor = palette.surface,
                    contentColor = palette.text,
                ) {
                    MainTab.entries.forEach { tab ->
                        val selected = currentDestination?.hierarchy?.any {
                            it.route == tab.route
                        } == true
                        val label = when (tab) {
                            MainTab.HOME -> strings.tabHome
                            MainTab.SEARCH -> strings.tabSearch
                            MainTab.LIBRARY -> strings.tabLibrary
                            MainTab.DOWNLOADS -> strings.tabDownloads
                            MainTab.SETTINGS -> strings.tabSettings
                        }
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = label,
                                )
                            },
                            label = { Text(text = label, maxLines = 1) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = palette.accent,
                                selectedTextColor = palette.accent,
                                indicatorColor = palette.accentDim,
                                unselectedIconColor = palette.text3,
                                unselectedTextColor = palette.text3,
                            ),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = MainTab.HOME.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(MainTab.HOME.route) {
                val context = LocalContext.current
                val homeVm: HomeViewModel = viewModel(factory = appContainer.homeViewModelFactory)
                HomeScreen(
                    viewModel = homeVm,
                    onSelectMedia = { mediaType, tmdbId ->
                        navController.navigate("detail/$mediaType/$tmdbId")
                    },
                    onResumeMedia = { args ->
                        context.startActivity(PlayerActivity.createIntent(context, args))
                    },
                )
            }

            composable(MainTab.SEARCH.route) {
                val searchVm: SearchViewModel = viewModel(factory = appContainer.searchViewModelFactory)
                SearchScreen(
                    viewModel = searchVm,
                    onSelectMedia = { mediaType, tmdbId ->
                        navController.navigate("detail/$mediaType/$tmdbId")
                    },
                )
            }

            composable(MainTab.LIBRARY.route) {
                val context = LocalContext.current
                val libraryVm: LibraryViewModel = viewModel(factory = appContainer.libraryViewModelFactory)
                LibraryScreen(
                    viewModel = libraryVm,
                    onSelectMedia = { mediaType, tmdbId ->
                        navController.navigate("detail/$mediaType/$tmdbId")
                    },
                    onResumeMedia = { args ->
                        context.startActivity(PlayerActivity.createIntent(context, args))
                    },
                )
            }

            composable(MainTab.DOWNLOADS.route) {
                val context = LocalContext.current
                val downloadsVm: DownloadsViewModel = viewModel(factory = appContainer.downloadsViewModelFactory)
                DownloadsScreen(
                    viewModel = downloadsVm,
                    onPlayOffline = { args ->
                        context.startActivity(PlayerActivity.createIntent(context, args))
                    },
                )
            }

            composable(MainTab.SETTINGS.route) {
                val settingsVm: SettingsViewModel = viewModel(factory = appContainer.settingsViewModelFactory)
                SettingsScreen(
                    viewModel = settingsVm,
                    onAppResetCompleted = onAppResetCompleted,
                )
            }

            composable(
                route = ROUTE_DETAIL,
                arguments = listOf(
                    navArgument("mediaType") { type = NavType.StringType },
                    navArgument("tmdbId") { type = NavType.IntType },
                ),
            ) { backStackEntry ->
                val context = LocalContext.current
                val mediaType = backStackEntry.arguments?.getString("mediaType") ?: "movie"
                val tmdbId = backStackEntry.arguments?.getInt("tmdbId") ?: 0
                val detailVm: DetailViewModel = viewModel(
                    viewModelStoreOwner = backStackEntry,
                    key = "${mediaType}_$tmdbId",
                    factory = appContainer.detailViewModelFactory(mediaType, tmdbId),
                )
                DetailScreen(
                    viewModel = detailVm,
                    onBack = { navController.popBackStack() },
                    onSelectMedia = { nextType, nextId ->
                        navController.navigate("detail/$nextType/$nextId")
                    },
                    onPlayMedia = { args ->
                        context.startActivity(PlayerActivity.createIntent(context, args))
                    },
                    preferredInvidiousBase = playbackSettings.invidiousBaseUrl,
                    adBlockRegistry = appContainer.adBlockRegistry,
                )
            }
        }
    }
}
