package com.maxrave.simpmusic.ui.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * "Display size" on the computer: the whole window drawn larger or smaller, as Windows' own scale
 * does, for screens where the app comes out too small (Linux often reports no scale at all). The
 * desktop window multiplies its density by [value]; the slider in Settings and Ctrl + / Ctrl − /
 * Ctrl 0 change it.
 */
object AppScale {
    const val DEFAULT = 1f

    /** The sizes offered, as Windows offers its own. */
    val steps = listOf(0.75f, 0.9f, 1f, 1.1f, 1.25f, 1.5f, 1.75f, 2f)

    var value by mutableFloatStateOf(DEFAULT)

    fun larger(from: Float = value): Float = steps.firstOrNull { it > from + 0.001f } ?: steps.last()

    fun smaller(from: Float = value): Float = steps.lastOrNull { it < from - 0.001f } ?: steps.first()

    fun percent(scale: Float = value): String = "${(scale * 100).toInt()} %"
}

/** A stored size, snapped to the nearest step; 100 % when unset or unreadable. */
fun String?.toAppScale(): Float =
    this
        ?.toFloatOrNull()
        ?.takeIf { it.isFinite() }
        ?.let { stored -> AppScale.steps.minBy { abs(it - stored) } }
        ?: AppScale.DEFAULT
