package com.rubdashen.mqthy

import com.badlogic.gdx.graphics.Color
import com.rubdashen.mqthy.world.Palette
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs

/**
 * The sprite atlas itself, against what [Atlas] says of it. These are the things the
 * drawing code takes on trust: if the atlas is redrawn and one of them stops being true,
 * it is [Atlas] that needs to be told.
 */
class AtlasTest {

    private val atlas: Raster = read(File("../assets", Atlas.FILE))

    private fun read(file: File): Raster {
        val image = requireNotNull(ImageIO.read(file)) { "cannot read ${file.absolutePath}" }
        // ImageIO has the opacity in the top byte; a Raster has it in the bottom one.
        val pixels = IntArray(image.width * image.height) { index ->
            val argb = image.getRGB(index % image.width, index / image.width)
            (argb shl 8) or (argb ushr 24)
        }
        return Raster(image.width, image.height, pixels)
    }

    private val drawings = mapOf(
        "the icon" to Atlas.ICON,
        "the Run button" to Atlas.RUN,
        "the plus button" to Atlas.PLUS,
        "the minus button" to Atlas.MINUS,
        "the button that closes the panel" to Atlas.CLOSE,
        "the button that opens it" to Atlas.MATHY,
        "the holder's left end" to Atlas.HOLDER_LEFT,
        "the holder's middle" to Atlas.HOLDER_MIDDLE,
        "the holder's right end" to Atlas.HOLDER_RIGHT,
        "the bar's left end" to Atlas.TAB_LEFT,
        "the bar's right end" to Atlas.TAB_RIGHT,
        "the panel's bottom left corner" to Atlas.PANEL_BOTTOM_LEFT,
        "the panel's bottom right corner" to Atlas.PANEL_BOTTOM_RIGHT,
        "the white square" to Atlas.WHITE,
    )

    private fun opaque(pixel: Int): Int = pixel and 0xff

    private fun colour(pixel: Int): List<Int> = listOf(pixel ushr 24, (pixel ushr 16) and 0xff, (pixel ushr 8) and 0xff)

    private fun colour(color: Color): List<Int> = colour(Color.rgba8888(color))

    /** The pixel at [x], [y] of [region], counted from the region's own corner. */
    private fun at(region: Region, x: Int, y: Int): Int = atlas[region.x + x, region.y + y]

    @Test
    fun `every drawing is inside the atlas, and none is empty`() {
        for ((name, region) in drawings) {
            assertTrue(region.x >= 0 && region.y >= 0, name)
            assertTrue(region.x + region.width <= atlas.width && region.y + region.height <= atlas.height, name)
            val middle = at(region, region.width / 2, region.height / 2)
            assertEquals(255, opaque(middle), "$name has nothing in the middle of it")
        }
    }

    @Test
    fun `the face of each button is the part of its drawing that is not shadow`() {
        val buttons = listOf(
            Atlas.RUN to Atlas.RUN_FACE,
            Atlas.PLUS to Atlas.ROUND_FACE,
            Atlas.MINUS to Atlas.ROUND_FACE,
            Atlas.CLOSE to Atlas.DISC_FACE,
            Atlas.MATHY to Atlas.DISC_FACE,
        )
        for ((drawing, face) in buttons) {
            val name = "the button at ${drawing.x}, ${drawing.y}"
            // Along the middle of the face, each way, the first and last pixels that are solid are its edges.
            val middleX = face.x + face.width / 2
            val middleY = face.y + face.height / 2
            val across = (0 until drawing.width).filter { opaque(at(drawing, it, middleY)) == 255 }
            val down = (0 until drawing.height).filter { opaque(at(drawing, middleX, it)) == 255 }
            assertTrue(abs(across.first() - face.x) <= 1, "$name: left edge at ${across.first()}")
            assertTrue(abs(across.last() + 1 - (face.x + face.width)) <= 1, "$name: right edge at ${across.last()}")
            assertTrue(abs(down.first() - face.y) <= 1, "$name: top edge at ${down.first()}")
            assertTrue(abs(down.last() + 1 - (face.y + face.height)) <= 1, "$name: bottom edge at ${down.last()}")

            // And what is outside the face is shadow: there, but faint.
            assertTrue(opaque(at(drawing, middleX, drawing.height - 4)) in 1..200, name)
        }
    }

    @Test
    fun `plus and minus are the same disc, with a different sign on it`() {
        // Where neither has its sign, the two are the same pixel for pixel.
        var same = 0
        var different = 0
        for (y in 0 until Atlas.PLUS.height) for (x in 0 until Atlas.PLUS.width) {
            if (at(Atlas.PLUS, x, y) == at(Atlas.MINUS, x, y)) same++ else different++
        }
        assertTrue(different > 0)
        assertTrue(different < same / 5, "$different of ${same + different} pixels differ")

        // Both signs are the light grey, on the disc's dark grey, crossing in the middle of it.
        val middle = Atlas.ROUND_FACE.let { (it.x + it.width / 2) to (it.y + it.height / 2) }
        assertEquals(listOf(0x88, 0x88, 0x88), colour(at(Atlas.PLUS, middle.first, middle.second)))
        assertEquals(listOf(0x88, 0x88, 0x88), colour(at(Atlas.MINUS, middle.first, middle.second)))
        assertEquals(listOf(0x44, 0x44, 0x44), colour(at(Atlas.PLUS, middle.first + 60, middle.second + 60)))
        // The plus's upright stroke is the minus's empty disc.
        assertEquals(listOf(0x88, 0x88, 0x88), colour(at(Atlas.PLUS, middle.first, middle.second - 60)))
        assertEquals(listOf(0x44, 0x44, 0x44), colour(at(Atlas.MINUS, middle.first, middle.second - 60)))
    }

    @Test
    fun `the two buttons of the panel are the same disc, one with a cross on it and one with the icon`() {
        // Both are the dark grey of the other buttons, with the same shadow under them.
        for (drawing in listOf(Atlas.CLOSE, Atlas.MATHY)) {
            assertEquals(listOf(0x44, 0x44, 0x44), colour(at(drawing, 150, 20)))
            assertEquals(listOf(0x44, 0x44, 0x44), colour(at(drawing, 60, 141)))
            assertEquals(0, opaque(at(drawing, 0, 0)))
            assertEquals(0, opaque(at(drawing, drawing.width - 1, 0)))
        }
        // The cross is red, and crosses in the middle of the disc.
        assertEquals(listOf(0xff, 0x5b, 0x5b), colour(at(Atlas.CLOSE, 150, 141)))
        // The other has the icon's two blues, and no red.
        val blues = listOf(listOf(0x25, 0x6c, 0x9e), listOf(0x19, 0x78, 0xb8))
        var blue = 0
        for (y in 0 until Atlas.MATHY.height) for (x in 0 until Atlas.MATHY.width) {
            val pixel = at(Atlas.MATHY, x, y)
            if (opaque(pixel) == 255 && colour(pixel) in blues) blue++
            assertTrue(opaque(pixel) == 0 || colour(pixel)[0] < 0x80, "a pixel of it is ${colour(pixel)}")
        }
        assertTrue(blue > Atlas.MATHY.width * Atlas.MATHY.height / 10, "$blue pixels of it are the icon's blues")
    }

    @Test
    fun `the panel's corners are the colours the panel is filled in`() {
        // What is filled in between two corners is tinted from the palette: if a corner were
        // another shade, however near, it would show as a patch.
        val corners = listOf(
            Triple("the bar's left end", Atlas.TAB_LEFT, Palette.bar),
            Triple("the bar's right end", Atlas.TAB_RIGHT, Palette.bar),
            Triple("the panel's bottom left corner", Atlas.PANEL_BOTTOM_LEFT, Palette.page),
            Triple("the panel's bottom right corner", Atlas.PANEL_BOTTOM_RIGHT, Palette.page),
        )
        for ((name, region, color) in corners) {
            var solid = 0
            for (y in 0 until region.height) for (x in 0 until region.width) {
                val pixel = at(region, x, y)
                if (opaque(pixel) == 0) continue
                assertEquals(colour(color), colour(pixel), "$name at $x, $y")
                if (opaque(pixel) == 255) solid++
            }
            assertTrue(solid > region.width * region.height / 2, "$name is $solid pixels")
        }
        assertEquals(listOf(0x19, 0x19, 0x18), colour(Palette.bar))
        assertEquals(listOf(0x31, 0x31, 0x31), colour(Palette.page))
        // And the page is no darker than the bar: it is the bar that frames it.
        assertTrue(colour(Palette.page).sum() > colour(Palette.bar).sum())
    }

    @Test
    fun `each end of the bar is rounded at its top outer corner, and plain everywhere else`() {
        val left = Atlas.TAB_LEFT
        val right = Atlas.TAB_RIGHT
        assertEquals(left.width, right.width)
        assertEquals(left.height, right.height)
        // The one is the other, the other way round.
        for (y in 0 until left.height) for (x in 0 until left.width) {
            assertEquals(at(left, x, y), at(right, right.width - 1 - x, y), "$x, $y")
        }
        // The outer top corner is cut away, and the inner one is not.
        assertEquals(0, opaque(at(left, 0, 0)))
        assertTrue(opaque(at(left, left.width - 1, 0)) >= 255 - FAINT)
        // The rounding is as tall as it is wide: below that, the end is solid from side to side.
        for (y in left.width - 1 until left.height) for (x in 0 until left.width) {
            assertEquals(255, opaque(at(left, x, y)), "$x, $y")
        }
        // Its side that meets the rest of the bar is solid all the way down.
        for (y in 0 until left.height) {
            assertTrue(opaque(at(left, left.width - 1, y)) >= 255 - FAINT, "row $y")
        }
    }

    @Test
    fun `the panel's bottom corners are the bar's top corners turned over`() {
        val left = Atlas.PANEL_BOTTOM_LEFT
        val right = Atlas.PANEL_BOTTOM_RIGHT
        for (y in 0 until left.height) for (x in 0 until left.width) {
            assertEquals(at(left, x, y), at(right, right.width - 1 - x, y), "$x, $y")
        }
        // The same rounding, upside down. It is why the top rows of an end of the bar, turned
        // over, can stand in for a bottom corner where the panel ends in the bar's colour.
        assertEquals(Atlas.TAB_LEFT.width, left.width)
        for (y in 0 until left.height) for (x in 0 until left.width) {
            assertEquals(opaque(at(Atlas.TAB_LEFT, x, y)), opaque(at(left, x, left.height - 1 - y)), "$x, $y")
        }
        // Its top, where it meets the page, is solid but for the last trace of the rounding
        // at the outer edge; and its outer bottom corner is cut away.
        for (x in 1 until left.width) assertEquals(255, opaque(at(left, x, 0)), "column $x")
        assertTrue(opaque(at(left, 0, 0)) >= 255 - 2 * FAINT)
        assertEquals(0, opaque(at(left, 0, left.height - 1)))
        assertEquals(0, opaque(at(right, right.width - 1, right.height - 1)))
    }

    @Test
    fun `the white square is white all over`() {
        val square = Atlas.WHITE
        for (y in 0 until square.height) for (x in 0 until square.width) {
            assertEquals(0xffffffff.toInt(), at(square, x, y), "$x, $y")
        }
        // And so is what is made of it: this is what every plain rectangle is tinted from.
        for (pixel in atlas.resampled(square, 4, 4).pixels) assertEquals(0xffffffff.toInt(), pixel)
    }

    @Test
    fun `the holder's middle is the same all the way across, and its ends meet it without a seam`() {
        val middle = Atlas.HOLDER_MIDDLE
        val left = Atlas.HOLDER_LEFT
        val right = Atlas.HOLDER_RIGHT
        assertEquals(middle.height, left.height)
        assertEquals(middle.height, right.height)
        for (y in 0 until middle.height) {
            val first = at(middle, 0, y)
            assertEquals(255, opaque(first), "row $y")
            for (x in 1 until middle.width) assertEquals(first, at(middle, x, y), "row $y, column $x")
            // The column of each end that touches the middle is the middle's own — but for
            // the last trace of the corner's rounding, which is too faint to be seen.
            for ((name, touching) in listOf("left" to at(left, left.width - 1, y), "right" to at(right, 0, y))) {
                val apart = colour(first).zip(colour(touching)) { one, other -> abs(one - other) }.max()
                assertTrue(apart <= FAINT, "$name end, row $y: ${colour(touching)} against ${colour(first)}")
                assertTrue(opaque(touching) >= 255 - FAINT, "$name end, row $y: ${opaque(touching)} opaque")
            }
        }
    }

    @Test
    fun `made small, a drawing keeps its own colours and takes none from the emptiness around it`() {
        // The icon is two blues and nothing else. Its edges, shrunk, are those blues thinned
        // out — not lightened by the white that the empty atlas around it is made of.
        val icon = atlas.resampled(Atlas.ICON, 28, 28)
        var seen = 0
        for (pixel in icon.pixels) {
            if (opaque(pixel) == 0) continue
            seen++
            val (red, green, blue) = colour(pixel)
            val blues = red in 0x18..0x26 && green in 0x6a..0x79 && blue in 0x9d..0xb9
            assertTrue(blues, "a pixel of the icon is ${colour(pixel)}")
        }
        assertTrue(seen > 28 * 28 / 2)
        // The notch at the top of the M is still empty, and its two feet still solid.
        assertEquals(0, opaque(icon[14, 2]))
        assertEquals(255, opaque(icon[4, 24]))
        assertEquals(255, opaque(icon[23, 24]))

        // The holder is a stroke of one colour around a fill of another.
        val holder = atlas.resampled(Atlas.HOLDER_MIDDLE, 4, 53)
        assertEquals(listOf(0x00, 0x9a, 0xa5), colour(holder[1, 0]))
        assertEquals(listOf(0x44, 0x44, 0x44), colour(holder[1, 26]))
        assertEquals(listOf(0x00, 0x9a, 0xa5), colour(holder[1, 52]))
        val end = atlas.resampled(Atlas.HOLDER_LEFT, 11, 53)
        for (pixel in end.pixels) {
            if (opaque(pixel) == 0) continue
            val (red, green, blue) = colour(pixel)
            val between = red in 0x00..0x44 && green in 0x44..0x9a && blue in 0x44..0xa5
            assertTrue(between, "a pixel of the holder is ${colour(pixel)}")
        }
        // Its corner is rounded off, and the stroke runs down its side.
        assertEquals(0, opaque(end[0, 0]))
        assertEquals(listOf(0x00, 0x9a, 0xa5), colour(end[0, 26]))
        assertEquals(255, opaque(end[0, 26]))

        // The Run button: grey, with the green of its arrow in it, and a shadow that is only shadow.
        val button = atlas.resampled(Atlas.RUN, 50, 50)
        assertEquals(listOf(0x44, 0x44, 0x44), colour(button[25, 4]))
        assertEquals(255, opaque(button[25, 4]))
        assertTrue(button.pixels.any { colour(it) == listOf(0x00, 0xff, 0x00) && opaque(it) == 255 })
        val shadow = button[25, 49]
        assertTrue(opaque(shadow) in 1..160, "the shadow is ${opaque(shadow)} opaque")
        assertTrue(colour(shadow).all { it <= 0x10 }, "the shadow is ${colour(shadow)}")

        // The plus button: a dark disc with a light cross, nothing lighter than the cross,
        // and its corners empty — the disc is round, not square.
        val plus = atlas.resampled(Atlas.PLUS, 50, 50)
        assertEquals(listOf(0x88, 0x88, 0x88), colour(plus[25, 23]))
        assertEquals(listOf(0x44, 0x44, 0x44), colour(plus[12, 12]))
        assertEquals(0, opaque(plus[0, 0]))
        assertEquals(0, opaque(plus[49, 0]))
        for (pixel in plus.pixels) {
            if (opaque(pixel) == 0) continue
            assertTrue(colour(pixel).all { it <= 0x88 }, "a pixel of the plus button is ${colour(pixel)}")
        }

        // An end of the bar, at the size the default window has it: the bar's colour and no
        // other, right into the thin edge of its rounding — or the corner would have a pale
        // rim against the black of the world.
        val tab = atlas.resampled(Atlas.TAB_LEFT, 18, 71)
        for (pixel in tab.pixels) {
            if (opaque(pixel) == 0) continue
            val apart = colour(pixel).zip(colour(Palette.bar)) { one, other -> abs(one - other) }.max()
            assertTrue(apart <= 1, "a pixel of the bar's end is ${colour(pixel)}")
        }
        assertEquals(0, opaque(tab[0, 0]))
        assertEquals(255, opaque(tab[17, 1]))
        assertEquals(255, opaque(tab[0, 18]))
        assertEquals(255, opaque(tab[0, 70]))
        // And a bottom corner of the panel, likewise in the page's.
        val bottom = atlas.resampled(Atlas.PANEL_BOTTOM_RIGHT, 18, 18)
        for (pixel in bottom.pixels) {
            if (opaque(pixel) == 0) continue
            val apart = colour(pixel).zip(colour(Palette.page)) { one, other -> abs(one - other) }.max()
            assertTrue(apart <= 1, "a pixel of the panel's corner is ${colour(pixel)}")
        }
        assertEquals(255, opaque(bottom[0, 0]))
        assertEquals(255, opaque(bottom[0, 16]))
        assertEquals(0, opaque(bottom[17, 17]))
    }

    private companion object {
        /** How far apart two shades can be, out of 255, and still not be told apart at a glance. */
        const val FAINT = 12
    }
}
