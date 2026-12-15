package com.rubdashen.mqthy.editor

import com.rubdashen.mqthy.world.Segment
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random

/** Text as the page shows it: long lines wrapped onto more rows, each starting at the left edge. */
class WrappingTest {

    /** The acceptance program's long line: 65 characters, with spaces at 3, 5, 7, 30, 40 and 54. */
    private val long = "val e = multiply(root(value=2, index=2), root(value=2, index=2));"

    /** What each row shows, in order. */
    private fun shown(text: String, columns: Int): List<String> {
        val lines = text.split(Char(10))
        return Wrapping(text, columns).rows.map { lines[it.line].substring(it.start, it.end) }
    }

    // ---------------------------------------------------------------- the rows

    @Test
    fun `a line that fits is one row`() {
        val wrapping = Wrapping("val a = 3;", 24)
        assertEquals(listOf(Row(0, 0, 10, last = true)), wrapping.rows)
        // To the very last column.
        assertEquals(listOf("abcd"), shown("abcd", 4))
    }

    @Test
    fun `a long line is broken after the last space there is room for`() {
        assertEquals(
            listOf("val e = ", "multiply(root(value=2, ", "index=2), root(value=2, ", "index=2));"),
            shown(long, 28),
        )
        assertEquals(
            listOf(
                Row(0, 0, 8, last = false), Row(0, 8, 31, last = false),
                Row(0, 31, 55, last = false), Row(0, 55, 65, last = true),
            ),
            Wrapping(long, 28).rows,
        )
        // At 24 columns the same, the third row just filling the page with its space.
        assertEquals(shown(long, 28), shown(long, 24))
        // Wide enough for all of it but the last word, and for all of it.
        assertEquals(listOf("val e = multiply(root(value=2, index=2), root(value=2, ", "index=2));"), shown(long, 55))
        assertEquals(listOf(long), shown(long, 65))
    }

    @Test
    fun `a space just past the edge stays with the row it ends`() {
        // Nothing of it is to be seen, so it may stand one cell beyond the page.
        assertEquals(listOf("abcd ", "efgh"), shown("abcd efgh", 4))
        assertEquals(Row(0, 0, 5, last = false), Wrapping("abcd efgh", 4).rows.first())
    }

    @Test
    fun `a word too long for a row of its own is broken where the row runs out`() {
        assertEquals(listOf("abcd", "efgh", "ij"), shown("abcdefghij", 4))
        // Before it and after it, the words around it are kept whole.
        assertEquals(listOf("to ", "abcd", "efgh", "ij k"), shown("to abcdefghij k", 4))
        // Every row of a page one column wide is one character.
        assertEquals(listOf("a", "b", "c"), shown("abc", 1))
    }

    @Test
    fun `every line has a row, an empty one too`() {
        assertEquals(listOf(Row(0, 0, 0, last = true)), Wrapping("", 10).rows)
        assertEquals(listOf("a", "", "b"), shown("a" + Char(10) + Char(10) + "b", 10))
        // And a page with no room at all still has a column.
        assertEquals(1, Wrapping("abc", 0).columns)
        assertEquals(listOf("a", "b", "c"), shown("abc", -5))
    }

    @Test
    fun `each line's rows follow on from the rows before`() {
        val text = "val a = 3;" + Char(10) + long + Char(10) + "val b = 4;"
        val wrapping = Wrapping(text, 28)
        assertEquals(0..0, wrapping.rowsOf(0))
        assertEquals(1..4, wrapping.rowsOf(1))
        assertEquals(5..5, wrapping.rowsOf(2))
        // Past either end is the nearest end.
        assertEquals(0..0, wrapping.rowsOf(-1))
        assertEquals(5..5, wrapping.rowsOf(9))
        assertEquals(listOf(0, 1, 1, 1, 1, 2), wrapping.rows.map { it.line })
    }

    // -------------------------------------------------------------- the places

    @Test
    fun `a place is shown on the row it falls in, and a break belongs to the row after it`() {
        val wrapping = Wrapping(long, 28)
        assertEquals(Place(0, 0), wrapping.placeOf(0, 0))
        assertEquals(Place(0, 7), wrapping.placeOf(0, 7))
        // Where the line is broken is where the next row begins.
        assertEquals(Place(1, 0), wrapping.placeOf(0, 8))
        assertEquals(Place(1, 22), wrapping.placeOf(0, 30))
        assertEquals(Place(2, 0), wrapping.placeOf(0, 31))
        // The end of the line is at the end of its last row.
        assertEquals(Place(3, 10), wrapping.placeOf(0, 65))
    }

    @Test
    fun `the farthest the caret goes along a row is before its break, or at the end of the line`() {
        val rows = Wrapping(long, 28).rows
        assertEquals(listOf(7, 30, 54, 65), rows.map { it.farthest })
        // Which is to say, on the row itself.
        val wrapping = Wrapping(long, 28)
        for ((index, row) in rows.withIndex()) assertEquals(index, wrapping.placeOf(0, row.farthest).row)
    }

    // -------------------------------------------------------------- the pieces

    @Test
    fun `cells that run past a break are shown on both rows`() {
        val wrapping = Wrapping(long, 28)
        // The first `root(value=2, index=2)`: from column 17 to 39.
        assertEquals(listOf(Piece(1, 9, 23), Piece(2, 0, 8)), wrapping.pieces(Segment(0, 17, 39)))
        // Within one row.
        assertEquals(listOf(Piece(1, 0, 8)), wrapping.pieces(Segment(0, 8, 16)))
        // The whole line, row by row.
        assertEquals(
            listOf(Piece(0, 0, 8), Piece(1, 0, 23), Piece(2, 0, 24), Piece(3, 0, 10)),
            wrapping.pieces(Segment(0, 0, 65)),
        )
        // Nothing is nothing.
        assertTrue(wrapping.pieces(Segment(0, 20, 20)).isEmpty())
    }

    @Test
    fun `a line's last row goes on past its end`() {
        // A selection takes in the line break with one cell more; an error at the very end has one cell.
        val wrapping = Wrapping(long, 28)
        assertEquals(listOf(Piece(3, 5, 11)), wrapping.pieces(Segment(0, 60, 66)))
        assertEquals(listOf(Piece(3, 10, 11)), wrapping.pieces(Segment(0, 65, 66)))
        // But no other row does.
        assertEquals(listOf(Piece(0, 4, 8), Piece(1, 0, 2)), wrapping.pieces(Segment(0, 4, 10)))
    }

    // ------------------------------------------------------------ the view on it

    @Test
    fun `what is being played is put in the middle of the view, as near as the text allows`() {
        val text = (1..30).joinToString(Char(10).toString()) { "val x$it = $it;" }
        val wrapping = Wrapping(text, 28)
        // Near the top there is nothing above to scroll to, at the bottom nothing below.
        assertEquals(0, wrapping.centredOn(2, 0, rows = 8))
        assertEquals(11, wrapping.centredOn(15, 0, rows = 8))
        assertEquals(22, wrapping.centredOn(29, 0, rows = 8))
        // A text that fits is never scrolled.
        assertEquals(0, Wrapping(long, 28).centredOn(0, 60, rows = 8))
        // A long line's rows count as rows: its third is the middle of a view from its second,
        // and the line after it is four rows down.
        val wrapped = Wrapping(long + Char(10) + text, 28)
        assertEquals(1, wrapped.centredOn(0, 40, rows = 2))
        assertEquals(3, wrapped.centredOn(1, 0, rows = 2))
    }

    @Test
    fun `a view stays put while the row is in sight, and moves no further than it takes to show it`() {
        val view = View(10)
        for (row in 10..17) assertEquals(view, view.revealing(row, rows = 8))
        assertEquals(View(9), view.revealing(9, rows = 8))
        assertEquals(View(0), view.revealing(0, rows = 8))
        assertEquals(View(11), view.revealing(18, rows = 8))
        assertEquals(View(23), view.revealing(30, rows = 8))
        assertEquals(View(0), View(0).revealing(-3, rows = 8))
    }

    @Test
    fun `a view scrolls by rows and stops at the ends of the page`() {
        val view = View(5)
        assertEquals(View(8), view.scrolled(3, total = 30, rows = 8))
        assertEquals(View(2), view.scrolled(-3, total = 30, rows = 8))
        assertEquals(View(0), view.scrolled(-99, total = 30, rows = 8))
        // The last row never goes above the bottom of the view.
        assertEquals(View(22), view.scrolled(99, total = 30, rows = 8))
        // A page that fits does not scroll at all.
        assertEquals(View(0), view.scrolled(4, total = 6, rows = 8))
    }

    // ------------------------------------------------------------ whatever it is

    @Test
    fun `whatever the text and the width, every character is on one row, in order, and no row is too wide`() {
        val random = Random(1_732_050_807L)
        val words = listOf("val", "x", "=", "add(", "1,", "root(value=2,", "index=2)", ");", "multiplyMultiply", "")
        repeat(1_500) {
            fun word() = words[random.nextInt(words.size)] + " ".repeat(random.nextInt(3))
            val lines = List(1 + random.nextInt(4)) { (0 until random.nextInt(14)).joinToString("") { word() } }
            val columns = 1 + random.nextInt(30)
            val wrapping = Wrapping(lines.joinToString(Char(10).toString()), columns)
            for ((index, line) in lines.withIndex()) {
                val rows = wrapping.rowsOf(index).map { wrapping.rows[it] }
                val context = "'$line' in $columns"
                // From the start of the line to its end, each row starting where the one before ended.
                assertEquals(0, rows.first().start, context)
                assertEquals(line.length, rows.last().end, context)
                rows.zipWithNext { one, next -> assertEquals(one.end, next.start, context) }
                // Only the last row ends where the line does.
                assertTrue(rows.last().last, context)
                assertEquals(1, rows.count { it.last }, context)
                for (row in rows) {
                    assertEquals(index, row.line, context)
                    val width = row.end - row.start
                    // No wider than the page, but for a space standing just past it.
                    assertTrue(width <= columns || (width == columns + 1 && line[row.end - 1] == ' '), "$context: $row")
                    if (row.last) continue
                    assertTrue(width > 0, "$context: $row")
                    // As far as the row could reach, the space just past its edge included.
                    val reach = minOf(line.length, row.start + columns + 1)
                    if (line[row.end - 1] == ' ') {
                        // Broken after a space: the last there was room for.
                        assertFalse(' ' in line.substring(row.end, reach), "$context: $row")
                    } else {
                        // Broken in a word: one with no space in it the row could have been broken at.
                        assertEquals(columns, width, "$context: $row")
                        assertFalse(' ' in line.substring(row.start, reach), "$context: $row")
                    }
                }
                // Every place in the line is shown on exactly one row, as far along it as it is.
                for (column in 0..line.length) {
                    val place = wrapping.placeOf(index, column)
                    val row = wrapping.rows[place.row]
                    assertEquals(index, row.line, context)
                    assertEquals(column, row.start + place.column, context)
                    assertTrue(column < row.end || row.last, "$context: $column on $row")
                    assertTrue(row.start + place.column <= row.farthest, "$context: $column on $row")
                }
            }
        }
    }
}
