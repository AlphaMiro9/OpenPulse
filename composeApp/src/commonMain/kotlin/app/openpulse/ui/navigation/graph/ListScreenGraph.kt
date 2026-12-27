package app.openpulse.ui.navigation.graph

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import app.openpulse.ui.navigation.destination.list.AlbumDestination
import app.openpulse.ui.navigation.destination.list.ArtistDestination
import app.openpulse.ui.navigation.destination.list.BrowseDestination
import app.openpulse.ui.navigation.destination.list.LocalPlaylistDestination
import app.openpulse.ui.navigation.destination.list.MoreAlbumsDestination
import app.openpulse.ui.navigation.destination.list.PlaylistDestination
import app.openpulse.ui.navigation.destination.list.PodcastDestination
import app.openpulse.ui.screen.library.LocalPlaylistScreen
import app.openpulse.ui.screen.other.AlbumScreen
import app.openpulse.ui.screen.other.ArtistScreen
import app.openpulse.ui.screen.other.BrowseScreen
import app.openpulse.ui.screen.other.MoreAlbumsScreen
import app.openpulse.ui.screen.other.PlaylistScreen
import app.openpulse.ui.screen.other.PodcastScreen
import app.openpulse.ui.theme.ForceDarkContent

@ExperimentalMaterial3Api
@ExperimentalFoundationApi
fun NavGraphBuilder.listScreenGraph(
    innerPadding: PaddingValues,
    navController: NavController,
) {
    screen<AlbumDestination> { entry ->
        val data = entry.toRoute<AlbumDestination>()
        ForceDarkContent {
            AlbumScreen(
                browseId = data.browseId,
                navController = navController,
            )
        }
    }
    screen<ArtistDestination> { entry ->
        val data = entry.toRoute<ArtistDestination>()
        ForceDarkContent {
            ArtistScreen(
                channelId = data.channelId,
                navController = navController,
            )
        }
    }
    screen<LocalPlaylistDestination> { entry ->
        val data = entry.toRoute<LocalPlaylistDestination>()
        ForceDarkContent {
            LocalPlaylistScreen(
                id = data.id,
                navController = navController,
            )
        }
    }
    screen<MoreAlbumsDestination> { entry ->
        val data = entry.toRoute<MoreAlbumsDestination>()
        MoreAlbumsScreen(
            innerPadding = innerPadding,
            navController = navController,
            type = data.type,
            id = data.id,
        )
    }
    screen<BrowseDestination> { entry ->
        val data = entry.toRoute<BrowseDestination>()
        BrowseScreen(
            innerPadding = innerPadding,
            navController = navController,
            browseId = data.browseId,
            params = data.params,
            title = data.title,
        )
    }
    screen<PlaylistDestination> { entry ->
        val data = entry.toRoute<PlaylistDestination>()
        ForceDarkContent {
            PlaylistScreen(
                playlistId = data.playlistId,
                isYourYouTubePlaylist = data.isYourYouTubePlaylist,
                navController = navController,
            )
        }
    }
    screen<PodcastDestination> { entry ->
        val data = entry.toRoute<PodcastDestination>()
        ForceDarkContent {
            PodcastScreen(
                podcastId = data.podcastId,
                navController = navController,
            )
        }
    }
}
