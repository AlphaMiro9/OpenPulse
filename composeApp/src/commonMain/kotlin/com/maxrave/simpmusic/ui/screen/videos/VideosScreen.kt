package com.maxrave.simpmusic.ui.screen.videos

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.eygraber.uri.Uri
import com.maxrave.domain.data.model.pulse.PulseChannelRef
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.simpmusic.expect.ui.PlatformBackdrop
import com.maxrave.simpmusic.expect.ui.fileSaverResult
import com.maxrave.simpmusic.expect.ui.filePickerResult
import com.maxrave.simpmusic.expect.ui.layerBackdrop
import com.maxrave.simpmusic.expect.ui.rememberBackdrop
import com.maxrave.simpmusic.ui.component.liquidGlass
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.Download
import com.maxrave.simpmusic.ui.icon.IosShare
import com.maxrave.simpmusic.ui.icon.MoreVert
import com.maxrave.simpmusic.ui.icon.Refresh
import com.maxrave.simpmusic.ui.icon.Search
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.navigation.destination.videos.VideoChannelDestination
import com.maxrave.simpmusic.viewModel.VideoListState
import com.maxrave.simpmusic.viewModel.VideosTab
import com.maxrave.simpmusic.viewModel.VideosViewModel
import com.maxrave.simpmusic.viewModel.formatCount
import com.maxrave.simpmusic.viewModel.formatDuration
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_clear_history
import simpmusic.composeapp.generated.resources.op_empty_feed
import simpmusic.composeapp.generated.resources.op_empty_history
import simpmusic.composeapp.generated.resources.op_empty_subscriptions
import simpmusic.composeapp.generated.resources.op_error
import simpmusic.composeapp.generated.resources.op_export_subscriptions
import simpmusic.composeapp.generated.resources.op_feed
import simpmusic.composeapp.generated.resources.op_import_subscriptions
import simpmusic.composeapp.generated.resources.op_listen_audio
import simpmusic.composeapp.generated.resources.op_live
import simpmusic.composeapp.generated.resources.op_retry
import simpmusic.composeapp.generated.resources.op_search_videos
import simpmusic.composeapp.generated.resources.op_subscriptions
import simpmusic.composeapp.generated.resources.op_videos_tab
import simpmusic.composeapp.generated.resources.op_views
import simpmusic.composeapp.generated.resources.op_watch_history

private val CardShape = RoundedCornerShape(20.dp)

/**
 * OpenPulse's video home (the FreeTube side): subscription feed, YouTube search, followed channels
 * and watch history. The header floats as liquid glass over the scrolling grid, which is the
 * backdrop it refracts.
 */
@Composable
fun VideosScreen(
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: VideosViewModel = koinViewModel(),
) {
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val feed by viewModel.feed.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val subscriptions by viewModel.subscriptions.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()

    val backdrop = rememberBackdrop(MaterialTheme.colorScheme.background)
    val gridState = rememberLazyGridState()
    val importLauncher = filePickerResult { uri -> uri?.let { viewModel.importSubscriptions(Uri.parse(it)) } }
    val exportLauncher =
        fileSaverResult(fileName = "openpulse-subscriptions.db", mimeType = "application/octet-stream") { uri ->
            uri?.let { viewModel.exportSubscriptions(Uri.parse(it)) }
        }

    LaunchedEffect(Unit) { viewModel.ensureFeed() }

    // Infinite scroll for search results.
    LaunchedEffect(gridState, tab) {
        snapshotFlow { gridState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (tab == VideosTab.SEARCH && last >= gridState.layoutInfo.totalItemsCount - 6) viewModel.loadMoreSearch()
            }
    }

    val openChannel: (String) -> Unit = { id -> navController.navigate(VideoChannelDestination(id)) }

    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(minSize = 300.dp),
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop),
            contentPadding =
                PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 168.dp,
                    bottom = innerPadding.calculateBottomPadding() + 96.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            message?.let { text ->
                fullLine {
                    Text(
                        text,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.clickable { viewModel.messageShown() }.padding(vertical = 4.dp),
                    )
                }
            }
            when (tab) {
                VideosTab.FEED -> {
                    videoList(
                        state = feed,
                        empty = Res.string.op_empty_feed,
                        onRetry = viewModel::refreshFeed,
                        onPlay = { v, audio -> viewModel.play(v, feed.items, "Feed", audio) },
                        onChannel = openChannel,
                    )
                }

                VideosTab.SEARCH -> {
                    videoList(
                        state = search,
                        empty = null,
                        onRetry = { viewModel.search() },
                        onPlay = { v, audio -> viewModel.play(v, search.items, "\"$query\"", audio) },
                        onChannel = openChannel,
                    )
                }

                VideosTab.HISTORY -> {
                    if (history.isNotEmpty()) {
                        fullLine {
                            PillAction(stringResource(Res.string.op_clear_history), { Icon(SimpIcons.Delete, null) }) {
                                viewModel.clearHistory()
                            }
                        }
                    }
                    videoList(
                        state = VideoListState(items = history),
                        empty = Res.string.op_empty_history,
                        onRetry = {},
                        onPlay = { v, audio -> viewModel.play(v, history, "History", audio) },
                        onChannel = openChannel,
                    )
                }

                VideosTab.CHANNELS -> {
                    fullLine {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            PillAction(stringResource(Res.string.op_import_subscriptions), { Icon(SimpIcons.Download, null) }) {
                                importLauncher.launch()
                            }
                            if (subscriptions.isNotEmpty()) {
                                PillAction(stringResource(Res.string.op_export_subscriptions), { Icon(SimpIcons.IosShare, null) }) {
                                    exportLauncher.launch()
                                }
                            }
                        }
                    }
                    if (subscriptions.isEmpty()) {
                        fullLine { EmptyHint(stringResource(Res.string.op_empty_subscriptions)) }
                    }
                    items(subscriptions, key = { "ch_" + it.id }) { ch ->
                        ChannelRow(ch) { openChannel(ch.id) }
                    }
                }
            }
        }

        VideosHeader(
            backdrop = backdrop,
            tab = tab,
            query = query,
            onQuery = viewModel::setQuery,
            onSearch = { viewModel.search() },
            onTab = viewModel::selectTab,
            onRefresh = viewModel::refreshFeed,
        )
    }
}

@Composable
private fun VideosHeader(
    backdrop: PlatformBackdrop,
    tab: VideosTab,
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    onTab: (VideosTab) -> Unit,
    onRefresh: () -> Unit,
) {
    val focus = LocalFocusManager.current
    Column(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(Res.string.op_videos_tab),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Box(
                Modifier
                    .size(44.dp)
                    .liquidGlass(backdrop, CircleShape)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) { Icon(SimpIcons.Refresh, null) }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(50.dp)
                .liquidGlass(backdrop, RoundedCornerShape(25.dp), interactive = false)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(SimpIcons.Search, null, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(stringResource(Res.string.op_search_videos), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.55f))
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQuery,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions =
                        KeyboardActions(onSearch = {
                            focus.clearFocus()
                            onSearch()
                        }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                VideosTab.FEED to Res.string.op_feed,
                VideosTab.CHANNELS to Res.string.op_subscriptions,
                VideosTab.HISTORY to Res.string.op_watch_history,
            ).forEach { (t, label) ->
                val selected = tab == t
                Box(
                    Modifier
                        .then(
                            if (selected) {
                                Modifier.liquidGlass(backdrop, RoundedCornerShape(18.dp))
                            } else {
                                Modifier.clip(RoundedCornerShape(18.dp))
                            },
                        ).clickable { onTab(t) }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        stringResource(label),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (selected) 1f else 0.7f),
                    )
                }
            }
        }
    }
}

private fun LazyGridScope.fullLine(content: @Composable () -> Unit) {
    item(span = { GridItemSpan(maxLineSpan) }) { content() }
}

private fun LazyGridScope.videoList(
    state: VideoListState,
    empty: StringResource?,
    onRetry: () -> Unit,
    onPlay: (PulseVideo, Boolean) -> Unit,
    onChannel: (String) -> Unit,
) {
    if (state.items.isEmpty() && !state.loading && state.error == null && empty != null) {
        fullLine { EmptyHint(stringResource(empty)) }
    }
    items(state.items, key = { it.id }) { video ->
        VideoCard(video, onPlay = { audio -> onPlay(video, audio) }, onChannel = onChannel)
    }
    if (state.loading) {
        fullLine {
            Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        }
    }
    state.error?.let { error ->
        fullLine {
            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.op_error, error), color = MaterialTheme.colorScheme.error)
                Text(
                    stringResource(Res.string.op_retry),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onRetry).padding(8.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(
    video: PulseVideo,
    onPlay: (audioOnly: Boolean) -> Unit,
    onChannel: (String) -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Column(
        Modifier
            .clip(CardShape)
            .combinedClickable(onClick = { onPlay(false) }, onLongClick = { menu = true }),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(CardShape).background(Color(0x22FFFFFF))) {
            AsyncImage(
                model = video.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val badge =
                when {
                    video.isLive -> stringResource(Res.string.op_live)
                    else -> formatDuration(video.durationSeconds)
                }
            if (badge.isNotEmpty()) {
                Text(
                    badge,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    modifier =
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (video.isLive) Color(0xE6E0123C) else Color(0xB3000000))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                )
            }
        }
        Row(Modifier.padding(top = 10.dp, start = 4.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    video.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                val meta =
                    listOfNotNull(
                        video.channelName.takeIf { it.isNotBlank() },
                        video.views?.let { stringResource(Res.string.op_views, formatCount(it)) },
                        video.uploadedText,
                    ).joinToString(" · ")
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable(enabled = video.channelId != null) { video.channelId?.let(onChannel) },
                )
            }
            Box {
                Icon(
                    SimpIcons.MoreVert,
                    null,
                    modifier = Modifier.clip(CircleShape).clickable { menu = true }.padding(6.dp),
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(stringResource(Res.string.op_listen_audio)) }, onClick = {
                        menu = false
                        onPlay(true)
                    })
                    video.channelId?.let { id ->
                        DropdownMenuItem(text = { Text(video.channelName) }, onClick = {
                            menu = false
                            onChannel(id)
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(
    channel: PulseChannelRef,
    onClick: () -> Unit,
) {
    Row(
        Modifier.clip(CardShape).clickable(onClick = onClick).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            model = channel.thumbnail,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(52.dp).clip(CircleShape).background(Color(0x22FFFFFF)),
        )
        Spacer(Modifier.width(14.dp))
        Text(channel.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Flat translucent pill for actions inside the scrolling content (glass may only sit outside its own backdrop source). */
@Composable
fun PillAction(
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.75f))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun EmptyHint(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        modifier = Modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 8.dp),
    )
}
