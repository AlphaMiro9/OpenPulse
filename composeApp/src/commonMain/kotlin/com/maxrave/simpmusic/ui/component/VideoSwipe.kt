package com.maxrave.simpmusic.ui.component

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.expect.ui.DeviceVolumeController
import com.maxrave.simpmusic.expect.ui.ScreenBrightnessController
import com.maxrave.simpmusic.expect.ui.rememberDeviceVolumeController
import com.maxrave.simpmusic.expect.ui.rememberScreenBrightnessController
import com.maxrave.simpmusic.ui.icon.Brightness
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.VolumeDown
import com.maxrave.simpmusic.ui.icon.VolumeOff
import com.maxrave.simpmusic.ui.icon.VolumeUp
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// This much of the screen's height runs through the whole range.
private const val SWIPE_RANGE = 0.8f

// Swipes from the very top or bottom belong to the system bars.
private val SYSTEM_EDGE = 40.dp
private const val INDICATOR_LINGER = 700L

/** Swiping up and down over the full screen video: brightness on the left half, volume on the right. */
class VideoSwipe internal constructor(
    private val volume: DeviceVolumeController,
    private val brightness: ScreenBrightnessController,
) {
    internal var isVolume by mutableStateOf(false)
        private set
    internal var level by mutableFloatStateOf(0f)
        private set
    internal var active by mutableStateOf(false)
        private set

    internal fun start(onVolume: Boolean) {
        isVolume = onVolume
        level = if (onVolume) volume.volumeFraction else brightness.level()
        active = true
    }

    internal fun move(by: Float) {
        if (!active) return
        level = (level + by).coerceIn(0f, 1f)
        if (isVolume) volume.setVolumeFraction(level) else brightness.setLevel(level)
    }

    internal fun end() {
        active = false
    }
}

/** Null on desktop, where the mouse wheel and the keys do this. */
@Composable
fun rememberVideoSwipe(): VideoSwipe? {
    val volume = rememberDeviceVolumeController() ?: return null
    val brightness = rememberScreenBrightnessController() ?: return null
    return remember(volume, brightness) { VideoSwipe(volume, brightness) }
}

fun Modifier.videoSwipe(
    swipe: VideoSwipe?,
    onStart: () -> Unit = {},
): Modifier {
    if (swipe == null) return this
    return composed {
        val started by rememberUpdatedState(onStart)
        pointerInput(swipe) {
            detectVerticalDragGestures(
                onDragStart = { offset ->
                    val edge = SYSTEM_EDGE.toPx()
                    if (offset.y in edge..(size.height - edge)) {
                        swipe.start(onVolume = offset.x >= size.width / 2f)
                        started()
                    }
                },
                onDragEnd = swipe::end,
                onDragCancel = swipe::end,
            ) { change, amount ->
                change.consume()
                swipe.move(-amount / (size.height * SWIPE_RANGE))
            }
        }
    }
}

/**
 * How far the value is, as an upright bar at the edge opposite the swipe, where the hand does not
 * cover it: shown while swiping and a moment after. Place it over the whole video.
 */
@Composable
fun VideoSwipeIndicator(
    swipe: VideoSwipe?,
    modifier: Modifier = Modifier,
) {
    if (swipe == null) return
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(swipe.active) {
        if (swipe.active) {
            visible = true
        } else {
            delay(INDICATOR_LINGER)
            visible = false
        }
    }
    // The halves are left and right on the screen in every language, so the bar is too.
    Box(modifier, contentAlignment = if (swipe.isVolume) AbsoluteAlignment.CenterLeft else AbsoluteAlignment.CenterRight) {
        AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
            Column(
                Modifier
                    .padding(horizontal = 28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(vertical = 16.dp)
                    .width(48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("${(swipe.level * 100).roundToInt()}", style = typo().labelMedium, color = Color.White)
                Box(
                    Modifier
                        .width(5.dp)
                        .height(130.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.3f)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight(swipe.level).background(Color.White))
                }
                Icon(
                    when {
                        !swipe.isVolume -> SimpIcons.Brightness
                        swipe.level <= 0f -> SimpIcons.VolumeOff
                        swipe.level < 0.5f -> SimpIcons.VolumeDown
                        else -> SimpIcons.VolumeUp
                    },
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
