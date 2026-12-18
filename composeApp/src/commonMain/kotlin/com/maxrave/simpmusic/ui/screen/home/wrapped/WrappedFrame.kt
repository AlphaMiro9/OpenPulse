package com.maxrave.simpmusic.ui.screen.home.wrapped

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.maxrave.common.Config
import com.maxrave.domain.mediaservice.handler.PlaylistType
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.utils.toArrayListTrack
import com.maxrave.domain.utils.toTrack
import com.maxrave.simpmusic.extension.LeftToRight
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.ArrowForwardIos
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.viewModel.SharedViewModel
import com.maxrave.simpmusic.viewModel.UIEvent
import com.maxrave.simpmusic.viewModel.WrappedYear
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.op_wrapped_playlist_name

/**
 * The reel's place in the window: all of a phone, and on anything wider a phone-shaped stage in the
 * middle with an arrow on either side. The cards are posters, stretched over a PC window they fall
 * apart. The arrow keys, space and Escape work everywhere.
 */
@Composable
internal fun WrappedFrame(
    onClose: () -> Unit,
    onPrevious: (() -> Unit)? = null,
    onNext: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    BoxWithConstraints(
        modifier =
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .onPreviewKeyEvent { event ->
                    val action =
                        when (event.key) {
                            Key.DirectionRight, Key.Spacebar -> onNext
                            Key.DirectionLeft -> onPrevious
                            Key.Escape -> onClose
                            else -> return@onPreviewKeyEvent false
                        }
                    if (event.type == KeyEventType.KeyDown) action?.invoke()
                    true
                }.focusRequester(focus)
                .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        if (maxWidth < maxHeight * WIDE_FROM) {
            Box(Modifier.fillMaxSize(), content = content)
        } else {
            LeftToRight {
                Row(
                    modifier = Modifier.windowInsetsPadding(WindowInsets.systemBars).padding(vertical = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    onPrevious?.let { StepButton(SimpIcons.ArrowBackIosNew, it) }
                    Box(
                        modifier =
                            Modifier
                                .fillMaxHeight()
                                .aspectRatio(STAGE_ASPECT, matchHeightConstraintsFirst = true)
                                // The app icon's own edge.
                                .border(2.dp, Brush.horizontalGradient(WrappedColors.Sweep), RoundedCornerShape(28.dp))
                                .clip(RoundedCornerShape(28.dp)),
                        content = content,
                    )
                    onNext?.let { StepButton(SimpIcons.ArrowForwardIos, it) }
                }
            }
        }
    }
}

@Composable
private fun StepButton(
    icon: ImageVector,
    onClick: () -> Unit,
) {
    FilledTonalIconButton(
        onClick = onClick,
        modifier = Modifier.size(52.dp),
        colors =
            IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color.White.copy(alpha = 0.14f),
                contentColor = Color.White,
            ),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
    }
}

internal class WrappedMusic(
    val isPlaying: Boolean,
    val onToggle: () -> Unit,
)

/**
 * The year's top songs under the reel.
 *
 * Starts by itself, unless something is already playing: that keeps playing. What the reel started
 * it also stops when it closes.
 */
@Composable
internal fun rememberWrappedMusic(
    wrapped: WrappedYear,
    player: SharedViewModel = koinInject(),
): WrappedMusic {
    val control by player.controllerState.collectAsStateWithLifecycle()
    var started by rememberSaveable { mutableStateOf(false) }
    val queueName = stringResource(Res.string.op_wrapped_playlist_name, wrapped.year.toString())

    fun start() {
        val songs = wrapped.topTracks.map { it.song }
        val first = songs.firstOrNull()?.toTrack() ?: return
        started = true
        player.setQueueData(
            QueueData.Data(
                listTracks = songs.toArrayListTrack(),
                firstPlayedTrack = first,
                playlistId = null,
                playlistName = queueName,
                playlistType = PlaylistType.RADIO,
                continuation = null,
            ),
        )
        player.loadMediaItem(first, Config.PLAYLIST_CLICK, 0)
    }

    LaunchedEffect(Unit) {
        if (!started && !player.controllerState.value.isPlaying) start()
    }
    DisposableEffect(Unit) {
        onDispose {
            if (started) player.pauseWrapped(wrapped.topTracks.map { it.song.videoId })
        }
    }
    return WrappedMusic(isPlaying = control.isPlaying, onToggle = { player.onUIEvent(UIEvent.PlayPause) })
}

/**
 * Closed before the first song has loaded, there is nothing to pause yet, and it would start to play
 * on an empty stage. So it is caught when it does, unless something else has been picked by then.
 */
private fun SharedViewModel.pauseWrapped(songIds: List<String>) {
    if (controllerState.value.isPlaying) {
        onUIEvent(UIEvent.PlayPause)
        return
    }
    viewModelScope.launch {
        withTimeoutOrNull(LOADING_MS) { controllerState.first { it.isPlaying } } ?: return@launch
        if (nowPlayingState.value?.songEntity?.videoId in songIds) onUIEvent(UIEvent.PlayPause)
    }
}

private const val LOADING_MS = 10_000L

/** Wider than this share of the height and the reel becomes a stage. */
private const val WIDE_FROM = 0.75f
private const val STAGE_ASPECT = 9f / 16f
