package app.openpulse.expect.ui

import androidx.compose.ui.input.pointer.PointerIcon
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage

actual val HiddenPointerIcon: PointerIcon by lazy {
    val nothing = BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB)
    PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(nothing, Point(0, 0), "hidden"))
}
