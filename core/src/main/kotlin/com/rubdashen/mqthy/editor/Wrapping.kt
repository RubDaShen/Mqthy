package com.rubdashen.mqthy.editor

import com.rubdashen.mqthy.world.Segment

/**
 * One row of the page: the part of one line of text that is shown on it, from column
 * [start] up to [end] of the line. A line that fits on the page is one row; a longer one
 * goes on onto as many more as it takes, and only the [last] of them ends where it does.
 */
data class Row(val line: Int, val start: Int, val end: Int, val last: Boolean) {
    /**
     * The farthest along this row that the caret can be and still be shown on it: the
     * end of the line, on its last row; on any other, just before the break — the break
     * itself being where the next row begins.
     */
    val farthest: Int get() = if (last) end else end - 1
}

/** A place on the page: a row, and a column counted from where that row begins. */
data class Place(val row: Int, val column: Int)

/** The part of a run of cells that falls on one row: from column [from] up to [to] of the row. */
data class Piece(val row: Int, val from: Int, val to: Int)

/**
 * Text as the page shows it: each line on as many rows as it takes for none to be wider
 * than [columns].
 *
 * A line is broken after a space, which stays at the end of the row it breaks — where
 * it may stand one cell past the edge, being nothing to see. A word too long for a row of
 * its own is broken where the row runs out. Every row a line goes on onto starts at the
 * left edge of the page, as in most editors.
 *
 * Each place in the text is shown in exactly one place on the page: the place a line is
 * broken at belongs to the row after the break.
 */
class Wrapping(text: String, columns: Int) {

    /** The most characters a row holds; never fewer than one. */
    val columns: Int = maxOf(1, columns)

    /** Every row of the page, top to bottom. */
    val rows: List<Row>

    // The row each line begins on.
    private val firsts: IntArray

    init {
        val lines = text.split(NEWLINE)
        val rows = ArrayList<Row>()
        firsts = IntArray(lines.size)
        for ((index, line) in lines.withIndex()) {
            firsts[index] = rows.size
            var start = 0
            while (line.length - start > this.columns) {
                // The last space there is room for, the one just past the edge included — it
                // can stand there unseen — or else as much of the word as will fit.
                val space = line.lastIndexOf(' ', start + this.columns)
                val end = if (space >= start) space + 1 else start + this.columns
                rows += Row(index, start, end, last = false)
                start = end
            }
            rows += Row(index, start, line.length, last = true)
        }
        this.rows = rows
    }

    /** The rows [line] is shown on. */
    fun rowsOf(line: Int): IntRange {
        val at = line.coerceIn(0, firsts.lastIndex)
        return firsts[at] until if (at < firsts.lastIndex) firsts[at + 1] else rows.size
    }

    /** Where [column] of [line] is shown. */
    fun placeOf(line: Int, column: Int): Place {
        val range = rowsOf(line)
        // The first row that has not ended by then; the last one has the rest of the line, and its end.
        val index = range.firstOrNull { column < rows[it].end } ?: range.last
        return Place(index, column - rows[index].start)
    }

    /**
     * The cells of [segment], row by row, as many rows as it takes in. A line's last row
     * goes on past its end, for a selection to take in the line break after it.
     */
    fun pieces(segment: Segment): List<Piece> {
        val pieces = ArrayList<Piece>()
        for (index in rowsOf(segment.line)) {
            val row = rows[index]
            val from = maxOf(segment.startColumn, row.start)
            val to = if (row.last) segment.endColumn else minOf(segment.endColumn, row.end)
            if (from < to) pieces += Piece(index, from - row.start, to - row.start)
        }
        return pieces
    }

    /**
     * The first row of a view [rows] tall that has [column] of [line] in its middle, or as
     * near as the text allows: a text that fits is never scrolled at all.
     */
    fun centredOn(line: Int, column: Int, rows: Int): Int =
        (placeOf(line, column).row - rows / 2).coerceIn(0, maxOf(0, this.rows.size - rows))

    private companion object {
        // Built from its code so that this file holds no escape sequences.
        val NEWLINE = Char(10)
    }
}

/** The part of the page in view: the rows from [firstRow] on, as many as there is room for. */
data class View(val firstRow: Int) {

    /**
     * This view, moved no further than it takes to have [row] in it when [rows] show at
     * once. It is what following a caret needs: a view that stays put while the caret is
     * in sight, and never jumps to centre it.
     */
    fun revealing(row: Int, rows: Int): View = View(
        maxOf(
            0,
            when {
                row < firstRow -> row
                row >= firstRow + rows -> row - rows + 1
                else -> firstRow
            },
        ),
    )

    /** This view, moved down by [by] rows — up, when negative — as far as a page of [total] rows allows. */
    fun scrolled(by: Int, total: Int, rows: Int): View = View((firstRow + by).coerceIn(0, maxOf(0, total - rows)))
}
