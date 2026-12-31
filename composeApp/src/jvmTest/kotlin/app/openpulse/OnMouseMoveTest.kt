package app.openpulse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import app.openpulse.ui.component.onMouseMove
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class OnMouseMoveTest {
    /** The seek bar changes its size all the time; a mouse lying still must not count as moved. */
    @Test
    fun aRestingMouseIsNotAMove() {
        var moves = 0
        var reported = 0
        var width by mutableIntStateOf(10)
        val scene = ImageComposeScene(200, 200)
        try {
            scene.setContent {
                Box(Modifier.fillMaxSize().onMouseMove { moves++ }) {
                    Box(
                        Modifier.fillMaxSize().pointerInput(Unit) {
                            awaitPointerEventScope { while (true) if (awaitPointerEvent().type == PointerEventType.Move) reported++ }
                        },
                    )
                    Box(Modifier.size(width.dp))
                }
            }
            var time = 0L
            fun frame() = scene.render(time.also { time += 16_000_000L }).close()
            frame()
            scene.sendPointerEvent(PointerEventType.Move, Offset(50f, 50f))
            frame()
            scene.sendPointerEvent(PointerEventType.Move, Offset(80f, 80f))
            frame()
            val afterMoving = moves
            assertTrue(afterMoving > 0)
            val reportedBefore = reported
            repeat(20) {
                width += 3
                frame()
            }
            println("moves reported by Compose while resting: ${reported - reportedBefore}")
            assertEquals(afterMoving, moves)
            scene.sendPointerEvent(PointerEventType.Move, Offset(120f, 80f))
            frame()
            assertEquals(afterMoving + 1, moves)
        } finally {
            scene.close()
        }
    }
}
