package app.openpulse.ui.screen.videos

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import app.openpulse.domain.data.model.pulse.PulseChannelSort
import app.openpulse.expect.ui.layerBackdrop
import app.openpulse.expect.ui.rememberBackdrop
import app.openpulse.ui.component.SearchTextField
import app.openpulse.ui.component.TopSearch
import app.openpulse.ui.component.liquidGlass
import app.openpulse.ui.icon.ArrowBackIosNew
import app.openpulse.ui.icon.SimpIcons
import app.openpulse.ui.navigation.destination.videos.VideoChannelDestination
import app.openpulse.ui.theme.typo
import app.openpulse.viewModel.VideosViewModel
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import openpulse.composeapp.generated.resources.Res
import openpulse.composeapp.generated.resources.op_channel_newest
import openpulse.composeapp.generated.resources.op_channel_no_videos
import openpulse.composeapp.generated.resources.op_channel_oldest
import openpulse.composeapp.generated.resources.op_channel_popular
import openpulse.composeapp.generated.resources.op_channel_search
import openpulse.composeapp.generated.resources.op_error
import openpulse.composeapp.generated.resources.op_subscribe
import openpulse.composeapp.generated.resources.op_subscribers
import openpulse.composeapp.generated.resources.op_unsubscribe
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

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
    val list by viewModel.channelVideos.collectAsStateWithLifecycle()
    val sort by viewModel.channelSort.collectAsStateWithLifecycle()
    // At once, not a frame later: a text field that gets its own text back late mixes up fast typing.
    val query by viewModel.channelQuery.collectAsStateWithLifecycle(context = Dispatchers.Main.immediate)
    val focus = LocalFocusManager.current
    val gridState = rememberLazyGridState()
    val backdrop = rememberBackdrop(MaterialTheme.colorScheme.background)
    LaunchedEffect(channelId) { viewModel.openChannel(channelId) }
    LaunchedEffect(gridState) {
        // The size belongs to it: a page shorter than the window has to load the next one without any scrolling.
        snapshotFlow { (gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to gridState.layoutInfo.totalItemsCount }
            .collect { (last, total) -> if (last >= total - 6) viewModel.loadMoreChannelVideos() }
    }
    // On a phone the keyboard would cover everything found, so the search moves up below the back button.
    val density = LocalDensity.current
    val topBar by TopSearch.shown
    val backRoom = with(density) { (if (topBar) 16.dp else 64.dp).roundToPx() }
    val found = query.isNotBlank() && list.items.isNotEmpty()
    LaunchedEffect(found) {
        if (!found) return@LaunchedEffect
        val search = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "search" } ?: return@LaunchedEffect
        gridState.animateScrollToItem(search.index, -backRoom)
    }
    val openChannel: (String) -> Unit = { id -> if (id != channelId) navController.navigate(VideoChannelDestination(id)) }

    val channelRef = state.channel?.ref
    val videos =
        remember(list, state.channel, sort, query) {
            // Without an answer to the sorted list, the newest ones that came with the channel still show.
            val shown =
                if (list.error != null && sort == PulseChannelSort.NEWEST && query.isBlank()) state.channel?.videos.orEmpty() else list.items
            // On its own page YouTube leaves the channel's name and picture out.
            shown.map {
                it.copy(
                    channelName = it.channelName.ifBlank { channelRef?.name.orEmpty() },
                    channelThumbnail = it.channelThumbnail ?: channelRef?.thumbnail,
                )
            }
        }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Beside the button a phone leaves the name room for a few letters only.
        val narrow = maxWidth < 480.dp
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 300.dp),
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    // The banner is wide and low: under the clock of a phone half of it would be covered.
                    top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(),
                    bottom = innerPadding.calculateBottomPadding() + 96.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val channel = state.channel
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            // The size YouTube cuts banners to; on a phone that would be a thin strip.
                            .aspectRatio(if (narrow) 16f / 5f else 6.2f)
                            .clip(RoundedCornerShape(28.dp))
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
                                    style = typo().headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                channel.subscribers?.let {
                                    Text(
                                        stringResource(Res.string.op_subscribers, compactCount(it)),
                                        style = typo().bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                    )
                                }
                            }
                            if (!narrow) SubscribeButton(channel.ref.id in subscribed) { viewModel.toggleSubscription(channel.ref) }
                        }
                        if (narrow) {
                            SubscribeButton(channel.ref.id in subscribed, Modifier.padding(top = 12.dp).fillMaxWidth()) {
                                viewModel.toggleSubscription(channel.ref)
                            }
                        }
                        if (channel.description.isNotBlank()) {
                            Text(
                                channel.description,
                                style = typo().bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }
            }
            state.error?.let { error ->
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(stringResource(Res.string.op_error, error), color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                }
            }
            if (channel == null && state.error != null) return@LazyVerticalGrid
            item(key = "search", span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SearchTextField(
                        query = query,
                        onQueryChange = viewModel::setChannelQuery,
                        placeholder = stringResource(Res.string.op_channel_search),
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
                        onSearch = { focus.clearFocus(force = true) },
                    )
                    // YouTube sorts what it finds by itself, so there is nothing to choose while searching.
                    if (query.isBlank()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PulseChannelSort.entries.forEach { entry ->
                                YouTubeChip(stringResource(entry.label), selected = entry == sort) { viewModel.setChannelSort(entry) }
                            }
                        }
                    }
                }
            }
            items(videos, key = { it.id }) { video ->
                VideoCard(
                    video,
                    onPlay = { audio -> viewModel.play(video, videos, channel?.ref?.name ?: "", audio) },
                    onChannel = openChannel,
                )
            }
            if (list.loading) {
                item(key = "loading", span = { GridItemSpan(maxLineSpan) }) {
                    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                }
            } else if (videos.isEmpty()) {
                item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        list.error?.let { stringResource(Res.string.op_error, it) } ?: stringResource(Res.string.op_channel_no_videos),
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
        // The Desktop bar above the page has a back button already.
        if (!topBar) {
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
}

private val PulseChannelSort.label: StringResource
    get() =
        when (this) {
            PulseChannelSort.NEWEST -> Res.string.op_channel_newest
            PulseChannelSort.POPULAR -> Res.string.op_channel_popular
            PulseChannelSort.OLDEST -> Res.string.op_channel_oldest
        }

@Composable
private fun SubscribeButton(
    subscribed: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Text(
        stringResource(if (subscribed) Res.string.op_unsubscribe else Res.string.op_subscribe),
        fontWeight = FontWeight.SemiBold,
        color = if (subscribed) MaterialTheme.colorScheme.onSurface else Color.White,
        textAlign = TextAlign.Center,
        modifier =
            modifier
                .clip(RoundedCornerShape(22.dp))
                .background(
                    if (subscribed) {
                        SolidColor(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                    } else {
                        Brush.linearGradient(listOf(Color(0xFFFF1E3C), Color(0xFFE8127A), Color(0xFF7C3AED)))
                    },
                ).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 10.dp),
    )
}
