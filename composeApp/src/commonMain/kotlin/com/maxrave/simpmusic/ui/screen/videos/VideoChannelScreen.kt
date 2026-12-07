package com.maxrave.simpmusic.ui.screen.videos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.maxrave.simpmusic.expect.ui.layerBackdrop
import com.maxrave.simpmusic.expect.ui.rememberBackdrop
import com.maxrave.simpmusic.ui.component.liquidGlass
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.navigation.destination.videos.VideoChannelDestination
import com.maxrave.simpmusic.viewModel.VideosViewModel
import com.maxrave.simpmusic.viewModel.formatCount
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_error
import simpmusic.composeapp.generated.resources.op_subscribe
import simpmusic.composeapp.generated.resources.op_subscribers
import simpmusic.composeapp.generated.resources.op_unsubscribe

/** A YouTube channel page: banner, follow button (stored locally) and the latest uploads. */
@Composable
fun VideoChannelScreen(
    channelId: String,
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: VideosViewModel = koinViewModel(),
) {
    val state by viewModel.channel.collectAsStateWithLifecycle()
    val subscribed by viewModel.subscribedIds.collectAsStateWithLifecycle()
    val backdrop = rememberBackdrop(MaterialTheme.colorScheme.background)
    LaunchedEffect(channelId) { viewModel.openChannel(channelId) }
    val openChannel: (String) -> Unit = { id -> if (id != channelId) navController.navigate(VideoChannelDestination(id)) }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 300.dp),
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = innerPadding.calculateBottomPadding() + 96.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val channel = state.channel
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 5f)
                            .padding(top = 0.dp)
                            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                            .background(Brush.linearGradient(listOf(Color(0xFFFF1E3C), Color(0xFF7C3AED)))),
                    ) {
                        channel?.banner?.let {
                            AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        }
                    }
                    if (channel != null) {
                        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(
                                channel.ref.thumbnail,
                                null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(72.dp).clip(CircleShape).background(Color(0x22FFFFFF)),
                            )
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    channel.ref.name,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                channel.subscribers?.let {
                                    Text(
                                        stringResource(Res.string.op_subscribers, formatCount(it)),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    )
                                }
                            }
                            val isSub = channel.ref.id in subscribed
                            Text(
                                stringResource(if (isSub) Res.string.op_unsubscribe else Res.string.op_subscribe),
                                fontWeight = FontWeight.SemiBold,
                                color = if (isSub) MaterialTheme.colorScheme.onSurface else Color.White,
                                modifier =
                                    Modifier
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(
                                            if (isSub) {
                                                Brush.linearGradient(listOf(Color(0x33FFFFFF), Color(0x22FFFFFF)))
                                            } else {
                                                Brush.linearGradient(listOf(Color(0xFFFF1E3C), Color(0xFFE8127A), Color(0xFF7C3AED)))
                                            },
                                        ).clickable { viewModel.toggleSubscription(channel.ref) }
                                        .padding(horizontal = 18.dp, vertical = 10.dp),
                            )
                        }
                        if (channel.description.isNotBlank()) {
                            Text(
                                channel.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }
            }
            if (state.loading) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            }
            state.error?.let { error ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(Res.string.op_error, error), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                }
            }
            val videos = channel?.videos.orEmpty()
            items(videos, key = { it.id }) { video ->
                VideoCard(
                    video,
                    onPlay = { audio -> viewModel.play(video, videos, channel?.ref?.name ?: "", audio) },
                    onChannel = openChannel,
                )
            }
        }
        Box(
            Modifier
                .statusBarsPadding()
                .padding(12.dp)
                .size(44.dp)
                .liquidGlass(backdrop, CircleShape)
                .clickable { navController.navigateUp() },
            contentAlignment = Alignment.Center,
        ) { Icon(SimpIcons.ArrowBackIosNew, null, tint = Color.White, modifier = Modifier.size(20.dp)) }
    }
}
