package app.openpulse.ui.navigation.graph

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import app.openpulse.Platform
import app.openpulse.getPlatform
import app.openpulse.ui.component.DesktopTopBarPage
import app.openpulse.ui.navigation.destination.home.AnalyticsDestination
import app.openpulse.ui.navigation.destination.home.HomeDestination
import app.openpulse.ui.navigation.destination.home.MusicDestination
import app.openpulse.ui.navigation.destination.home.WrappedDestination
import app.openpulse.ui.theme.ForceDarkContent
import app.openpulse.ui.navigation.destination.library.LibraryDestination
import app.openpulse.ui.navigation.destination.library.MixForYouDestination
import app.openpulse.ui.navigation.destination.player.FullscreenDestination
import app.openpulse.ui.navigation.destination.search.SearchDestination
import app.openpulse.ui.navigation.destination.videos.VideoChannelDestination
import app.openpulse.ui.navigation.destination.videos.VideosDestination
import app.openpulse.ui.screen.videos.VideoChannelScreen
import app.openpulse.ui.screen.videos.VideosScreen
import androidx.navigation.toRoute
import app.openpulse.ui.screen.home.HomeScreen
import app.openpulse.ui.screen.home.analytics.AnalyticsScreen
import app.openpulse.ui.screen.home.wrapped.WrappedScreen
import app.openpulse.ui.screen.library.LibraryScreen
import app.openpulse.ui.screen.library.MixForYouScreen
import app.openpulse.ui.screen.other.SearchScreen
import app.openpulse.ui.screen.player.FullscreenPlayer

internal inline fun <reified T : Any> NavGraphBuilder.screen(
    crossinline content: @Composable (NavBackStackEntry) -> Unit,
) {
    composable<T> { entry ->
        if (getPlatform() == Platform.Android) {
            // Predictive back scales the destination. Its background must move with it.
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                content(entry)
            }
        } else {
            DesktopTopBarPage(T::class) { content(entry) }
        }
    }
}

@Composable
@ExperimentalMaterial3Api
@ExperimentalFoundationApi
fun AppNavigationGraph(
    innerPadding: PaddingValues,
    navController: NavHostController,
    startDestination: Any = HomeDestination,
    hideNavBar: () -> Unit = { },
    showNavBar: (shouldShowNowPlayingSheet: Boolean) -> Unit = { },
    showNowPlayingSheet: () -> Unit = {},
    onScrolling: (onTop: Boolean) -> Unit = {},
) {
    NavHost(
        navController,
        startDestination = startDestination,
        enterTransition = {
            fadeIn() + slideInHorizontally { -it }
        },
        exitTransition = {
            fadeOut() + slideOutHorizontally { it }
        },
        popEnterTransition = {
            fadeIn() + slideInHorizontally { -it }
        },
        popExitTransition = {
            fadeOut() + slideOutHorizontally { it }
        },
    ) {
        // Bottom bar destinations
        screen<HomeDestination> {
            HomeScreen(
                onScrolling = onScrolling,
                navController = navController,
                // Desktop's "Start" mixes in videos; the music home alone is MusicDestination.
                withVideos = getPlatform() == Platform.Desktop,
            )
        }
        screen<MusicDestination> {
            HomeScreen(
                onScrolling = onScrolling,
                navController = navController,
            )
        }
        screen<SearchDestination> {
            SearchScreen(
                navController = navController,
            )
        }
        screen<VideosDestination> {
            VideosScreen(
                innerPadding = innerPadding,
                navController = navController,
            )
        }
        screen<VideoChannelDestination> { entry ->
            VideoChannelScreen(
                channelId = entry.toRoute<VideoChannelDestination>().channelId,
                innerPadding = innerPadding,
                navController = navController,
            )
        }
        screen<LibraryDestination> {
            LibraryScreen(
                innerPadding = innerPadding,
                navController = navController,
                onScrolling = onScrolling,
            )
        }
        // Only reachable as a tab while signed in to YouTube
        screen<MixForYouDestination> {
            MixForYouScreen(
                innerPadding = innerPadding,
                navController = navController,
                onScrolling = onScrolling,
            )
        }
        // Only reachable as a tab while local tracking is enabled.
        // ForceDarkContent for the same reason as album/playlist/artist: the page background comes
        // from the artwork via toImmersiveBackground(), which always lands dark, so the light
        // theme's dark-on-light text and icons would be unreadable on it.
        screen<AnalyticsDestination> {
            ForceDarkContent {
                AnalyticsScreen(
                    navController = navController,
                    innerPadding = innerPadding,
                )
            }
        }
        // ForceDarkContent for a different reason than Analytics: the reel
        // is drawn on its own grounds whatever the user's theme is, because it is an
        // event and because every card is also a share image that has to survive leaving the app.
        screen<WrappedDestination> { entry ->
            ForceDarkContent {
                WrappedScreen(
                    navController = navController,
                    year = entry.toRoute<WrappedDestination>().year,
                    hideNavBar = hideNavBar,
                    // Deliberately not the fullscreen player's `showNavBar(true)` + open sheet:
                    // leaving the reel goes back to Analytics, and raising the Now Playing sheet
                    // over it would be a screen the user never asked for.
                    showNavBar = { showNavBar(false) },
                )
            }
        }
        screen<FullscreenDestination> {
            ForceDarkContent {
                FullscreenPlayer(
                    navController,
                    hideNavBar = hideNavBar,
                    showNavBar = {
                        showNavBar.invoke(true)
                        showNowPlayingSheet.invoke()
                    },
                )
            }
        }
        // Home screen graph
        homeScreenGraph(
            innerPadding = innerPadding,
            navController = navController,
        )
        // Library screen graph
        libraryScreenGraph(
            innerPadding = innerPadding,
            navController = navController,
        )
        // List screen graph
        listScreenGraph(
            innerPadding = innerPadding,
            navController = navController,
        )
        // Login screen graph
        loginScreenGraph(
            innerPadding = innerPadding,
            navController = navController,
            hideBottomBar = hideNavBar,
            showBottomBar = {
                showNavBar(false)
            },
        )
    }
}
