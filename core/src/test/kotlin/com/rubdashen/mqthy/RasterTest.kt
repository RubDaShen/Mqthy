package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Random

/** A drawing made the size it is wanted: every pixel the average of what was under it. */
class RasterTest {

    private fun rgba(red: Int, green: Int, blue: Int, opaque: Int = 255): Int =
        (red shl 24) or (green shl 16) or (blue shl 8) or opaque

    private val black = rgba(0, 0, 0)
    private val white = rgba(255, 255, 255)
    private val red = rgba(255, 0, 0)
    private val blue = rgba(0, 0, 255)

    /** White that cannot be seen: what the empty parts of the atlas are filled with. */
    private val clear = rgba(255, 255, 255, 0)

    /** A picture [width] across, from its pixels row by row. */
    private fun picture(width: Int, vararg pixels: Int) = Raster(width, pixels.size / width, pixels)

    private fun Raster.whole() = Region(0, 0, width, height)

    private fun channels(pixel: Int): List<Int> =
        listOf(pixel ushr 24, (pixel ushr 16) and 0xff, (pixel ushr 8) and 0xff, pixel and 0xff)

    @Test
    fun `at its own size a picture is unchanged`() {
        val picture = picture(3, red, blue, white, black, rgba(10, 20, 30, 40), rgba(200, 100, 50, 1))
        assertArrayEquals(picture.pixels, picture.resampled(picture.whole(), 3, 2).pixels)
    }

    @Test
    fun `halved, each pixel is the average of the four that were under it`() {
        val picture = picture(
            4,
            black, white, red, red,
            white, black, red, red,
        )
        val half = picture.resampled(picture.whole(), 2, 1)
        assertEquals(2, half.width)
        assertEquals(1, half.height)
        // 127.5 rounds to 128.
        assertEquals(listOf(128, 128, 128, 255), channels(half[0, 0]))
        assertEquals(red, half[1, 0])
    }

    @Test
    fun `a pixel counts for as much as it is opaque`() {
        // Black beside nothing is black, half there. The white that nothing is made of stays out of it.
        val edge = picture(2, black, clear)
        assertEquals(listOf(0, 0, 0, 128), channels(edge.resampled(edge.whole(), 1, 1)[0, 0]))

        // A quarter-opaque white beside solid red: the red outweighs it four to one.
        val mixed = picture(2, red, rgba(255, 255, 255, 64))
        val pixel = channels(mixed.resampled(mixed.whole(), 1, 1)[0, 0])
        assertEquals(listOf(255, 51, 51, 160), pixel)
    }

    @Test
    fun `nothing but transparency stays transparent`() {
        val nothing = picture(2, clear, clear, clear, clear)
        assertArrayEquals(intArrayOf(0), nothing.resampled(nothing.whole(), 1, 1).pixels)
    }

    @Test
    fun `only the part asked for is looked at`() {
        val picture = picture(
            4,
            red, red, red, red,
            red, blue, blue, red,
            red, blue, blue, red,
            red, red, red, red,
        )
        val middle = picture.resampled(Region(1, 1, 2, 2), 1, 1)
        assertEquals(blue, middle[0, 0])
        // The same part at its own size.
        assertArrayEquals(intArrayOf(blue, blue, blue, blue), picture.resampled(Region(1, 1, 2, 2), 2, 2).pixels)
        // A column of it, off to one side.
        assertArrayEquals(intArrayOf(red, red, red, red), picture.resampled(Region(3, 0, 1, 4), 1, 4).pixels)
    }

    @Test
    fun `a size that does not divide evenly shares each pixel out by how much of it is covered`() {
        // Three pixels into two: each new one is a whole old one and half of the middle.
        val picture = picture(3, rgba(0, 0, 0), rgba(90, 90, 90), rgba(240, 240, 240))
        val two = picture.resampled(picture.whole(), 2, 1)
        assertEquals(listOf(30, 30, 30, 255), channels(two[0, 0]))
        assertEquals(listOf(190, 190, 190, 255), channels(two[1, 0]))

        // And downwards the same.
        val column = Raster(1, 3, intArrayOf(rgba(0, 0, 0), rgba(90, 90, 90), rgba(240, 240, 240)))
        val shorter = column.resampled(column.whole(), 1, 2)
        assertEquals(listOf(30, 30, 30, 255), channels(shorter[0, 0]))
        assertEquals(listOf(190, 190, 190, 255), channels(shorter[0, 1]))
    }

    @Test
    fun `made larger, pixels are repeated`() {
        val picture = picture(2, red, blue)
        assertArrayEquals(
            intArrayOf(red, red, blue, blue, red, red, blue, blue),
            picture.resampled(picture.whole(), 4, 2).pixels,
        )
    }

    @Test
    fun `a picture of one colour is that colour at every size`() {
        val random = Random(2_718_281_828L)
        repeat(300) {
            val colour = rgba(random.nextInt(256), random.nextInt(256), random.nextInt(256), 1 + random.nextInt(255))
            val width = 1 + random.nextInt(40)
            val height = 1 + random.nextInt(40)
            val picture = Raster(width, height, IntArray(width * height) { colour })
            val resampled = picture.resampled(picture.whole(), 1 + random.nextInt(40), 1 + random.nextInt(40))
            for (pixel in resampled.pixels) assertEquals(channels(colour), channels(pixel))
        }
    }

    @Test
    fun `nothing is gained or lost, and what is opaque in a picture stays as much of it`() {
        val random = Random(3_141_592_653L)
        repeat(200) {
            val width = 1 + random.nextInt(30)
            val height = 1 + random.nextInt(30)
            val picture = Raster(width, height, IntArray(width * height) { rgba(0, 0, 0, random.nextInt(256)) })
            val toWidth = 1 + random.nextInt(30)
            val toHeight = 1 + random.nextInt(30)
            val resampled = picture.resampled(picture.whole(), toWidth, toHeight)

            // The mean opacity is the same before and after, to within the rounding of each pixel.
            val before = picture.pixels.sumOf { it and 0xff }.toDouble() / picture.pixels.size
            val after = resampled.pixels.sumOf { it and 0xff }.toDouble() / resampled.pixels.size
            val context = "$width by $height to $toWidth by $toHeight: $before, $after"
            assertTrue(kotlin.math.abs(before - after) <= 0.5, context)
        }
    }

    @Test
    fun `a part has to be inside the picture, and a picture has to have a size`() {
        val picture = picture(2, red, blue, red, blue)
        assertThrows<IllegalArgumentException> { picture.resampled(Region(1, 0, 2, 2), 1, 1) }
        assertThrows<IllegalArgumentException> { picture.resampled(Region(0, 1, 2, 2), 1, 1) }
        assertThrows<IllegalArgumentException> { picture.resampled(Region(-1, 0, 2, 2), 1, 1) }
        assertThrows<IllegalArgumentException> { picture.resampled(picture.whole(), 0, 1) }
        assertThrows<IllegalArgumentException> { picture.resampled(picture.whole(), 1, 0) }
        assertThrows<IllegalArgumentException> { Raster(0, 1) }
        assertThrows<IllegalArgumentException> { Raster(2, 2, IntArray(3)) }
        // The whole of it is inside it.
        assertEquals(1, picture.resampled(picture.whole(), 1, 1).pixels.size)
    }
}
