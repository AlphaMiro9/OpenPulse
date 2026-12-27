package app.openpulse.domain.data.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the window is drawn by the processor because the system offers no usable graphics card.
 *
 * Only the Desktop window writes it, once skiko has settled on a renderer. Liquid glass is then off
 * until the user turns it on: it halves the frame rate there (10 instead of 21 fps while scrolling
 * the start page at 1500x900, measured on a Snapdragon X laptop without its GPU firmware).
 */
object SoftwareRendering {
    private val _active = MutableStateFlow(false)
    val active: StateFlow<Boolean> = _active.asStateFlow()

    fun set(active: Boolean) {
        _active.value = active
    }
}
