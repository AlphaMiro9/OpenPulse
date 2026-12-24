package com.maxrave.simpmusic.ui.screen.videos

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.maxrave.common.Config.MAIN_PLAYER
import com.maxrave.domain.data.model.pulse.PulseChannelRef
import com.maxrave.domain.data.model.pulse.PulseVideo
import com.maxrave.domain.data.model.streams.TimeLine
import com.maxrave.simpmusic.expect.ui.MediaPlayerViewWithSubtitle
import com.maxrave.simpmusic.expect.ui.PlatformBackHandler
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.ui.icon.Check
import com.maxrave.simpmusic.ui.icon.Forward5
import com.maxrave.simpmusic.ui.icon.Fullscreen
import com.maxrave.simpmusic.ui.icon.Replay5
import com.maxrave.simpmusic.ui.icon.Settings
import com.maxrave.simpmusic.ui.component.VideoQualityBottomSheet
import com.maxrave.simpmusic.ui.component.VideoSpeedButton
import com.maxrave.simpmusic.ui.component.VideoVolume
import com.maxrave.simpmusic.ui.component.VideoVolumeControl
import com.maxrave.simpmusic.ui.component.onMouseMove
import com.maxrave.simpmusic.ui.component.rememberVideoVolume
import com.maxrave.simpmusic.ui.component.videoKeys
import com.maxrave.simpmusic.ui.icon.Headphones
import com.maxrave.simpmusic.ui.icon.KeyboardArrowDown
import com.maxrave.simpmusic.ui.icon.Pause
import com.maxrave.simpmusic.ui.icon.PlayArrow
import com.maxrave.simpmusic.ui.icon.PlaylistAdd
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.SkipNext
import com.maxrave.simpmusic.ui.icon.SkipPrevious
import com.maxrave.simpmusic.ui.navigation.destination.player.FullscreenDestination
import com.maxrave.simpmusic.ui.navigation.destination.videos.VideoChannelDestination
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.SharedViewModel
import com.maxrave.simpmusic.viewModel.UIEvent
import com.maxrave.simpmusic.viewModel.VideoWatch
import com.maxrave.simpmusic.viewModel.VideosViewModel
import com.maxrave.simpmusic.viewModel.formatDuration
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.video_quality
import simpmusic.composeapp.generated.resources.op_fullscreen
import simpmusic.composeapp.generated.resources.op_listen_audio
import simpmusic.composeapp.generated.resources.op_live
import simpmusic.composeapp.generated.resources.op_saved
import simpmusic.composeapp.generated.resources.op_subscribe
import simpmusic.composeapp.generated.resources.op_subscribed
import simpmusic.composeapp.generated.resources.op_up_next
import simpmusic.composeapp.generated.resources.op_views
import simpmusic.composeapp.generated.resources.op_watch_later

/**
 * The watch page of the video section, laid out like YouTube and FreeTube instead of the music player:
 * the video on top with its own controls and a red progress bar, then the title, the channel with its
 * subscribe button, a row of actions and the next videos of the list. Wide windows put the list
 * beside the video, as YouTube does on the desktop.
 */
@Composable
fun VideoWatchScreen(
    navController: NavController,
    onClose: () -> Unit,
    sharedViewModel: SharedViewModel = koinInject(),
    viewModel: VideosViewModel = koinViewModel(),
) {
    val queue by VideoWatch.queue.collectAsStateWithLifecycle()
    val playlistName by VideoWatch.playlistName.collectAsStateWithLifecycle()
    val requested by VideoWatch.requested.collectAsStateWithLifecycle()
    val nowPlaying by sharedViewModel.nowPlayingState.collectAsStateWithLifecycle()
    val screenData by sharedViewModel.nowPlayingScreenData.collectAsStateWithLifecycle()
    val controller by sharedViewModel.controllerState.collectAsStateWithLifecycle()
    val timeline by sharedViewModel.timeline.collectAsStateWithLifecycle()
    val subscribed by viewModel.subscribedIds.collectAsStateWithLifecycle()
    val laterIds by viewModel.watchLaterIds.collectAsStateWithLifecycle()

    val currentId = nowPlaying?.mediaItem?.mediaId
    // Until the player has switched over, the page already shows the video that was tapped.
    val video =
        queue.firstOrNull { it.id == currentId }
            ?: requested
            ?: PulseVideo(id = currentId ?: "", title = screenData.nowPlayingTitle, channelName = screenData.artistName)
    val index = queue.indexOfFirst { it.id == video.id }
    val upNext = if (index >= 0) queue.drop(index + 1) + queue.take(index) else queue.filterNot { it.id == video.id }

    PlatformBackHandler(enabled = true, onBack = onClose)
    var showQuality by remember { mutableStateOf(false) }
    if (showQuality) VideoQualityBottomSheet(onDismiss = { showQuality = false })

    val play: (PulseVideo) -> Unit = { v -> viewModel.play(v, queue, playlistName) }
    val openChannel: (String) -> Unit = { id ->
        onClose()
        navController.navigate(VideoChannelDestination(id))
    }
    val details: LazyListScope.() -> Unit = {
        item(key = "details") {
            WatchDetails(
                video = video,
                isSubscribed = video.channelId in subscribed,
                isSaved = video.id in laterIds,
                onChannel = { video.channelId?.let(openChannel) },
                onSubscribe = {
                    video.channelId?.let { viewModel.toggleSubscription(PulseChannelRef(it, video.channelName, video.channelThumbnail)) }
                },
                onAudio = {
                    viewModel.play(video, queue, playlistName, audioOnly = true)
                    onClose()
                },
                onSaveLater = { viewModel.toggleWatchLater(video) },
                onFullscreen = { navController.navigate(FullscreenDestination) },
            )
        }
    }
    val upNextList: LazyListScope.() -> Unit = {
        if (upNext.isNotEmpty()) {
            item(key = "upnext") {
                Text(
                    stringResource(Res.string.op_up_next),
                    style = typo().titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                )
            }
            items(upNext, key = { "next_" + it.id }) { v -> UpNextRow(v, onClick = { play(v) }) }
        }
        item(key = "bottom") { Column {
                Spacer(Modifier.height(16.dp))
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            } }
    }

    val volume = rememberVideoVolume(controller.volume) { sharedViewModel.onUIEvent(UIEvent.UpdateVolume(it)) }
    // Counts every use of a key, the wheel or the mouse: the player shows its controls again for each.
    var activity by remember { mutableIntStateOf(0) }
    val openFullscreen = { navController.navigate(FullscreenDestination) }

    Surface(
        Modifier.fillMaxSize().videoKeys(
            volume = volume,
            onPlayPause = { sharedViewModel.onUIEvent(UIEvent.PlayPause) },
            onBackward = { if (!timeline.isLive) sharedViewModel.onUIEvent(UIEvent.Backward) },
            onForward = { if (!timeline.isLive) sharedViewModel.onUIEvent(UIEvent.Forward) },
            onFullscreen = openFullscreen,
            onActive = { activity++ },
        ),
        color = MaterialTheme.colorScheme.background,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val player: @Composable (Modifier) -> Unit = { modifier ->
                WatchPlayer(
                    modifier = modifier,
                    isPlaying = controller.isPlaying,
                    hasNext = controller.isNextAvailable,
                    hasPrevious = controller.isPreviousAvailable,
                    timeline = timeline,
                    volume = volume,
                    activity = activity,
                    onActive = { activity++ },
                    onEvent = sharedViewModel::onUIEvent,
                    onCollapse = onClose,
                    onFullscreen = openFullscreen,
                    onQuality = { showQuality = true },
                )
            }
            if (maxWidth >= 900.dp) {
                Row(
                    Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    LazyColumn(Modifier.weight(1f).fillMaxHeight()) {
                        item(key = "player") { player(Modifier.clip(RoundedCornerShape(12.dp))) }
                        details()
                    }
                    LazyColumn(Modifier.width(400.dp).fillMaxHeight()) { upNextList() }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().background(Color.Black).windowInsetsPadding(WindowInsets.statusBars)) {
                        player(Modifier)
                    }
                    LazyColumn(Modifier.fillMaxSize()) {
                        details()
                        upNextList()
                    }
                }
            }
        }
    }
}

/**
 * The video with YouTube's controls: play/pause in the middle, a red seek bar, volume and speed below.
 * A tap shows them; on desktop moving the mouse does, a click plays or pauses and a double click
 * opens the full screen.
 */
@Composable
private fun WatchPlayer(
    modifier: Modifier,
    isPlaying: Boolean,
    hasNext: Boolean,
    hasPrevious: Boolean,
    timeline: TimeLine,
    volume: VideoVolume,
    activity: Int,
    onActive: () -> Unit,
    onEvent: (UIEvent) -> Unit,
    onCollapse: () -> Unit,
    onFullscreen: () -> Unit,
    onQuality: () -> Unit,
) {
    var controls by remember { mutableStateOf(true) }
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var menuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(activity) { if (activity > 0) controls = true }
    LaunchedEffect(controls, isPlaying, dragging, menuOpen, activity) {
        if (controls && isPlaying && !dragging && !menuOpen) {
            delay(3000)
            controls = false
        }
    }
    val fraction =
        when {
            dragging -> dragFraction
            timeline.total > 0 -> (timeline.current.toFloat() / timeline.total).coerceIn(0f, 1f)
            else -> 0f
        }
    val white = Color.White
    val isDesktop = getPlatform() == Platform.Desktop
    Box(modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black).onMouseMove(onActive)) {
        MediaPlayerViewWithSubtitle(
            modifier = Modifier.fillMaxSize(),
            playerName = MAIN_PLAYER,
            shouldShowSubtitle = false,
            isInPipMode = false,
            timelineState = timeline,
            mainTextStyle = typo().bodyLarge,
            translatedTextStyle = typo().bodyMedium,
        )
        Box(
            Modifier.fillMaxSize().then(
                if (isDesktop) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { onFullscreen() },
                            onTap = {
                                onEvent(UIEvent.PlayPause)
                                onActive()
                            },
                        )
                    }
                } else {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { controls = !controls }
                },
            ),
        )
        AnimatedVisibility(controls, enter = fadeIn(), exit = fadeOut(), modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (isDesktop) 0.25f else 0.45f))) {
                IconButton(onClick = onCollapse, modifier = Modifier.align(Alignment.TopStart)) {
                    Icon(SimpIcons.KeyboardArrowDown, null, tint = white)
                }
                IconButton(onClick = onQuality, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(SimpIcons.Settings, stringResource(Res.string.video_quality), tint = white)
                }
                Row(
                    Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { onEvent(UIEvent.Previous) }, enabled = hasPrevious) {
                        Icon(SimpIcons.SkipPrevious, null, tint = if (hasPrevious) white else white.copy(alpha = 0.4f), modifier = Modifier.size(32.dp))
                    }
                    if (!timeline.isLive) {
                        IconButton(onClick = { onEvent(UIEvent.Backward); controls = true }) {
                            Icon(SimpIcons.Replay5, null, tint = white, modifier = Modifier.size(30.dp))
                        }
                    }
                    Box(
                        Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.35f))
                            .clickable { onEvent(UIEvent.PlayPause) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(if (isPlaying) SimpIcons.Pause else SimpIcons.PlayArrow, null, tint = white, modifier = Modifier.size(40.dp))
                    }
                    if (!timeline.isLive) {
                        IconButton(onClick = { onEvent(UIEvent.Forward); controls = true }) {
                            Icon(SimpIcons.Forward5, null, tint = white, modifier = Modifier.size(30.dp))
                        }
                    }
                    IconButton(onClick = { onEvent(UIEvent.Next) }, enabled = hasNext) {
                        Icon(SimpIcons.SkipNext, null, tint = if (hasNext) white else white.copy(alpha = 0.4f), modifier = Modifier.size(32.dp))
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VideoVolumeControl(volume, onActive = onActive)
                    if (timeline.isLive) {
                        Box(Modifier.clip(RoundedCornerShape(4.dp)).background(YouTubeRed).padding(horizontal = 6.dp, vertical = 2.dp)) {
                            Text(stringResource(Res.string.op_live), style = typo().labelSmall, color = white, fontWeight = FontWeight.Bold)
                        }
                    } else if (timeline.total > 0) {
                        val shown = if (dragging) (dragFraction * timeline.total).toLong() else timeline.current
                        Text(
                            formatClock(shown) + " / " + formatClock(timeline.total),
                            style = typo().labelMedium,
                            color = white,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    if (!timeline.isLive) VideoSpeedButton(onOpenChange = { menuOpen = it })
                    IconButton(onClick = onFullscreen) { Icon(SimpIcons.Fullscreen, null, tint = white) }
                }
            }
        }
        if (!timeline.isLive) {
            // YouTube's thin red bar: always on the bottom edge, thicker and draggable while the controls show.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(if (controls) 18.dp else 3.dp)
                    .pointerInput(timeline.total) {
                        detectTapGestures { offset ->
                            if (timeline.total > 0) onEvent(UIEvent.UpdateProgress(offset.x / size.width * 100f))
                            controls = true
                        }
                    }.pointerInput(timeline.total) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                dragging = true
                                controls = true
                                dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                if (timeline.total > 0) onEvent(UIEvent.UpdateProgress(dragFraction * 100f))
                                dragging = false
                            },
                            onDragCancel = { dragging = false },
                        ) { change, _ ->
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        }
                    },
                contentAlignment = Alignment.BottomStart,
            ) {
                Box(Modifier.fillMaxWidth().height(3.dp).background(white.copy(alpha = 0.3f)))
                Box(Modifier.fillMaxWidth(fraction).height(3.dp).background(YouTubeRed))
                if (controls) {
                    Box(Modifier.fillMaxWidth(fraction).height(10.dp).padding(bottom = 0.dp), contentAlignment = Alignment.CenterEnd) {
                        Box(Modifier.size(12.dp).clip(CircleShape).background(YouTubeRed))
                    }
                }
            }
        }
    }
}

/** Title, views and age, the channel with its subscribe button, and the action pills. */
@Composable
private fun WatchDetails(
    video: PulseVideo,
    isSubscribed: Boolean,
    isSaved: Boolean,
    onChannel: () -> Unit,
    onSubscribe: () -> Unit,
    onAudio: () -> Unit,
    onSaveLater: () -> Unit,
    onFullscreen: () -> Unit,
) {
    var expanded by remember(video.id) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(top = 12.dp)) {
        Column(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(horizontal = 12.dp)) {
            Text(
                video.title,
                style = typo().titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = if (expanded) Int.MAX_VALUE else 2,
                overflow = TextOverflow.Ellipsis,
            )
            val meta =
                listOfNotNull(
                    video.views?.let { stringResource(Res.string.op_views, compactCount(it)) },
                    uploadedAgo(video),
                ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(meta, style = typo().bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(enabled = video.channelId != null, onClick = onChannel),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ChannelPicture(video.channelName, video.channelThumbnail)
                Spacer(Modifier.width(10.dp))
                Text(
                    video.channelName,
                    style = typo().titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (video.channelId != null) {
                Spacer(Modifier.width(8.dp))
                val bg = if (isSubscribed) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.onBackground
                val fg = if (isSubscribed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.background
                Box(
                    Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(bg).clickable(onClick = onSubscribe).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(if (isSubscribed) Res.string.op_subscribed else Res.string.op_subscribe),
                        style = typo().labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = fg,
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionPill(SimpIcons.Headphones, stringResource(Res.string.op_listen_audio), onAudio)
            ActionPill(
                if (isSaved) SimpIcons.Check else SimpIcons.PlaylistAdd,
                stringResource(if (isSaved) Res.string.op_saved else Res.string.op_watch_later),
                onSaveLater,
            )
            ActionPill(SimpIcons.Fullscreen, stringResource(Res.string.op_fullscreen), onFullscreen)
        }
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    }
}

/** A grey rounded action button under the video, as YouTube draws Like, Share and Save. */
@Composable
private fun ActionPill(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(text, style = typo().labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A compact next-video row: thumbnail on the left, title and channel on the right. */
@Composable
private fun UpNextRow(
    video: PulseVideo,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Box(Modifier.width(168.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(
                model = video.thumbnail ?: "https://i.ytimg.com/vi/${video.id}/mqdefault.jpg",
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            val badge = if (video.isLive) stringResource(Res.string.op_live) else formatDuration(video.durationSeconds)
            if (badge.isNotEmpty()) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (video.isLive) YouTubeRed else Color.Black.copy(alpha = 0.8f))
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(badge, style = typo().labelSmall, color = Color.White, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                video.title,
                style = typo().bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                video.channelName,
                style = typo().bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val meta =
                listOfNotNull(
                    video.views?.let { stringResource(Res.string.op_views, compactCount(it)) },
                    uploadedAgo(video),
                ).joinToString(" · ")
            if (meta.isNotEmpty()) {
                Text(meta, style = typo().bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private fun formatClock(ms: Long): String = formatDuration(ms / 1000).ifEmpty { "0:00" }
