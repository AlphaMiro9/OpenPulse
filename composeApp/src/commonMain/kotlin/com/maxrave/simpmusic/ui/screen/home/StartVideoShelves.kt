package com.maxrave.simpmusic.ui.screen.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.simpmusic.ui.navigation.destination.videos.VideoChannelDestination
import com.maxrave.simpmusic.ui.screen.videos.VideoCard
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.VideosViewModel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_start_recently_watched
import simpmusic.composeapp.generated.resources.op_start_subscriptions
import simpmusic.composeapp.generated.resources.op_start_trending

/**
 * The video rows of the Desktop "Start" page, between the music shelves: new uploads of the
 * subscribed channels, trending videos and what was watched last. A row with nothing in it
 * is left out, so a listener without subscriptions sees no empty shelf.
 */
@Composable
fun StartVideoShelves(
    navController: NavController,
    viewModel: VideosViewModel = koinViewModel(),
) {
    LaunchedEffect(Unit) { viewModel.ensureStart() }
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val trending by viewModel.startTrending.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val watchLaterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle()
    val openChannel: (String) -> Unit = { id -> navController.navigate(VideoChannelDestination(id)) }

    @Composable
    fun Shelf(
        title: StringResource,
        videos: List<PulseVideo>,
        playlistName: String,
    ) {
        if (videos.isEmpty()) return
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(
                stringResource(title),
                style = typo().headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.padding(vertical = 8.dp),
            )
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(end = 8.dp),
            ) {
                items(videos.distinctBy { it.id }.take(20), key = { it.id }) { video ->
                    Column(Modifier.width(280.dp)) {
                        VideoCard(
                            video,
                            onPlay = { audio -> viewModel.play(video, videos, playlistName, audio) },
                            onChannel = openChannel,
                            savedForLater = video.id in watchLaterIds,
                            onToggleLater = { viewModel.toggleWatchLater(video) },
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Shelf(Res.string.op_start_subscriptions, feed.items, "Feed")
        Shelf(Res.string.op_start_trending, trending, "Trending")
        Shelf(Res.string.op_start_recently_watched, history, "History")
    }
}
