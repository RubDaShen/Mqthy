package com.rubdashen.mqthy

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.Texture.TextureFilter
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.PixmapTextureData
import com.badlogic.gdx.utils.Disposable
import kotlin.math.round

/** Where each drawing is in the sprite atlas: its left and top edges, its width and its height. */
internal object Atlas {
    const val FILE = "textures/mqthy-sprites.png"

    val ICON = Region(0, 0, 250, 250)

    /** The Run button, with the shadow it casts. */
    val RUN = Region(0, 253, 300, 300)

    /** The button itself inside that drawing, counted from the drawing's own corner: the shadow is what is left over. */
    val RUN_FACE = Region(8, 1, 284, 284)

    /** The plus and minus buttons, with their shadows. */
    val PLUS = Region(303, 253, 302, 301)
    val MINUS = Region(608, 253, 302, 301)

    /** Either of those buttons itself, inside its drawing: a disc. */
    val ROUND_FACE = Region(10, 1, 282, 282)

    /** The button that closes the code panel, and the one that brings it back; with their shadows. */
    val CLOSE = Region(303, 556, 300, 299)
    val MATHY = Region(606, 556, 300, 299)

    /** Either of those buttons itself, inside its drawing: a disc again, a little smaller. */
    val DISC_FACE = Region(10, 1, 280, 280)

    /** The holder of the file's name, in three: its two rounded ends, and a middle to be stretched between them. */
    val HOLDER_LEFT = Region(0, 556, 61, 285)
    val HOLDER_MIDDLE = Region(64, 556, 100, 285)
    val HOLDER_RIGHT = Region(167, 556, 61, 285)

    /**
     * The two ends of the bar across the top of the code panel, each with one corner
     * rounded off: as tall as the bar, and as wide as the rounding. Between them the bar is
     * plain, and filled in.
     */
    val TAB_LEFT = Region(253, 0, 55, 213)
    val TAB_RIGHT = Region(311, 0, 55, 213)

    /** The panel's two bottom corners, rounded off: the rest of the panel is plain too. */
    val PANEL_BOTTOM_LEFT = Region(369, 0, 55, 54)
    val PANEL_BOTTOM_RIGHT = Region(427, 0, 55, 54)

    /** A plain white square, to be stretched and tinted into any rectangle. */
    val WHITE = Region(0, 844, 100, 100)
}

/**
 * The sizes, in pixels, the drawings are wanted at: the side of the icon and of the Run
 * button's drawing; the width and height of the drawings of the plus and minus buttons,
 * of the button that closes the panel and of the one that opens it; the holder's height
 * with the width of each of its ends; and for the panel, the width of a [corner], the
 * height of the [bar] and the height of a bottom corner, its [foot].
 */
internal data class Sizes(
    val icon: Int,
    val run: Int,
    val roundWidth: Int,
    val roundHeight: Int,
    val closeWidth: Int,
    val closeHeight: Int,
    val mathyWidth: Int,
    val mathyHeight: Int,
    val cap: Int,
    val holder: Int,
    val corner: Int,
    val bar: Int,
    val foot: Int,
)

/**
 * The drawings of the code panel — its rounded corners, the icon, the buttons, the holder
 * of the file's name — at the sizes the window shows them at.
 *
 * In the atlas they are several times bigger than they are ever drawn. They are not
 * handed to the graphics card to be shrunk afresh every frame: each is made the size it
 * is wanted, once, by averaging (see [Raster.resampled]), and from then on is drawn pixel
 * for pixel, as sharp as it can be. A window of another size has them made again.
 */
internal class Sprites : Disposable {

    private val atlas: Raster = read(Gdx.files.internal(Atlas.FILE))

    // Every drawing at its present size, side by side on one sheet.
    private var sheet: Texture? = null
    private var pixels: Pixmap? = null

    // The sizes they were last made at.
    private var made: Sizes? = null

    lateinit var icon: TextureRegion
        private set
    lateinit var run: TextureRegion
        private set
    lateinit var plus: TextureRegion
        private set
    lateinit var minus: TextureRegion
        private set
    lateinit var close: TextureRegion
        private set
    lateinit var mathy: TextureRegion
        private set
    lateinit var holderLeft: TextureRegion
        private set
    lateinit var holderMiddle: TextureRegion
        private set
    lateinit var holderRight: TextureRegion
        private set

    /** The two ends of the bar, as tall as the bar is. */
    lateinit var tabLeft: TextureRegion
        private set
    lateinit var tabRight: TextureRegion
        private set

    /** The panel's two bottom corners, in the colour of the page. */
    lateinit var pageLeft: TextureRegion
        private set
    lateinit var pageRight: TextureRegion
        private set

    /**
     * The same two corners in the colour of the bar, for when the bottom of the panel is
     * taken up with what is wrong: they are the rounded corners of the bar's ends, upside
     * down. [turned] is how tall they are.
     */
    lateinit var barLeft: TextureRegion
        private set
    lateinit var barRight: TextureRegion
        private set
    var turned = 0
        private set

    private lateinit var white: TextureRegion

    /** Makes the drawings these [sizes]. Does nothing when they are those sizes already. */
    fun fit(sizes: Sizes) {
        if (sizes == made) return
        made = sizes
        fun atLeastOne(size: Int) = maxOf(1, size)
        val corner = atLeastOne(sizes.corner)
        val bar = atLeastOne(sizes.bar)
        val holder = atLeastOne(sizes.holder)

        // The middle of the holder is the same all the way across, and the white square the
        // same all over: a few pixels of each are as good as any number.
        val pieces = listOf(
            atlas.resampled(Atlas.ICON, atLeastOne(sizes.icon), atLeastOne(sizes.icon)),
            atlas.resampled(Atlas.RUN, atLeastOne(sizes.run), atLeastOne(sizes.run)),
            atlas.resampled(Atlas.PLUS, atLeastOne(sizes.roundWidth), atLeastOne(sizes.roundHeight)),
            atlas.resampled(Atlas.MINUS, atLeastOne(sizes.roundWidth), atLeastOne(sizes.roundHeight)),
            atlas.resampled(Atlas.CLOSE, atLeastOne(sizes.closeWidth), atLeastOne(sizes.closeHeight)),
            atlas.resampled(Atlas.MATHY, atLeastOne(sizes.mathyWidth), atLeastOne(sizes.mathyHeight)),
            atlas.resampled(Atlas.HOLDER_LEFT, atLeastOne(sizes.cap), holder),
            atlas.resampled(Atlas.HOLDER_MIDDLE, PLAIN, holder),
            atlas.resampled(Atlas.HOLDER_RIGHT, atLeastOne(sizes.cap), holder),
            atlas.resampled(Atlas.TAB_LEFT, corner, bar),
            atlas.resampled(Atlas.TAB_RIGHT, corner, bar),
            atlas.resampled(Atlas.PANEL_BOTTOM_LEFT, corner, atLeastOne(sizes.foot)),
            atlas.resampled(Atlas.PANEL_BOTTOM_RIGHT, corner, atLeastOne(sizes.foot)),
            atlas.resampled(Atlas.WHITE, PLAIN, PLAIN),
        )

        val pixmap = Pixmap(pieces.sumOf { it.width + GAP }, pieces.maxOf { it.height }, Pixmap.Format.RGBA8888)
        pixmap.blending = Pixmap.Blending.None
        val lefts = ArrayList<Int>()
        var left = 0
        for (piece in pieces) {
            for (y in 0 until piece.height) for (x in 0 until piece.width) pixmap.drawPixel(left + x, y, piece[x, y])
            lefts += left
            left += piece.width + GAP
        }

        sheet?.dispose()
        pixels?.dispose()
        pixels = pixmap
        // The sheet keeps its pixels, so that it can be given back to a graphics card that
        // has lost it — which is what happens to a phone's when the app is put aside.
        val texture = Texture(PixmapTextureData(pixmap, null, false, false, true))
        // Pixel for pixel: nothing is drawn at any size but its own.
        texture.setFilter(TextureFilter.Nearest, TextureFilter.Nearest)
        sheet = texture

        // What is going to be stretched is taken from a pixel inside its edges, so that
        // nothing from beside it on the sheet can be drawn into it.
        fun region(index: Int, insetX: Int = 0, insetY: Int = 0): TextureRegion {
            val width = pieces[index].width - 2 * insetX
            val height = pieces[index].height - 2 * insetY
            return TextureRegion(texture, lefts[index] + insetX, insetY, width, height)
        }
        icon = region(0)
        run = region(1)
        plus = region(2)
        minus = region(3)
        close = region(4)
        mathy = region(5)
        holderLeft = region(6)
        holderMiddle = region(7, insetX = 1)
        holderRight = region(8)
        tabLeft = region(9)
        tabRight = region(10)
        pageLeft = region(11)
        pageRight = region(12)
        white = region(13, insetX = 1, insetY = 1)

        // The rounding of each end of the bar is in its top rows, as many as it is wide:
        // those rows, upside down, are a bottom corner of the same colour.
        turned = minOf(corner, bar)
        barLeft = TextureRegion(texture, lefts[9], 0, corner, turned).apply { flip(false, true) }
        barRight = TextureRegion(texture, lefts[10], 0, corner, turned).apply { flip(false, true) }
    }

    /** A filled rectangle of [color], on whole pixels. Only between the batch's `begin` and `end`. */
    fun fill(batch: Batch, x: Float, y: Float, width: Float, height: Float, color: Color) {
        if (width <= 0f || height <= 0f) return
        val left = round(x)
        val bottom = round(y)
        batch.color = color
        batch.draw(white, left, bottom, round(x + width) - left, round(y + height) - bottom)
        batch.color = Color.WHITE
    }

    fun fill(batch: Batch, box: Box, color: Color) = fill(batch, box.x, box.y, box.width, box.height, color)

    override fun dispose() {
        sheet?.dispose()
        pixels?.dispose()
    }

    private companion object {
        /** How many pixels across a drawing that is the same all the way across is kept at. */
        const val PLAIN = 4

        /** The clear space between two drawings on the sheet. */
        const val GAP = 1

        private const val BYTE = 0xff

        /** The picture in [file], as numbers. */
        fun read(file: FileHandle): Raster {
            var pixmap = Pixmap(file)
            if (pixmap.format != Pixmap.Format.RGBA8888) {
                // Whatever it was saved as, four bytes to a pixel is what is counted in below.
                val converted = Pixmap(pixmap.width, pixmap.height, Pixmap.Format.RGBA8888)
                converted.blending = Pixmap.Blending.None
                converted.drawPixmap(pixmap, 0, 0)
                pixmap.dispose()
                pixmap = converted
            }
            val bytes = pixmap.pixels
            val raster = Raster(pixmap.width, pixmap.height)
            for (index in raster.pixels.indices) {
                val at = index * 4
                raster.pixels[index] = ((bytes.get(at).toInt() and BYTE) shl 24) or
                    ((bytes.get(at + 1).toInt() and BYTE) shl 16) or
                    ((bytes.get(at + 2).toInt() and BYTE) shl 8) or
                    (bytes.get(at + 3).toInt() and BYTE)
            }
            pixmap.dispose()
            return raster
        }
    }
}
