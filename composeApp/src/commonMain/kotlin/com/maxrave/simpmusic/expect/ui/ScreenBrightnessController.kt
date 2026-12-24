package com.maxrave.simpmusic.expect.ui

import androidx.compose.runtime.Composable

/** The brightness of the app's own window. The system's brightness setting stays untouched. */
interface ScreenBrightnessController {
    /** The current brightness as 0f..1f, even steps to the eye. */
    fun level(): Float

    fun setLevel(level: Float)
}

/**
 * Null where the app cannot dim its window (desktop). The system's brightness comes back once this
 * leaves the composition.
 */
@Composable
expect fun rememberScreenBrightnessController(): ScreenBrightnessController?
