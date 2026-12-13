package com.maxrave.simpmusic.ui.component

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.expect.ui.horizontalResizeCursor
import com.maxrave.simpmusic.utils.VersionManager

/**
 * How wide the user dragged the panes beside the content: the Desktop sidebar and Now Playing.
 * OpenPulse Dev only for now; everywhere else [enabled] is false and the panes keep their defaults.
 * App loads the stored value, the handles write it live and store it when the drag ends.
 */
object PaneLayout {
    val enabled: Boolean get() = VersionManager.isDevBuild

    val SidebarDefault = 280.dp
    val SidebarMin = 220.dp
    private val SidebarMax = 480.dp

    /** Dragged narrower than this, the sidebar folds to its strip of icons; wider, it opens again. */
    val SidebarFold = 160.dp

    const val NOW_PLAYING_DEFAULT = 0.35f
    private const val NOW_PLAYING_MIN = 0.25f
    private const val NOW_PLAYING_MAX = 0.5f

    var sidebarWidth by mutableStateOf(SidebarDefault)
    var nowPlayingShare by mutableFloatStateOf(NOW_PLAYING_DEFAULT)

    /** [width] kept readable and, in a window [window] wide, clear of the content. */
    fun fitSidebar(
        width: Dp,
        window: Dp,
    ): Dp = width.coerceIn(SidebarMin, (window * 0.3f).coerceIn(SidebarDefault, SidebarMax))

    fun fitNowPlaying(share: Float): Float = share.coerceIn(NOW_PLAYING_MIN, NOW_PLAYING_MAX)

    fun store(): String = "${sidebarWidth.value};$nowPlayingShare"

    fun restore(stored: String?) {
        val values = stored?.split(';')?.mapNotNull { it.toFloatOrNull()?.takeIf(Float::isFinite) } ?: return
        if (values.size != 2) return
        sidebarWidth = values[0].dp.coerceIn(SidebarMin, SidebarMax)
        nowPlayingShare = fitNowPlaying(values[1])
    }
}

/**
 * Material 3's pane drag handle, over the gap between two panes: a short bar that grows and lights up
 * under the pointer and while dragged. [onDrag] gets the movement to the right; a double click or
 * double tap puts the pane back to its default.
 */
@Composable
fun PaneDragHandle(
    onDragStart: () -> Unit,
    onDrag: (Dp) -> Unit,
    onDragEnd: () -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val dragged by interaction.collectIsDraggedAsState()
    val active = hovered || dragged
    val density = LocalDensity.current
    val reset by rememberUpdatedState(onReset)
    val height by animateDpAsState(if (active) 56.dp else 40.dp, label = "paneHandleHeight")
    val color by animateColorAsState(
        when {
            dragged -> MaterialTheme.colorScheme.primary
            hovered -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.6f)
        },
        label = "paneHandleColor",
    )
    Box(
        modifier
            .fillMaxHeight()
            .width(PaneHandleTouchWidth)
            .pointerHoverIcon(horizontalResizeCursor)
            .hoverable(interaction)
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { reset() }) }
            .draggable(
                state = rememberDraggableState { delta -> onDrag(with(density) { delta.toDp() }) },
                orientation = Orientation.Horizontal,
                interactionSource = interaction,
                onDragStarted = { onDragStart() },
                onDragStopped = { onDragEnd() },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(4.dp, height).clip(CircleShape).background(color))
    }
}

/** Wider than the 8dp gap it sits on, so the edge is easy to catch. */
val PaneHandleTouchWidth = 16.dp
