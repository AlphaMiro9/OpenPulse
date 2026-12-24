package com.maxrave.simpmusic.utils

import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import okio.use
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.impl.use

/**
 * Coil's Skia decoder with smooth scaling. Coil shrinks a picture by picking single pixels, which
 * leaves stair steps in the lettering and round shapes of a cover shown smaller than it was sent.
 */
class SmoothImageDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {
    override suspend fun decode(): DecodeResult {
        val bytes = source.source().use { it.readByteArray() }
        return Image.makeFromEncoded(bytes).use { image ->
            val target =
                DecodeUtils.computeDstSize(
                    srcWidth = image.width,
                    srcHeight = image.height,
                    targetSize = options.size,
                    scale = options.scale,
                    maxSize = options.maxBitmapSize,
                )
            var multiplier =
                DecodeUtils.computeSizeMultiplier(
                    srcWidth = image.width,
                    srcHeight = image.height,
                    dstWidth = target.first,
                    dstHeight = target.second,
                    scale = options.scale,
                    maxSize = options.maxBitmapSize,
                )
            if (options.precision == Precision.INEXACT) multiplier = multiplier.coerceAtMost(1.0)
            val bitmap =
                scaleSmoothly(
                    image,
                    (multiplier * image.width).toInt().coerceAtLeast(1),
                    (multiplier * image.height).toInt().coerceAtLeast(1),
                )
            bitmap.setImmutable()
            DecodeResult(
                image = bitmap.asImage(),
                isSampled = bitmap.width < image.width || bitmap.height < image.height,
            )
        }
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder = SmoothImageDecoder(result.source, options)
    }
}

// Not a cubic filter: it overshoots at hard edges and left single white pixels in black areas.
private val linear: SamplingMode = FilterMipmap(FilterMode.LINEAR, MipmapMode.NONE)

/** Halves [image] until it is less than twice the size, so that no source pixel is skipped, then fits it. */
internal fun scaleSmoothly(
    image: Image,
    width: Int,
    height: Int,
): Bitmap {
    if (image.width == width && image.height == height) return draw(image, width, height, SamplingMode.DEFAULT)
    if (image.width < width * 2 || image.height < height * 2) return draw(image, width, height, linear)
    return draw(image, (image.width + 1) / 2, (image.height + 1) / 2, linear).use { half ->
        half.setImmutable()
        Image.makeFromBitmap(half).use { scaleSmoothly(it, width, height) }
    }
}

private fun draw(
    image: Image,
    width: Int,
    height: Int,
    sampling: SamplingMode,
): Bitmap {
    val bitmap = Bitmap()
    bitmap.allocN32Pixels(width, height)
    Canvas(bitmap).use { canvas ->
        canvas.drawImageRect(
            image,
            Rect.makeWH(image.width.toFloat(), image.height.toFloat()),
            Rect.makeWH(width.toFloat(), height.toFloat()),
            sampling,
            null,
            true,
        )
    }
    return bitmap
}
