package com.maxrave.simpmusic.utils

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.maxrave.simpmusic.expect.AppIconStyle
import java.awt.Image
import java.awt.Taskbar
import java.awt.Window
import javax.imageio.ImageIO

/**
 * The window icon in every size the taskbar asks for, drawn by tools/icons/generate-icons.ps1.
 * Compose's own `icon` parameter hands over one scaled-down picture, in which the logo's thin
 * glowing frame fades away.
 */
object WindowIcon {
    private val sizes = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256)

    /** The icon chosen in Settings. LIQUID_GLASS is the packaged one. */
    var style by mutableStateOf(AppIconStyle.LIQUID_GLASS)

    private val loaded = mutableMapOf<AppIconStyle, List<Image>>()
    private var dockChanged = false

    fun restore(saved: String?) {
        style = AppIconStyle.entries.firstOrNull { it.name == saved } ?: AppIconStyle.LIQUID_GLASS
    }

    private fun images(style: AppIconStyle): List<Image> =
        loaded.getOrPut(style) {
            val folder = if (style == AppIconStyle.LIQUID_GLASS) "" else style.name.lowercase() + "/"
            sizes.mapNotNull { size ->
                WindowIcon::class.java.getResourceAsStream("/window-icon/$folder$size.png")?.use { ImageIO.read(it) }
            }
        }

    fun applyTo(
        window: Window,
        style: AppIconStyle = this.style,
    ) {
        val images = images(style)
        if (images.isEmpty()) return
        window.iconImages = images
        // The macOS dock takes no icon from a window. Left alone until another icon is chosen.
        if (style != AppIconStyle.LIQUID_GLASS || dockChanged) {
            runCatching {
                if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
                    Taskbar.getTaskbar().iconImage = images.last()
                    dockChanged = true
                }
            }
        }
    }
}
