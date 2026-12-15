package com.rubdashen.mqthy

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A part of a picture: its left and top edges, counted from the picture's top-left corner, and its size. */
internal class Region(val x: Int, val y: Int, val width: Int, val height: Int)

/**
 * A picture as plain numbers: one pixel to an `Int`, with red in its top byte, then
 * green, then blue, and in its lowest byte how opaque it is. Rows run from the top.
 */
internal class Raster(val width: Int, val height: Int, val pixels: IntArray = IntArray(width * height)) {

    init {
        require(width > 0 && height > 0) { "a picture has some size, got $width by $height" }
        require(pixels.size == width * height) { "$width by $height is not ${pixels.size} pixels" }
    }

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]

    /**
     * [region] of this picture, made [toWidth] by [toHeight].
     *
     * Each pixel of the result is the average of all of the original that falls under it.
     * That is what an image editor does, and not what a graphics card does when it draws
     * a picture small: the card looks at four pixels of the original for each one it
     * draws, which leaves most of a drawing out when it is shown at a fifth of its size —
     * slanted edges come out as steps, and a thin line as a broken one.
     *
     * A pixel counts for as much as it is opaque. The transparent surroundings of a
     * drawing have a colour too (white, as it happens), and it must not creep into the
     * drawing's edges.
     */
    fun resampled(region: Region, toWidth: Int, toHeight: Int): Raster {
        require(region.x >= 0 && region.y >= 0 && region.x + region.width <= width && region.y + region.height <= height) {
            "${region.width} by ${region.height} at ${region.x}, ${region.y} is not all inside $width by $height"
        }
        val result = Raster(toWidth, toHeight)
        val across = region.width.toDouble() / toWidth
        val down = region.height.toDouble() / toHeight
        for (row in 0 until toHeight) {
            val top = row * down
            val bottom = top + down
            for (column in 0 until toWidth) {
                val left = column * across
                val right = left + across
                var red = 0.0
                var green = 0.0
                var blue = 0.0
                var opaque = 0.0
                for (y in floor(top).toInt() until minOf(region.height, ceil(bottom).toInt())) {
                    // How much of this row, and then of this pixel, is under the one being made.
                    val tall = minOf(bottom, y + 1.0) - maxOf(top, y.toDouble())
                    for (x in floor(left).toInt() until minOf(region.width, ceil(right).toInt())) {
                        val wide = minOf(right, x + 1.0) - maxOf(left, x.toDouble())
                        val pixel = this[region.x + x, region.y + y]
                        val weight = (pixel and 0xff) * wide * tall
                        red += (pixel ushr 24) * weight
                        green += ((pixel ushr 16) and 0xff) * weight
                        blue += ((pixel ushr 8) and 0xff) * weight
                        opaque += weight
                    }
                }
                if (opaque > 0.0) {
                    result.pixels[row * toWidth + column] =
                        pack(red / opaque, green / opaque, blue / opaque, opaque / (across * down))
                }
            }
        }
        return result
    }

    // Each is an average of bytes, so each is itself no more than a byte.
    private fun pack(red: Double, green: Double, blue: Double, opaque: Double): Int =
        (red.roundToInt() shl 24) or (green.roundToInt() shl 16) or (blue.roundToInt() shl 8) or opaque.roundToInt()
}
