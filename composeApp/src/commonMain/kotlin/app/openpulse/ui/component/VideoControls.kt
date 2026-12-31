package app.openpulse.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.openpulse.domain.manager.DataStoreManager
import app.openpulse.Platform
import app.openpulse.expect.ui.HiddenPointerIcon
import app.openpulse.getPlatform
import app.openpulse.ui.icon.SimpIcons
import app.openpulse.ui.icon.VolumeDown
import app.openpulse.ui.icon.VolumeOff
import app.openpulse.ui.icon.VolumeUp
import app.openpulse.ui.theme.typo
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import kotlin.math.abs
import kotlin.math.roundToInt

private const val VOLUME_STEP = 0.05f
private const val SLIDER_LINGER = 1200L
private val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f)

/** The volume as the video controls use it: one place for the slider, the wheel, the keys and mute. */
class VideoVolume internal constructor(
    val level: Float,
    private val beforeMute: Float,
    private val apply: (Float) -> Unit,
) {
    fun set(value: Float) = apply(value.coerceIn(0f, 1f))

    fun step(up: Boolean) = set(level + if (up) VOLUME_STEP else -VOLUME_STEP)

    fun toggleMute() = set(if (level > 0f) 0f else beforeMute)
}

/**
 * [playerVolume] is the player's level, [onChange] sends a new one to it. The level shown moves at
 * once, so quick wheel or key steps add up instead of each starting from the player's late answer.
 */
@Composable
fun rememberVideoVolume(
    playerVolume: Float,
    onChange: (Float) -> Unit,
): VideoVolume {
    var level by remember { mutableFloatStateOf(playerVolume) }
    var beforeMute by remember { mutableFloatStateOf(playerVolume.takeIf { it > 0f } ?: 1f) }
    LaunchedEffect(playerVolume) { level = playerVolume }
    LaunchedEffect(level) { if (level > 0f) beforeMute = level }
    val send by rememberUpdatedState(onChange)
    return VideoVolume(level, beforeMute) { new ->
        if (new != level) {
            level = new
            send(new)
        }
    }
}

/**
 * YouTube's volume: a speaker button, and a slider that slides out while the mouse is on it or the
 * level has just changed. Only on desktop: a phone has its volume buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoVolumeControl(
    volume: VideoVolume,
    modifier: Modifier = Modifier,
    onActive: () -> Unit = {},
) {
    if (getPlatform() != Platform.Desktop) return
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var sliding by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val opened = remember { volume.level }
    LaunchedEffect(hovered, sliding, volume.level) {
        if (hovered || sliding) {
            shown = true
        } else {
            if (volume.level != opened) shown = true
            delay(SLIDER_LINGER)
            shown = false
        }
    }
    Row(modifier.hoverable(hover).volumeWheel(volume, onActive), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { volume.toggleMute(); onActive() }, modifier = Modifier.size(40.dp)) {
            Icon(
                when {
                    volume.level <= 0f -> SimpIcons.VolumeOff
                    volume.level < 0.5f -> SimpIcons.VolumeDown
                    else -> SimpIcons.VolumeUp
                },
                contentDescription = if (volume.level > 0f) "Mute" else "Unmute",
                tint = Color.White,
            )
        }
        AnimatedVisibility(
            shown,
            enter = expandHorizontally() + fadeIn(),
            exit = shrinkHorizontally() + fadeOut(),
        ) {
            CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
                ValueSlider(
                    value = volume.level,
                    onValueChange = {
                        sliding = true
                        // Heard while dragging; tiny moves are skipped, every change is also saved.
                        if (abs(it - volume.level) >= 0.01f || it <= 0f || it >= 1f) volume.set(it)
                        onActive()
                    },
                    onValueChangeFinished = { sliding = false },
                    modifier = Modifier.padding(end = 12.dp).width(72.dp).height(24.dp),
                    track = { state ->
                        SliderDefaults.Track(
                            modifier = Modifier.height(4.dp),
                            sliderState = state,
                            colors =
                                SliderDefaults.colors().copy(
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                                ),
                            thumbTrackGapSize = 0.dp,
                            drawTick = { _, _ -> },
                            drawStopIndicator = null,
                        )
                    },
                    thumb = { Box(Modifier.size(12.dp).clip(CircleShape).background(Color.White)) },
                )
            }
        }
    }
}

/** Shows the playback speed and opens the list to change it. It is the app's one speed setting. */
@Composable
fun VideoSpeedButton(
    modifier: Modifier = Modifier,
    onOpenChange: (Boolean) -> Unit = {},
    dataStoreManager: DataStoreManager = koinInject(),
) {
    val speed by dataStoreManager.playbackSpeed.collectAsState(1f)
    var open by remember { mutableStateOf(false) }
    val show: (Boolean) -> Unit = {
        open = it
        onOpenChange(it)
    }
    Box(modifier) {
        Box(
            Modifier
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable { show(true) }
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(speedLabel(speed), style = typo().labelLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
        }
        GlassDropdownMenu(expanded = open, onDismissRequest = { show(false) }) {
            SPEEDS.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            speedLabel(option),
                            style = typo().bodyMedium,
                            fontWeight = if (abs(option - speed) < 0.01f) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        dataStoreManager.setPlaybackSpeed(option)
                        show(false)
                    },
                )
            }
        }
    }
}

private fun speedLabel(speed: Float): String {
    val hundredths = (speed * 100).roundToInt()
    val decimals = (hundredths % 100).toString().padStart(2, '0').trimEnd('0')
    return (hundredths / 100).toString() + (if (decimals.isEmpty()) "" else ".$decimals") + "x"
}

/** The mouse wheel turns the volume up and down. */
fun Modifier.volumeWheel(
    volume: VideoVolume,
    onActive: () -> Unit = {},
): Modifier =
    composed {
        val current by rememberUpdatedState(volume)
        val active by rememberUpdatedState(onActive)
        pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type != PointerEventType.Scroll) continue
                    val delta = event.changes.sumOf { it.scrollDelta.y.toDouble() }
                    if (delta == 0.0) continue
                    current.step(up = delta < 0)
                    active()
                    event.changes.forEach { it.consume() }
                }
            }
        }
    }

/** The mouse pointer disappears over the video together with the controls. */
fun Modifier.hidePointer(hidden: Boolean): Modifier =
    if (hidden && getPlatform() == Platform.Desktop) pointerHoverIcon(HiddenPointerIcon, overrideDescendants = true) else this

/**
 * Calls [onMove] when the mouse moves over the video, which brings the controls back.
 *
 * Compose also reports a move when only the layout under a resting mouse changed, and the seek bar
 * changes it all the time. Without comparing the position the controls would never go away.
 */
fun Modifier.onMouseMove(onMove: () -> Unit): Modifier =
    composed {
        val move by rememberUpdatedState(onMove)
        if (getPlatform() != Platform.Desktop) return@composed this
        pointerInput(Unit) {
            awaitPointerEventScope {
                var last: Offset? = null
                while (true) {
                    val event = awaitPointerEvent()
                    if (event.type != PointerEventType.Move) continue
                    val position = event.changes.firstOrNull()?.position ?: continue
                    val before = last
                    if (before != null && (position - before).getDistance() < 1f) continue
                    last = position
                    move()
                }
            }
        }
    }

/**
 * YouTube's keys on desktop: space plays and pauses, left and right skip five seconds, up and down
 * change the volume, M mutes and F opens or leaves the full screen.
 */
fun Modifier.videoKeys(
    volume: VideoVolume,
    onPlayPause: () -> Unit,
    onBackward: () -> Unit,
    onForward: () -> Unit,
    onFullscreen: () -> Unit,
    onActive: () -> Unit,
): Modifier =
    composed {
        if (getPlatform() != Platform.Desktop) return@composed this
        val focus = remember { FocusRequester() }
        var focused by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { focus.requestFocus() }
        // A closed menu or sheet leaves the focus nowhere; the next move of the mouse brings it back.
        pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    if (!focused) focus.requestFocus()
                }
            }
        }.onFocusChanged { focused = it.hasFocus }.onPreviewKeyEvent { event ->
            if (event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return@onPreviewKeyEvent false
            val action: () -> Unit =
                when (event.key) {
                    Key.Spacebar -> onPlayPause
                    Key.DirectionLeft -> onBackward
                    Key.DirectionRight -> onForward
                    Key.DirectionUp -> ({ volume.step(up = true) })
                    Key.DirectionDown -> ({ volume.step(up = false) })
                    Key.M -> volume::toggleMute
                    Key.F -> onFullscreen
                    else -> return@onPreviewKeyEvent false
                }
            if (event.type == KeyEventType.KeyDown) {
                action()
                onActive()
            }
            true
        }.focusRequester(focus).focusable()
    }
