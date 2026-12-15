package com.rubdashen.mqthy

import com.rubdashen.mqthy.world.cut
import kotlin.math.floor
import kotlin.math.round

/** A rectangle of the window, in pixels from its bottom-left corner. */
internal class Box(val x: Float, val y: Float, val width: Float, val height: Float) {
    val right: Float get() = x + width
    val top: Float get() = y + height

    fun holds(px: Float, py: Float): Boolean = px >= x && px < right && py >= y && py < top

    override fun toString(): String = "${x.toInt()},${y.toInt()} ${width.toInt()}x${height.toInt()}"
}

/**
 * How big the interface is drawn.
 *
 * It was designed as one picture, 1839 by 1157, and every size in [Layout] is given in
 * the pixels of that picture. The window shows the picture at the largest scale at which
 * all of it fits, so a window of another shape has room to spare one way — for more of
 * the world beside the code, or for more lines of the code — and nothing is ever
 * stretched.
 *
 * Whatever is made to measure, the faces and the drawings, is made in whole pixels: that
 * is what keeps type and edges sharp at any size of window.
 */
internal class Scale private constructor(
    val width: Float,
    val height: Float,
    /** How many pixels of the window one pixel of the picture takes up. */
    val unit: Float,
) {
    constructor(width: Float, height: Float) :
        this(width, height, maxOf(SMALLEST, minOf(width / DRAWN_WIDTH, height / DRAWN_HEIGHT)))

    /** The same window, with everything [zoom] times the size: what the page is laid out in. */
    fun zoomed(zoom: Float): Scale = Scale(width, height, unit * zoom)

    /** A length of the picture, in whole pixels of the window, and never less than one. */
    fun of(length: Float): Float = maxOf(1f, round(length * unit))

    /** The sizes, in pixels, of the three faces the code panel is lettered in. */
    val code: Int get() = of(CODE).toInt()
    val name: Int get() = of(NAME).toInt()
    val note: Int get() = of(NOTE).toInt()

    companion object {
        const val DRAWN_WIDTH = 1839f
        const val DRAWN_HEIGHT = 1157f

        /** A window with no size at all, or one too small to read anything in, is drawn at this and overflows. */
        private const val SMALLEST = 0.2f

        // The page's type, the file name's, and the type a problem is told in.
        private const val CODE = 53f
        private const val NAME = 36.5f
        private const val NOTE = 26f
    }
}

/**
 * The page the program is written on: the line numbers down its side, the rule beside
 * them, and the text. Everything a line or a column of the text is placed by is here, so
 * that what is drawn and what a click lands on are worked out from the same numbers.
 */
internal class Page(
    val box: Box,
    /** The scale the page is drawn at: the window's, times the zoom. */
    scale: Scale,
    /** How many lines of text there are to number. */
    lines: Int,
    /** The width of one character of the text. */
    val cell: Float,
) {
    /** The height of one line of text. */
    val line: Float = scale.of(LINE)

    /** How many digits the line numbers have room for, and where the first of them goes. */
    val digits: Int = lines.toString().length
    val numbersLeft: Float = box.x + scale.of(NUMBERS_LEFT)

    // The text and the rule stop a little short of the bottom of the page, which is the
    // rounded bottom of the panel: nothing is to reach into its corners.
    private val foot: Float = minOf(scale.of(BOTTOM), box.height)

    /** The rule between the numbers and the text, from the top of the page down. */
    val rule = Box(numbersLeft + digits * cell + scale.of(RULE_GAP), box.y + foot, scale.of(RULE), box.height - foot)

    /** Where the text begins: the left edge of its first column, and the top of its first line. */
    val textLeft: Float = rule.right + scale.of(TEXT_GAP)
    val textTop: Float = box.top - scale.of(TOP)

    /** How many whole lines and whole columns of text are in view. */
    val rows: Int = maxOf(1, floor((textTop - box.y - foot) / line).toInt())
    val columns: Int = maxOf(1, floor((box.right - scale.of(TEXT_RIGHT) - textLeft) / cell).toInt())

    private companion object {
        const val LINE = 70f
        const val TOP = 5f
        const val BOTTOM = 6f
        const val NUMBERS_LEFT = 18f
        const val RULE_GAP = 25f
        const val RULE = 4.5f
        const val TEXT_GAP = 24f
        const val TEXT_RIGHT = 12f
    }
}

/**
 * Where everything is: the world, which is the whole window, and over its left side the
 * code panel — when the panel is [open].
 *
 * The panel has rounded corners and a little of the world showing all round it. Across
 * its top is a bar: the name of the program's file in its holder at one end; at the other
 * the minus and plus buttons, and then, after a gap, Run and the button that closes the
 * panel. Under the bar is the page. Only when something is wrong is there anything more:
 * a few lines under the page, saying what.
 *
 * Closed, the panel is not there at all: the world has the whole window, and in its
 * corner is the one round button that brings the panel back.
 *
 * The page is drawn at the [zoom] the minus and plus buttons set, and nothing else is:
 * the buttons are to stay where they are while they are pressed.
 *
 * It is worked out once a frame and kept, so that what is drawn and what a click lands on
 * are the same rectangles. It is arithmetic on sizes handed in from outside, and knows
 * nothing of fonts or of drawings beyond how wide a character is.
 */
internal class Layout(
    scale: Scale,
    /** How big the page is shown, against the size it was drawn at. */
    zoom: Float,
    /** The code panel is there. */
    val open: Boolean,
    /** How many lines of text the page holds. */
    lines: Int,
    /** The name of the program's file. */
    file: String,
    /** What is wrong, if anything is. */
    problem: String?,
    /** The width of one character of the page's type — at its zoom — of the file name's, and of the problem's. */
    codeCell: Float,
    nameCell: Float,
    noteCell: Float,
) {
    val unit: Float = scale.unit

    /** The code panel: down the left of the window, with a margin of the world all round it. */
    val panel = Box(
        scale.of(PANEL_LEFT),
        scale.of(PANEL_BOTTOM),
        scale.of(PANEL_WIDTH),
        maxOf(0f, scale.height - scale.of(PANEL_TOP) - scale.of(PANEL_BOTTOM)),
    )

    /**
     * Where the world is played: all of the window, when the panel is closed; and beside
     * the panel when it is open, so that nothing happens behind it.
     */
    val world: Box =
        if (open) Box(panel.right, 0f, maxOf(0f, scale.width - panel.right), scale.height)
        else Box(0f, 0f, scale.width, scale.height)

    /** Across the top of the panel. */
    val bar = Box(panel.x, panel.top - scale.of(BAR), panel.width, scale.of(BAR))

    /**
     * The panel's rounded corners. Each end of the bar is a drawing [corner] wide and as
     * tall as the bar; each bottom corner of the panel is one [corner] wide and [foot] tall.
     */
    val corner: Float = round(bar.height * Atlas.TAB_LEFT.width / Atlas.TAB_LEFT.height)
    val foot: Float = round(bar.height * Atlas.PANEL_BOTTOM_LEFT.height / Atlas.TAB_LEFT.height)

    /**
     * The buttons, from the right: the one that closes the panel, and Run; then — after a
     * gap, so that the one is not pressed for the other — plus and minus, side by side.
     * These are where a click on each counts.
     */
    val close: Box = button(panel.right - scale.of(BAR_END), scale)
    val run: Box = button(close.x - scale.of(RUN_GAP), scale)
    val plus: Box = button(run.x - scale.of(ZOOM_GAP), scale)
    val minus: Box = button(plus.x - scale.of(ZOOMS_APART), scale)

    /** The drawings of the buttons, which are bigger than the buttons by the shadows they cast. */
    val closeDrawing: Box = drawing(close, Atlas.CLOSE, Atlas.DISC_FACE)
    val runDrawing: Box = drawing(run, Atlas.RUN, Atlas.RUN_FACE)
    val plusDrawing: Box = drawing(plus, Atlas.PLUS, Atlas.ROUND_FACE)
    val minusDrawing: Box = drawing(minus, Atlas.MINUS, Atlas.ROUND_FACE)

    /** The button that brings a closed panel back: in the top corner of the window, and bigger than the rest. */
    val mathy: Box = scale.of(MATHY).let { side ->
        Box(scale.of(MATHY_LEFT), scale.height - scale.of(MATHY_TOP) - side, side, side)
    }
    val mathyDrawing: Box = drawing(mathy, Atlas.MATHY, Atlas.DISC_FACE)

    /** The name of the program's file — as much of it as there is room for before the buttons. */
    val name: String

    /** Where the name is lettered from. */
    val nameX: Float

    /** What holds it: the icon and the name, in a box just wide enough for the two. */
    val holder: Box
    val icon: Box

    /** The width of each of the holder's rounded ends; what is between them stretches. */
    val cap: Float

    init {
        val height = scale.of(HOLDER)
        val x = panel.x + scale.of(HOLDER_LEFT)
        val y = bar.y + round((bar.height - height) / 2f)
        val side = scale.of(ICON)
        val inset = scale.of(NAME_INSET)

        icon = Box(x + scale.of(ICON_INSET), y + round((height - side) / 2f), side, side)
        nameX = icon.right + scale.of(NAME_GAP)
        name = cut(file, floor((minus.x - scale.of(HOLDER_GAP) - inset - nameX) / nameCell).toInt())
        holder = Box(x, y, nameX + name.length * nameCell + inset - x, height)
        cap = round(height * Atlas.HOLDER_LEFT.width / Atlas.HOLDER_LEFT.height)
    }

    /** The height of one line of what is wrong, and where each begins. */
    val noteLine: Float = scale.of(NOTE_LINE)
    val noticeX: Float = panel.x + scale.of(NOTE_SIDE)

    /** What is wrong, on as many lines as it takes — though no more than a few. */
    val noticeLines: List<String> =
        if (problem == null) emptyList()
        else few(problem, floor((panel.width - 2 * scale.of(NOTE_SIDE)) / noteCell).toInt())

    /** Where that is said: along the bottom of the panel, and not there at all when nothing is wrong. */
    val notice: Box? =
        if (noticeLines.isEmpty()) null
        else Box(panel.x, panel.y, panel.width, noticeLines.size * noteLine + 2 * scale.of(NOTE_EDGE))

    /** Where the first line of it goes: each line after is one [noteLine] lower. */
    val noticeTop: Float = (notice?.top ?: panel.y) - scale.of(NOTE_EDGE)

    /** Under the bar, and over whatever is wrong: the page, at its zoom. */
    val page: Page = (notice?.top ?: panel.y).let { bottom ->
        Page(Box(panel.x, bottom, panel.width, maxOf(0f, bar.y - bottom)), scale.zoomed(zoom), lines, codeCell)
    }

    /** The sizes the drawings are wanted at, for all of this to be drawn pixel for pixel. */
    val drawings = Sizes(
        icon = icon.width.toInt(),
        run = runDrawing.width.toInt(),
        roundWidth = plusDrawing.width.toInt(),
        roundHeight = plusDrawing.height.toInt(),
        closeWidth = closeDrawing.width.toInt(),
        closeHeight = closeDrawing.height.toInt(),
        mathyWidth = mathyDrawing.width.toInt(),
        mathyHeight = mathyDrawing.height.toInt(),
        cap = cap.toInt(),
        holder = holder.height.toInt(),
        corner = corner.toInt(),
        bar = bar.height.toInt(),
        foot = foot.toInt(),
    )

    /** A button of the bar whose right edge is at [right], in the middle of the bar up and down. */
    private fun button(right: Float, scale: Scale): Box {
        val side = scale.of(BUTTON)
        return Box(right - side, bar.y + round((bar.height - side) / 2f), side, side)
    }

    /**
     * Where the drawing of a button goes, for the button itself to be at [face]: the
     * drawing is [region] in the atlas, and the button is [inside] that.
     */
    private fun drawing(face: Box, region: Region, inside: Region): Box {
        val each = face.width / inside.width
        val width = round(region.width * each)
        val height = round(region.height * each)
        return Box(face.x - round(inside.x * each), face.top + round(inside.y * each) - height, width, height)
    }

    /** [text] on lines of [columns] characters: a few of them at most, the last trailing off if it would take more. */
    private fun few(text: String, columns: Int): List<String> {
        val lines = wrap(text, columns)
        if (lines.size <= MOST_NOTES) return lines
        // The last line goes on into what would have been the next, and is cut off where it runs out of room.
        return lines.take(MOST_NOTES - 1) + cut(lines[MOST_NOTES - 1] + " " + lines[MOST_NOTES], columns)
    }

    private companion object {
        // All of these are sizes in the picture the interface was designed as: see Scale.

        // The panel: how far in from the left, the top and the bottom of the window it is,
        // and how wide. However wide the window, the panel is this wide and the world has the rest.
        const val PANEL_LEFT = 18f
        const val PANEL_TOP = 21f
        const val PANEL_BOTTOM = 22f
        const val PANEL_WIDTH = 959f

        const val BAR = 114f

        // The holder of the file's name: its height, how far in from the panel's edge it
        // starts, and what is inside it — a gap, the icon, a gap, the name, a gap.
        const val HOLDER = 82f
        const val HOLDER_LEFT = 26f
        const val ICON_INSET = 24f
        const val ICON = 44f
        const val NAME_GAP = 24f
        const val NAME_INSET = 21f

        /** The side of each button of the bar, as much as can be pressed of it: the shadow is not part of it. */
        const val BUTTON = 73f

        /** How far in from the end of the bar the last button is, and the space between it and Run. */
        const val BAR_END = 15f
        const val RUN_GAP = 17f

        /** The space between the plus button and Run, and between minus and plus. */
        const val ZOOM_GAP = 62f
        const val ZOOMS_APART = 13f

        /** The least space left clear between the holder and the minus button. */
        const val HOLDER_GAP = 24f

        // The button of a closed panel: its side, and how far in from the left and the top of the window.
        const val MATHY = 111f
        const val MATHY_LEFT = 32f
        const val MATHY_TOP = 28f

        // What is wrong: the height of a line of it, the space at its sides, and above and below.
        const val NOTE_LINE = 38f
        const val NOTE_SIDE = 20f
        const val NOTE_EDGE = 14f

        /** The most lines a problem is told in. */
        const val MOST_NOTES = 4
    }
}

/**
 * [text] on as many lines as it takes for none to be longer than [columns]. A word is
 * kept whole, unless it is longer than a whole line.
 */
internal fun wrap(text: String, columns: Int): List<String> {
    if (columns <= 0) return emptyList()
    val lines = ArrayList<String>()
    val line = StringBuilder()
    for (word in text.split(' ')) {
        if (word.isEmpty()) continue
        if (line.isNotEmpty() && line.length + 1 + word.length > columns) {
            lines += line.toString()
            line.clear()
        }
        // Only a word with a line to itself can still be too long for it.
        var rest = word
        while (rest.length > columns) {
            lines += rest.take(columns)
            rest = rest.drop(columns)
        }
        if (line.isNotEmpty()) line.append(' ')
        line.append(rest)
    }
    if (line.isNotEmpty()) lines += line.toString()
    return lines
}
