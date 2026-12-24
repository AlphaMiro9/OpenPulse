package com.maxrave.simpmusic.expect.ui

import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.maxrave.simpmusic.extension.findActivity
import kotlin.math.sqrt

// 0 switches the backlight off on some phones.
private const val DARKEST = 0.01f
private const val SYSTEM_MAX = 255f

@Composable
actual fun rememberScreenBrightnessController(): ScreenBrightnessController? {
    val context = LocalContext.current
    val window = remember(context) { context.findActivity().window }
    DisposableEffect(window) {
        onDispose { window.brightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
    }
    return remember(window) {
        object : ScreenBrightnessController {
            override fun level(): Float {
                val own = window.brightness
                val current =
                    if (own >= 0f) {
                        own
                    } else {
                        Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128) / SYSTEM_MAX
                    }
                return sqrt(current.coerceIn(0f, 1f))
            }

            // The eye sees dark steps much more than bright ones, hence the square.
            override fun setLevel(level: Float) {
                window.brightness = (level * level).coerceIn(DARKEST, 1f)
            }
        }
    }
}

private var Window.brightness: Float
    get() = attributes.screenBrightness
    set(value) {
        attributes = attributes.apply { screenBrightness = value }
    }
