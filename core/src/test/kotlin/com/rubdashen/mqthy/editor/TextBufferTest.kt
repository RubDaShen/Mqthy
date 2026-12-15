package com.rubdashen.mqthy.editor

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random

/** README §15, step 10 — the typing half of "type four lines, press Run". No window. */
class TextBufferTest {

    private val two = "val a = 3;\nval b = add(a, 1);"

    /** The text with `|` at the caret and, when something is selected, `[` at the anchor. */
    private fun show(buffer: TextBuffer): String {
        val marks = sortedMapOf(buffer.caret to "|")
        if (buffer.hasSelection) marks[buffer.anchor] = "["
        val shown = StringBuilder(buffer.text)
        for ((offset, mark) in marks.entries.reversed()) shown.insert(offset, mark)
        return shown.toString()
    }

    private fun typed(text: String, buffer: TextBuffer = TextBuffer()): TextBuffer {
        for (character in text) if (character == '\n') buffer.newline() else buffer.insert(character.toString())
        return buffer
    }

    // ------------------------------------------------------------------ typing

    @Test
    fun `typing puts characters in at the caret`() {
        val buffer = typed("val a = 3;")
        assertEquals("val a = 3;|", show(buffer))

        buffer.moveTo(4, select = false)
        buffer.insert("x")
        assertEquals("val x|a = 3;", show(buffer))
    }

    @Test
    fun `four lines can be typed`() {
        // §12, as keystrokes.
        val acceptance =
            "val a: natural = 3;\nval b: integer = -4;\nval c: rational = 0.5;\n" +
                "val e = multiply(root(value=2, index=2), root(value=2, index=2));"
        val buffer = typed(acceptance)
        assertEquals(acceptance, buffer.text)
        assertEquals(4, buffer.lineCount)
        assertEquals(acceptance.length, buffer.caret)
    }

    @Test
    fun `typing over a selection replaces it`() {
        val buffer = TextBuffer(two)
        buffer.moveTo(8, select = false)
        buffer.moveTo(9, select = true)
        assertEquals("3", buffer.selected())
        buffer.insert("42")
        assertEquals("val a = 42|;\nval b = add(a, 1);", show(buffer))
        assertFalse(buffer.hasSelection)
    }

    @Test
    fun `a new line starts as far in as the one before`() {
        val buffer = typed("val e = multiply(\n")
        assertEquals("val e = multiply(\n|", show(buffer))

        buffer.insert("  root(value=2, index=2),")
        buffer.newline()
        // The next argument lines up under the last.
        assertEquals("val e = multiply(\n  root(value=2, index=2),\n  |", show(buffer))

        // Splitting a line inside its indentation does not add to it.
        val inside = TextBuffer("    x")
        inside.moveTo(2, select = false)
        inside.newline()
        assertEquals("  \n  |  x", show(inside))
    }

    @Test
    fun `backspace and delete take one character, on either side`() {
        val buffer = TextBuffer("abc")
        buffer.moveTo(2, select = false)
        buffer.backspace()
        assertEquals("a|c", show(buffer))
        buffer.delete()
        assertEquals("a|", show(buffer))

        // At the ends there is nothing to take, and nothing happens.
        buffer.delete()
        assertEquals("a|", show(buffer))
        buffer.moveTo(0, select = false)
        buffer.backspace()
        assertEquals("|a", show(buffer))
        assertEquals(2, buffer.revision)
    }

    @Test
    fun `backspace at the start of a line joins it to the one above`() {
        val buffer = TextBuffer(two)
        buffer.moveTo(11, select = false)
        buffer.backspace()
        assertEquals("val a = 3;|val b = add(a, 1);", show(buffer))
        assertEquals(1, buffer.lineCount)

        val forwards = TextBuffer(two)
        forwards.moveTo(10, select = false)
        forwards.delete()
        assertEquals("val a = 3;|val b = add(a, 1);", show(forwards))
    }

    @Test
    fun `with something selected, backspace and delete take the selection`() {
        for (erase in listOf<(TextBuffer) -> Unit>({ it.backspace() }, { it.delete() })) {
            val buffer = TextBuffer(two)
            buffer.moveTo(4, select = false)
            buffer.moveTo(15, select = true)
            erase(buffer)
            assertEquals("val |b = add(a, 1);", show(buffer))
        }
    }

    @Test
    fun `a selection is erased even when the caret has nothing left on its own side`() {
        // Selected backwards to the very start: there is no character before the caret,
        // but there is a selection, and backspace takes it.
        val backwards = TextBuffer("abcdef")
        backwards.moveTo(3, select = false)
        backwards.moveTo(0, select = true)
        backwards.backspace()
        assertEquals("|def", show(backwards))

        // And the same at the very end, for delete.
        val forwards = TextBuffer("abcdef")
        forwards.moveTo(3, select = false)
        forwards.moveTo(6, select = true)
        forwards.delete()
        assertEquals("abc|", show(forwards))
    }

    // ------------------------------------------------------------ text as it is kept

    @Test
    fun `text is kept with line feeds and no tabs, however it arrives`() {
        val carriage = Char(13)
        val feed = Char(10)
        val tab = Char(9)
        val mark = Char(0xFEFF)

        // A file saved on Windows, with a byte order mark and a tab in it.
        val windows = "" + mark + "val a = 1;" + carriage + feed + tab + "val b = 2;" + carriage + feed
        assertEquals("val a = 1;\n  val b = 2;\n", TextBuffer(windows).text)
        // An old Mac's lone carriage returns.
        assertEquals("a\nb", TextBuffer("a" + carriage + "b").text)
        // Things that are not text at all.
        assertEquals("ab", TextBuffer("a" + Char(0) + Char(7) + Char(127) + "b").text)

        // The same goes for what is pasted.
        val buffer = TextBuffer("x")
        buffer.moveTo(1, select = false)
        buffer.insert("" + tab + "y" + carriage + feed + "z")
        assertEquals("x  y\nz|", show(buffer))
    }

    // ---------------------------------------------------------------- lines

    @Test
    fun `a place in the text is a line and a column`() {
        val buffer = TextBuffer(two)
        assertEquals(2, buffer.lineCount)
        assertEquals("val a = 3;", buffer.line(0))
        assertEquals("val b = add(a, 1);", buffer.line(1))
        assertEquals(0, buffer.lineStart(0))
        assertEquals(10, buffer.lineEnd(0))
        assertEquals(11, buffer.lineStart(1))
        assertEquals(two.length, buffer.lineEnd(1))

        // The line feed belongs to the line it ends.
        assertEquals(0, buffer.lineOf(10))
        assertEquals(10, buffer.columnOf(10))
        assertEquals(1, buffer.lineOf(11))
        assertEquals(0, buffer.columnOf(11))

        // And back again: for every place in the text.
        for (offset in 0..two.length) {
            assertEquals(offset, buffer.offsetAt(buffer.lineOf(offset), buffer.columnOf(offset)))
        }
    }

    @Test
    fun `a place that is not in the text is the nearest one that is`() {
        val buffer = TextBuffer(two)
        assertEquals(10, buffer.offsetAt(0, 99))
        assertEquals(0, buffer.offsetAt(-3, 0))
        assertEquals(0, buffer.offsetAt(0, -5))
        assertEquals(two.length, buffer.offsetAt(99, 99))
        assertEquals(11, buffer.offsetAt(7, 0))
    }

    @Test
    fun `an empty text is one empty line`() {
        val buffer = TextBuffer()
        assertEquals(1, buffer.lineCount)
        assertEquals("", buffer.line(0))
        assertEquals(0, buffer.lineOf(0))
        // A text that ends with a line feed has an empty last line, where the caret can stand.
        assertEquals(listOf("a", ""), TextBuffer("a\n").let { text -> (0 until text.lineCount).map { text.line(it) } })
    }

    // ---------------------------------------------------------------- moving

    @Test
    fun `left and right move a character, and stop at the ends`() {
        val buffer = TextBuffer("ab\ncd")
        buffer.left(select = false)
        assertEquals("|ab\ncd", show(buffer))
        repeat(3) { buffer.right(select = false) }
        // Past the end of a line is the start of the next.
        assertEquals("ab\n|cd", show(buffer))
        repeat(9) { buffer.right(select = false) }
        assertEquals("ab\ncd|", show(buffer))
    }

    @Test
    fun `up and down keep to a column across lines too short to have it`() {
        val buffer = TextBuffer("a long line here\nab\nanother long one")
        buffer.moveTo(12, select = false)

        buffer.down(select = false)
        assertEquals("a long line here\nab|\nanother long one", show(buffer))
        buffer.down(select = false)
        // Column 12 again, not column 2.
        assertEquals(12, buffer.columnOf(buffer.caret))
        assertEquals(2, buffer.lineOf(buffer.caret))

        buffer.up(select = false)
        buffer.up(select = false)
        assertEquals(12, buffer.caret)

        // A sideways move forgets the column.
        buffer.down(select = false)
        buffer.left(select = false)
        buffer.down(select = false)
        assertEquals(1, buffer.columnOf(buffer.caret))
    }

    @Test
    fun `up from the first line and down from the last go to the very ends`() {
        val buffer = TextBuffer(two)
        buffer.moveTo(5, select = false)
        buffer.up(select = false)
        assertEquals(0, buffer.caret)
        buffer.moveTo(15, select = false)
        buffer.down(select = false)
        assertEquals(two.length, buffer.caret)
    }

    @Test
    fun `home goes to where the text of the line begins, and then to its edge`() {
        val buffer = TextBuffer("val e = add(\n    1,\n    2);")
        buffer.moveTo(buffer.offsetAt(1, 6), select = false)

        buffer.home(select = false)
        assertEquals(4, buffer.columnOf(buffer.caret))
        buffer.home(select = false)
        assertEquals(0, buffer.columnOf(buffer.caret))
        buffer.home(select = false)
        assertEquals(4, buffer.columnOf(buffer.caret))

        buffer.end(select = false)
        assertEquals("val e = add(\n    1,|\n    2);", show(buffer))

        buffer.top(select = false)
        assertEquals(0, buffer.caret)
        buffer.bottom(select = false)
        assertEquals(buffer.text.length, buffer.caret)
    }

    // ------------------------------------------------------- moving on a wrapped page

    /**
     * A short line, and the acceptance program's long one, which on a page 28 columns wide
     * is four rows: `val e = `, `multiply(root(value=2, `, `index=2), root(value=2, ` and
     * `index=2));`, from columns 0, 8, 31 and 55 of it.
     */
    private val wrapped = "val a = 3;\nval e = multiply(root(value=2, index=2), root(value=2, index=2));"
    private val start = 11

    @Test
    fun `on a wrapped page, up and down go a row at a time`() {
        val buffer = TextBuffer(wrapped)
        buffer.moveTo(4, select = false)

        // Down the rows of the long line, keeping to column 4 of each.
        val columns = mutableListOf<Int>()
        repeat(4) {
            buffer.down(select = false, columns = 28)
            columns += buffer.columnOf(buffer.caret)
        }
        assertEquals(listOf(4, 12, 35, 59), columns)
        assertEquals(1, buffer.lineOf(buffer.caret))
        // And down from the last row, to the very end — which is on the last row still.
        buffer.down(select = false, columns = 28)
        assertEquals(wrapped.length, buffer.caret)

        // Back up, still keeping to column 4 of each row, to the top and the very start.
        val back = mutableListOf<Int>()
        repeat(5) {
            buffer.up(select = false, columns = 28)
            back += buffer.caret
        }
        assertEquals(listOf(start + 35, start + 12, start + 4, 4, 0), back)
    }

    @Test
    fun `a row too short for the column goes as far along it as it can, and the column is not forgotten`() {
        val buffer = TextBuffer(wrapped)
        // Column 22 of the second row: the space after `value=2,`.
        buffer.moveTo(start + 30, select = false)
        buffer.up(select = false, columns = 28)
        // The first row is `val e = `: as far as before its break, which is column 7.
        assertEquals(start + 7, buffer.caret)
        buffer.down(select = false, columns = 28)
        assertEquals(start + 30, buffer.caret)
        // The last row is shorter still, and its end is the end of the line.
        buffer.down(select = false, columns = 28)
        buffer.down(select = false, columns = 28)
        assertEquals(wrapped.length, buffer.caret)
    }

    @Test
    fun `on a wrapped page, home and end go to the ends of the row first, and then of the line`() {
        val buffer = TextBuffer(wrapped)
        // On the third row, in `root`.
        buffer.moveTo(start + 42, select = false)
        buffer.end(select = false, columns = 28)
        // Just before the break: after `value=2,`, before the space the next row begins after.
        assertEquals(start + 54, buffer.caret)
        buffer.end(select = false, columns = 28)
        assertEquals(wrapped.length, buffer.caret)

        buffer.moveTo(start + 42, select = false)
        buffer.home(select = false, columns = 28)
        assertEquals(start + 31, buffer.caret)
        // From the start of a row the line was wrapped onto, to where the line begins.
        buffer.home(select = false, columns = 28)
        assertEquals(start, buffer.caret)
        buffer.home(select = false, columns = 28)
        assertEquals(start, buffer.caret)

        // On the line's first row, home is what it always was.
        buffer.moveTo(start + 6, select = false)
        buffer.home(select = false, columns = 28)
        assertEquals(start, buffer.caret)
        // And on the line's last row, end too.
        buffer.moveTo(start + 58, select = false)
        buffer.end(select = false, columns = 28)
        assertEquals(wrapped.length, buffer.caret)
    }

    @Test
    fun `on a page too wide to wrap anything, rows are lines`() {
        for (columns in listOf(65, 1000, TextBuffer.UNWRAPPED)) {
            val buffer = TextBuffer(wrapped)
            buffer.moveTo(4, select = false)
            buffer.down(select = false, columns = columns)
            assertEquals(start + 4, buffer.caret)
            buffer.end(select = false, columns = columns)
            assertEquals(wrapped.length, buffer.caret)
            buffer.home(select = false, columns = columns)
            assertEquals(start, buffer.caret)
        }
    }

    @Test
    fun `moving by rows with select held stretches the selection`() {
        val buffer = TextBuffer(wrapped)
        buffer.moveTo(start + 4, select = false)
        buffer.down(select = true, columns = 28)
        assertEquals("e = mult", buffer.selected())
        buffer.end(select = true, columns = 28)
        assertEquals("e = multiply(root(value=2,", buffer.selected())
    }

    @Test
    fun `a word at a time`() {
        val buffer = TextBuffer("val e_1 = multiply(root(value=2")
        fun wordAt(end: Int) = buffer.text.substring(0, end).takeLastWhile { it.isLetterOrDigit() || it == '_' }

        // Forwards, each stop is the end of a word.
        val stops = ArrayList<Int>()
        while (buffer.caret < buffer.text.length) {
            buffer.wordRight(select = false)
            stops += buffer.caret
        }
        assertEquals(listOf("val", "e_1", "multiply", "root", "value", "2"), stops.map { wordAt(it) })

        // Backwards, each is the start of one.
        val back = ArrayList<Int>()
        while (buffer.caret > 0) {
            buffer.wordLeft(select = false)
            back += buffer.caret
        }
        assertEquals(listOf(30, 24, 19, 10, 4, 0), back)

        // So from the start of a name, with select held, one move takes the name and nothing else.
        buffer.moveTo(10, select = false)
        buffer.wordRight(select = true)
        assertEquals("multiply", buffer.selected())
        // And from inside a word, the rest of it.
        buffer.moveTo(21, select = false)
        buffer.wordRight(select = true)
        assertEquals("ot", buffer.selected())
    }

    // -------------------------------------------------------------- selecting

    @Test
    fun `moving with select held stretches a selection from where it started`() {
        val buffer = TextBuffer(two)
        buffer.moveTo(4, select = false)
        repeat(5) { buffer.right(select = true) }
        assertEquals("val [a = 3|;\nval b = add(a, 1);", show(buffer))
        assertEquals("a = 3", buffer.selected())
        assertEquals(4, buffer.selectionStart)
        assertEquals(9, buffer.selectionEnd)

        // Backwards past where it started, and it is selected the other way round.
        repeat(7) { buffer.left(select = true) }
        assertEquals("va|l [a = 3;\nval b = add(a, 1);", show(buffer))
        assertEquals("l ", buffer.selected())

        buffer.down(select = true)
        assertEquals("val [a = 3;\nva|l b = add(a, 1);", show(buffer))
    }

    @Test
    fun `a plain move lets go of the selection, at the end it was heading for`() {
        val buffer = TextBuffer(two)
        buffer.moveTo(4, select = false)
        buffer.moveTo(9, select = true)

        buffer.left(select = false)
        assertEquals(4, buffer.caret)
        assertFalse(buffer.hasSelection)

        buffer.moveTo(9, select = true)
        buffer.right(select = false)
        assertEquals(9, buffer.caret)
        assertFalse(buffer.hasSelection)
    }

    @Test
    fun `everything can be selected, cut, and put back`() {
        val buffer = TextBuffer(two)
        buffer.selectAll()
        assertEquals(two, buffer.selected())

        val taken = buffer.cut()
        assertEquals(two, taken)
        assertEquals("|", show(buffer))
        // With nothing selected there is nothing to cut, and nothing changes.
        assertEquals("", buffer.cut())

        buffer.insert(taken)
        assertEquals(two, buffer.text)
        assertEquals(two.length, buffer.caret)
    }

    // ---------------------------------------------------------------- undoing

    @Test
    fun `undo takes back a run of typing at a time`() {
        val buffer = typed("val a = 3;")
        val steps = ArrayList<String>()
        while (buffer.undo()) steps += buffer.text
        // A word and the space before it go together; nobody wants to undo a letter at a time.
        assertEquals(listOf("val a =", "val a", "val", ""), steps)
        assertFalse(buffer.canUndo)

        val forward = ArrayList<String>()
        while (buffer.redo()) forward += buffer.text
        assertEquals(listOf("val", "val a", "val a =", "val a = 3;"), forward)
        assertFalse(buffer.canRedo)
    }

    @Test
    fun `undo puts the caret and the selection back as well`() {
        val buffer = TextBuffer(two)
        buffer.moveTo(4, select = false)
        buffer.moveTo(9, select = true)
        buffer.insert("x")
        assertEquals("val x|;\nval b = add(a, 1);", show(buffer))

        assertTrue(buffer.undo())
        assertEquals("val [a = 3|;\nval b = add(a, 1);", show(buffer))
        assertTrue(buffer.redo())
        assertEquals("val x|;\nval b = add(a, 1);", show(buffer))
    }

    @Test
    fun `a run of erasing is one thing to undo, and moving ends a run`() {
        val buffer = TextBuffer("abcdef")
        buffer.bottom(select = false)
        repeat(3) { buffer.backspace() }
        assertEquals("abc|", show(buffer))
        buffer.undo()
        assertEquals("abcdef|", show(buffer))

        // Typing, moving away and coming back, typing again: two runs.
        val typing = typed("ab")
        typing.left(select = false)
        typing.right(select = false)
        typing.insert("c")
        assertEquals("abc", typing.text)
        typing.undo()
        assertEquals("ab", typing.text)
        typing.undo()
        assertEquals("", typing.text)
    }

    @Test
    fun `a new change after an undo forgets what was undone`() {
        val buffer = typed("ab")
        buffer.undo()
        assertTrue(buffer.canRedo)
        buffer.insert("z")
        assertFalse(buffer.canRedo)
        assertEquals("z", buffer.text)
    }

    @Test
    fun `another program replaces the text and what could be undone`() {
        val buffer = typed("val a = 3;")
        val before = buffer.revision
        buffer.replaceAll("val b = 4;\n")
        assertEquals("|val b = 4;\n", show(buffer))
        assertFalse(buffer.canUndo)
        assertFalse(buffer.canRedo)
        assertTrue(buffer.revision > before)
    }

    @Test
    fun `the revision goes up with the text and only with the text`() {
        val buffer = TextBuffer(two)
        val start = buffer.revision
        buffer.right(select = true)
        buffer.down(select = false)
        buffer.selectAll()
        assertEquals(start, buffer.revision)

        buffer.insert("x")
        assertEquals(start + 1, buffer.revision)
        buffer.undo()
        assertEquals(start + 2, buffer.revision)
    }

    // ------------------------------------------------------------------ always

    @Test
    fun `whatever is done to it, the buffer stays sound and can be undone back to where it began`() {
        val random = Random(2_236_067_977L)
        val pieces = listOf("a", "b", "1", " ", "(", ")", ";", "=", "val ", "add(1, 2)", "x\ny", "\n")
        repeat(300) {
            val start = (0 until random.nextInt(4)).joinToString("\n") { "val x$it = $it;" }
            val buffer = TextBuffer(start)
            repeat(60) {
                val select = random.nextInt(4) == 0
                when (random.nextInt(18)) {
                    0, 1, 2, 3 -> buffer.insert(pieces[random.nextInt(pieces.size)])
                    4 -> buffer.newline()
                    5 -> buffer.backspace()
                    6 -> buffer.delete()
                    7 -> buffer.left(select)
                    8 -> buffer.right(select)
                    9 -> buffer.up(select)
                    10 -> buffer.down(select)
                    11 -> buffer.home(select)
                    12 -> buffer.end(select)
                    13 -> buffer.wordLeft(select)
                    14 -> buffer.wordRight(select)
                    15 -> buffer.moveTo(random.nextInt(buffer.text.length + 5) - 2, select)
                    16 -> buffer.cut()
                    else -> if (random.nextBoolean()) buffer.undo() else buffer.redo()
                }

                assertTrue(buffer.caret in 0..buffer.text.length)
                assertTrue(buffer.anchor in 0..buffer.text.length)
                // The lines are the text, split at its line feeds, and every place has a line and a column.
                assertEquals(buffer.text, (0 until buffer.lineCount).joinToString("\n") { buffer.line(it) })
                assertEquals(buffer.caret, buffer.offsetAt(buffer.lineOf(buffer.caret), buffer.columnOf(buffer.caret)))
                assertEquals(buffer.text.substring(buffer.selectionStart, buffer.selectionEnd), buffer.selected())
            }

            // Everything done can be taken back.
            while (buffer.undo()) Unit
            assertEquals(start, buffer.text)
        }
    }
}
