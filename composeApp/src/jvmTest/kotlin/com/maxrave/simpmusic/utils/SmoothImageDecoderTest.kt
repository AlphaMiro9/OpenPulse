package com.maxrave.simpmusic.utils

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.Image
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SmoothImageDecoderTest {
    /** Black and white columns, one pixel each: picking single pixels gives stripes, averaging gives grey. */
    private fun stripes(size: Int): Image {
        val bitmap = Bitmap()
        bitmap.allocN32Pixels(size, size)
        for (x in 0 until size) bitmap.erase(if (x % 2 == 0) Color.BLACK else Color.WHITE, org.jetbrains.skia.IRect.makeXYWH(x, 0, 1, size))
        return Image.makeFromBitmap(bitmap.setImmutable())
    }

    @Test
    fun shrinkingAveragesInsteadOfSkippingPixels() {
        val small = scaleSmoothly(stripes(544), 240, 240)
        assertEquals(240 to 240, small.width to small.height)
        for (x in 4 until 236) assertTrue(Color.getR(small.getColor(x, 120)) in 90..165, "column $x: ${Color.getR(small.getColor(x, 120))}")
    }

    @Test
    fun shrinkingAddsNoBrightSpecks() {
        val random = kotlin.random.Random(1)
        val bitmap = Bitmap()
        bitmap.allocN32Pixels(544, 544)
        for (x in 0 until 544 step 4) {
            for (y in 0 until 544 step 4) {
                val v = if (random.nextBoolean()) 0 else 40
                bitmap.erase(Color.makeRGB(v, v, v), org.jetbrains.skia.IRect.makeXYWH(x, y, 4, 4))
            }
        }
        val small = scaleSmoothly(Image.makeFromBitmap(bitmap.setImmutable()), 240, 240)
        for (x in 0 until 240) for (y in 0 until 240) assertTrue(Color.getR(small.getColor(x, y)) <= 41, "speck at $x,$y")
    }

    @Test
    fun aPictureOfTheRightSizeStaysAsItIs() {
        val same = scaleSmoothly(stripes(16), 16, 16)
        assertEquals(0, Color.getR(same.getColor(2, 5)))
        assertEquals(255, Color.getR(same.getColor(3, 5)))
    }
}
