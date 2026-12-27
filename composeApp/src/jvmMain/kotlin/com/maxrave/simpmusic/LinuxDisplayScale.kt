package com.maxrave.simpmusic

import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer

/**
 * Takes over the desktop's scale on Linux. Java only looks at GDK_SCALE and an old GNOME setting, so
 * on a scaled Wayland desktop, which hands X11 apps the full pixels and the matching `Xft.dpi` (192
 * for twice the size) and leaves the enlarging to them, everything came out half as large as meant.
 *
 * Must run before anything touches AWT, which reads `sun.java2d.uiScale` once. AWT knows only whole
 * factors on X11, so a dpi below 192 changes nothing. A scale set by hand wins.
 */
fun applyLinuxDisplayScale() {
    if (!System.getProperty("os.name").orEmpty().contains("linux", ignoreCase = true)) return
    if (System.getProperty("sun.java2d.uiScale") != null || System.getenv("GDK_SCALE") != null) return
    runCatching {
        val x11 = Native.load("X11", X11Resources::class.java)
        val display = x11.XOpenDisplay(null) ?: return
        val dpi =
            try {
                x11.XGetDefault(display, "Xft", "dpi")?.trim()?.toDoubleOrNull()
            } finally {
                x11.XCloseDisplay(display)
            }
        val scale = ((dpi ?: return) / 96).toInt()
        if (scale in 2..4) System.setProperty("sun.java2d.uiScale", scale.toString())
    }.onFailure { System.err.println("applyLinuxDisplayScale failed: ${it.message}") }
}

@Suppress("FunctionName")
private interface X11Resources : Library {
    fun XOpenDisplay(name: String?): Pointer?

    fun XGetDefault(
        display: Pointer,
        program: String,
        option: String,
    ): String?

    fun XCloseDisplay(display: Pointer): Int
}
