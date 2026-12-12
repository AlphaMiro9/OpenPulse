package com.maxrave.simpmusic.utils

import java.awt.Image
import java.awt.Window
import javax.imageio.ImageIO

/**
 * The window icon in every size the taskbar asks for, drawn by tools/icons/generate-icons.ps1.
 * Compose's own `icon` parameter hands over one scaled-down picture, in which the logo's thin
 * glowing frame fades away.
 */
object WindowIcon {
    private val sizes = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256)

    private val images: List<Image> by lazy {
        sizes.mapNotNull { size ->
            WindowIcon::class.java.getResourceAsStream("/window-icon/$size.png")?.use { ImageIO.read(it) }
        }
    }

    fun applyTo(window: Window) {
        if (images.isNotEmpty()) window.iconImages = images
    }
}
