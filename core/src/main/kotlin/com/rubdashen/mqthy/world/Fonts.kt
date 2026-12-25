package com.rubdashen.mqthy.world

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture.TextureFilter
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator.FreeTypeFontParameter
import com.badlogic.gdx.utils.Disposable
import kotlin.math.round

/**
 * One size of the screen's typeface.
 *
 * The face is monospace, so text is laid out by counting: every character is one [cell]
 * wide. That is what lets a source span — a line, a column and a length — be drawn as a
 * rectangle without measuring anything (see [SourceLayout]), and what lets a figure's
 * place on the stage be worked out without a font in sight (see [Staging]).
 */
internal class Face(
    private val font: BitmapFont,
    /** The size it was cut at, in pixels. */
    val size: Int,
) : Disposable {

    /** The width of one character, whichever character it is. */
    val cell: Float = font.data.getGlyph('0').xadvance.toFloat()

    /** How tall a capital or a digit is: most of what a figure wears is this tall. */
    val capHeight: Float = font.capHeight
    private val smallHeight: Float = font.xHeight

    // The corners of the strips a leaning glyph is cut into, kept from one frame to the next.
    private var strips = FloatArray(0)

    fun width(text: String): Float = text.length * cell

    /** Draws [text] from [x], with its capitals centred in the row that starts at [bottom] and is [height] tall. */
    fun draw(batch: Batch, text: String, x: Float, bottom: Float, height: Float, color: Color) {
        font.color = color
        font.draw(batch, text, round(x), round(bottom + (height + capHeight) / 2f))
    }

    /**
     * The same, with its small letters centred instead. A name written all in small
     * letters looks centred when those are: centred by its capitals, it looks low.
     */
    fun drawSmall(batch: Batch, text: String, x: Float, bottom: Float, height: Float, color: Color) {
        font.color = color
        font.draw(batch, text, round(x), round(bottom + (height - smallHeight) / 2f + capHeight))
    }

    /**
     * Draws [text] with its middle at the origin — of whatever transform the batch has,
     * which is how a figure's glyph is moved, turned and squashed.
     */
    fun drawCentred(batch: Batch, text: String, color: Color) {
        font.color = color
        font.draw(batch, text, -width(text) / 2f, capHeight / 2f)
    }

    /**
     * The same, with the top of [text] carried sideways by [lean] of its own height while
     * its baseline stays where it is: how a figure looks at something (§9.3). It is its
     * own height that counts, so that a small letter turns its head as far, for its size,
     * as a digit does.
     *
     * It is a bend and not a slant. How far a point is carried goes by the square of its
     * height, so the foot of a letter stands as it stood and only the top of it turns;
     * a plain slant would lean the whole letter, and reads as italics. A letter is one
     * flat picture, which cannot bend, so each is cut into [STRIPS] strips across and
     * every strip is carried over by a little more than the one below it.
     */
    fun drawLeaning(batch: Batch, text: String, color: Color, lean: Float) {
        if (lean == 0f) return drawCentred(batch, text, color)
        font.color = color
        val cache = font.cache
        cache.clear()
        cache.addText(text, -width(text) / 2f, capHeight / 2f)

        // A glyph's corners come as: bottom left, top left, top right, bottom right; each is x, y, colour, u, v.
        val foot = -capHeight / 2f
        var tallest = 0f
        for (page in 0 until font.regions.size) {
            val corners = cache.getVertices(page)
            for (glyph in 0 until cache.getVertexCount(page) step QUAD) {
                tallest = maxOf(tallest, corners[glyph + CORNER + 1] - foot)
            }
        }
        if (tallest <= 0f) return cache.draw(batch) // nothing of it stands above the line: there is no top to turn

        for (page in 0 until font.regions.size) {
            val count = cache.getVertexCount(page)
            if (count == 0) continue
            if (strips.size < count * STRIPS) strips = FloatArray(count * STRIPS)
            val corners = cache.getVertices(page)
            var into = 0
            for (glyph in 0 until count step QUAD) {
                val left = corners[glyph]
                val bottom = corners[glyph + 1]
                val tint = corners[glyph + 2]
                val top = corners[glyph + CORNER + 1]
                val right = corners[glyph + 2 * CORNER]
                val u = corners[glyph + 3]
                val v = corners[glyph + 4]
                val u2 = corners[glyph + 2 * CORNER + 3]
                val v2 = corners[glyph + CORNER + 4]
                for (strip in 0 until STRIPS) {
                    val low = strip / STRIPS.toFloat()
                    val high = (strip + 1) / STRIPS.toFloat()
                    val lowY = bottom + (top - bottom) * low
                    val highY = bottom + (top - bottom) * high
                    val lowV = v + (v2 - v) * low
                    val highV = v + (v2 - v) * high
                    val lowX = carried(lowY - foot, tallest, lean)
                    val highX = carried(highY - foot, tallest, lean)
                    into = corner(into, left + lowX, lowY, tint, u, lowV)
                    into = corner(into, left + highX, highY, tint, u, highV)
                    into = corner(into, right + highX, highY, tint, u2, highV)
                    into = corner(into, right + lowX, lowY, tint, u2, lowV)
                }
            }
            batch.draw(font.regions[page].texture, strips, 0, into)
        }
    }

    /**
     * How far sideways a point [height] above the baseline is carried, in a figure that
     * stands [tallest] above it and leans by [lean]: nothing at the baseline or under it.
     */
    private fun carried(height: Float, tallest: Float, lean: Float): Float {
        val up = (height / tallest).coerceIn(0f, 1f)
        return lean * tallest * up * up
    }

    private fun corner(into: Int, x: Float, y: Float, tint: Float, u: Float, v: Float): Int {
        strips[into] = x
        strips[into + 1] = y
        strips[into + 2] = tint
        strips[into + 3] = u
        strips[into + 4] = v
        return into + CORNER
    }

    override fun dispose() = font.dispose()

    private companion object {
        /** How many numbers a corner of a glyph is, and how many the four corners of one are. */
        const val CORNER = 5
        const val QUAD = 4 * CORNER

        /** How many strips a leaning glyph is cut into: enough that the bend shows no corners at the size a figure is. */
        const val STRIPS = 6
    }
}

/**
 * The sizes in use, all cut from one font file: Fira Code, for the code, the names, the
 * notes and what the figures in the world wear alike.
 *
 * It has the radical sign, the superscript digits and the arrow that §9.6's display
 * forms are written with (`³√5`, `2¹`, `√4 → 2`), which libGDX's built-in font does not.
 * Its ligatures go unused: the characters are drawn one to a cell, which is what lets a
 * span be found on the page by counting.
 *
 * The world's two faces are the size its figures are: [Build.BODY] is the one number
 * that says how big that is. The code side's three are whatever size the window and the
 * zoom call for (see [fit]), and are cut again when that changes.
 */
internal class Fonts : Disposable {

    private val generator = FreeTypeFontGenerator(Gdx.files.internal(FILE))

    /** What a figure wears (§9.3). */
    val figure: Face

    /** The line under a figure. */
    val small: Face

    /** The program's text, on its page. */
    lateinit var code: Face
        private set

    /** The name of the program's file. */
    lateinit var name: Face
        private set

    /** What is wrong with the program, when something is. */
    lateinit var note: Face
        private set

    init {
        val missing = SYMBOLS.filterNot { generator.hasGlyph(it.code) }
        if (missing.isNotEmpty()) Gdx.app.error("mqthy", "$FILE has no glyph for: $missing")
        figure = cut(Build.BODY.toInt(), moving = true)
        small = cut(15)
    }

    /**
     * Cuts the code side's faces at these sizes, in pixels — leaving alone any that is
     * that size already. It is to be called before they are first used.
     */
    fun fit(codeSize: Int, nameSize: Int, noteSize: Int) {
        code = if (this::code.isInitialized) refit(code, codeSize) else cut(codeSize)
        name = if (this::name.isInitialized) refit(name, nameSize) else cut(nameSize)
        note = if (this::note.isInitialized) refit(note, noteSize) else cut(noteSize)
    }

    private fun refit(face: Face, size: Int): Face {
        if (face.size == size) return face
        face.dispose()
        return cut(size)
    }

    override fun dispose() {
        figure.dispose()
        small.dispose()
        if (this::code.isInitialized) code.dispose()
        if (this::name.isInitialized) name.dispose()
        if (this::note.isInitialized) note.dispose()
        generator.dispose()
    }

    /**
     * A face of [pixels] size. Text that stands still is drawn on whole pixels and stays
     * crisp; text that is [moving] is scaled and turned and placed between pixels, so it
     * is drawn smoothed instead.
     */
    private fun cut(pixels: Int, moving: Boolean = false): Face {
        val font = generator.generateFont(
            FreeTypeFontParameter().apply {
                size = pixels
                characters = FreeTypeFontGenerator.DEFAULT_CHARS + SYMBOLS
                kerning = false
                if (moving) {
                    genMipMaps = true
                    minFilter = TextureFilter.MipMapLinearLinear
                    magFilter = TextureFilter.Linear
                }
            },
        )
        font.setUseIntegerPositions(!moving)
        // Every character is to sit in its own cell wherever a piece of text starts. Left to
        // itself the font would pull the first character of each piece over to the left edge
        // of its ink, and a line drawn a word at a time would come out unevenly spaced.
        font.setFixedWidthGlyphs(FreeTypeFontGenerator.DEFAULT_CHARS + SYMBOLS)
        return Face(font, pixels)
    }

    private companion object {
        const val FILE = "fonts/fira-code.ttf"

        /**
         * What the default character set (ASCII and Latin-1, which already has `·`, `×`,
         * `¹`, `²` and `³`) leaves out: the radical, the arrows, the ellipsis, and the
         * rest of the superscripts.
         */
        const val SYMBOLS = "√→←…—⁰⁴⁵⁶⁷⁸⁹⁻"
    }
}
