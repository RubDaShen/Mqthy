package com.rubdashen.mqthy.editor

/**
 * README §15, step 10 — the text in the editor half, and the caret in it.
 *
 * §12: "type four lines, press Run". This is the typing: text, a caret, a selection, and
 * the handful of moves and changes a person expects of anything they type into. It knows
 * nothing of fonts, windows or keys — it is told "a character was typed" or "move up",
 * and whatever draws it reads [text], [caret] and [anchor] back.
 *
 * The text is kept in the one form the rest of Mqthy counts in: line feeds only, no tabs,
 * one character to a cell. A place in it is an offset from the start, which is exactly
 * what a span's offset is (§7), so a span from a run of this text points straight at it.
 */
class TextBuffer(text: String = "") {

    var text: String = clean(text)
        private set

    /** Where typing goes: an offset into [text], from `0` to its length. */
    var caret: Int = 0
        private set

    /** The other end of the selection. The same place as [caret] when nothing is selected. */
    var anchor: Int = 0
        private set

    /** Goes up each time the text changes, so that work done from the text can tell when to be done again. */
    var revision: Int = 0
        private set

    // The offset each line starts at. Worked out afresh after every change: the texts are small.
    private var starts: IntArray = lineStarts(this.text)

    // The column that moving up and down tries to keep to, across lines too short to have it.
    private var wanted = NONE

    // ------------------------------------------------------------------- reading

    val lineCount: Int get() = starts.size

    /** The line, counting from `0`, that [offset] is on. */
    fun lineOf(offset: Int): Int {
        var low = 0
        var high = starts.size - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (starts[middle] <= offset) low = middle else high = middle - 1
        }
        return low
    }

    fun columnOf(offset: Int): Int = offset - starts[lineOf(offset)]

    fun lineStart(line: Int): Int = starts[line]

    /** Where [line] ends: at its line feed, or at the end of the text. */
    fun lineEnd(line: Int): Int = if (line + 1 < starts.size) starts[line + 1] - 1 else text.length

    fun line(line: Int): String = text.substring(lineStart(line), lineEnd(line))

    /** The offset of [column] on [line] — or the nearest there is, for a place that is not in the text. */
    fun offsetAt(line: Int, column: Int): Int {
        val at = line.coerceIn(0, lineCount - 1)
        return lineStart(at) + column.coerceIn(0, lineEnd(at) - lineStart(at))
    }

    val hasSelection: Boolean get() = caret != anchor
    val selectionStart: Int get() = minOf(caret, anchor)
    val selectionEnd: Int get() = maxOf(caret, anchor)

    fun selected(): String = text.substring(selectionStart, selectionEnd)

    // ------------------------------------------------------------------ changing

    /** Typing or pasting: [string] goes in at the caret, in place of whatever is selected. */
    fun insert(string: String) {
        val added = clean(string)
        if (added.isEmpty() && !hasSelection) return
        // A run of single characters is one thing to undo, and a space starts a new run.
        val keystroke = added.length == 1 && added[0] != NEWLINE
        val joins = keystroke && !hasSelection && last == Last.TYPING && !added[0].isWhitespace()
        change(joins, if (keystroke) Last.TYPING else Last.OTHER) {
            replace(selectionStart, selectionEnd, added)
        }
    }

    /** A new line, starting as far in as the line being left: the next argument lines up with the last. */
    fun newline() {
        val line = line(lineOf(selectionStart))
        val indent = line.takeWhile { it == ' ' }.take(columnOf(selectionStart))
        change(false, Last.OTHER) { replace(selectionStart, selectionEnd, NEWLINE + indent) }
    }

    /** Removes the selection, or else the character before the caret. */
    fun backspace() {
        if (!hasSelection && caret == 0) return
        change(!hasSelection && last == Last.ERASING, if (hasSelection) Last.OTHER else Last.ERASING) {
            if (hasSelection) replace(selectionStart, selectionEnd, "") else replace(caret - 1, caret, "")
        }
    }

    /** Removes the selection, or else the character after the caret. */
    fun delete() {
        if (!hasSelection && caret == text.length) return
        change(!hasSelection && last == Last.ERASING, if (hasSelection) Last.OTHER else Last.ERASING) {
            if (hasSelection) replace(selectionStart, selectionEnd, "") else replace(caret, caret + 1, "")
        }
    }

    /** Takes the selection out and returns it, for the clipboard. */
    fun cut(): String {
        val taken = selected()
        if (taken.isNotEmpty()) change(false, Last.OTHER) { replace(selectionStart, selectionEnd, "") }
        return taken
    }

    /** Throws the text away for [replacement], and what could be undone with it: this is another program. */
    fun replaceAll(replacement: String) {
        text = clean(replacement)
        starts = lineStarts(text)
        caret = 0
        anchor = 0
        wanted = NONE
        last = Last.OTHER
        past.clear()
        future.clear()
        revision++
    }

    private fun replace(from: Int, to: Int, with: String) {
        text = text.substring(0, from) + with + text.substring(to)
        starts = lineStarts(text)
        caret = from + with.length
        anchor = caret
        revision++
    }

    // -------------------------------------------------------------------- moving

    /** Puts the caret at [offset]. With [select], what lies between there and the anchor is selected. */
    fun moveTo(offset: Int, select: Boolean) = move(offset, select)

    fun left(select: Boolean) = move(if (hasSelection && !select) selectionStart else caret - 1, select)

    fun right(select: Boolean) = move(if (hasSelection && !select) selectionEnd else caret + 1, select)

    // Moving up, down, home and end is by the rows of the page, which has room for [columns]
    // characters to a row: a line too long for it is wrapped onto more (see [Wrapping]).
    // Left at its default, every line is one row.

    /** To the same column on the row above — or as near as that row has, without forgetting the column. */
    fun up(select: Boolean, columns: Int = UNWRAPPED) = vertically(-1, select, columns)

    fun down(select: Boolean, columns: Int = UNWRAPPED) = vertically(1, select, columns)

    /**
     * To where the line's text begins; and from there, to the very start of the line. On
     * a row a long line has been wrapped onto, to the start of that row first.
     */
    fun home(select: Boolean, columns: Int = UNWRAPPED) {
        val line = lineOf(caret)
        val start = lineStart(line)
        val row = rowOf(line, columns)
        val indent = start + line(line).takeWhile { it == ' ' }.length
        move(
            when {
                row.start > 0 && caret != start + row.start -> start + row.start
                caret == indent -> start
                else -> indent
            },
            select,
        )
    }

    /** To the end of the row; and from there, on a line wrapped onto more rows, to the end of the line. */
    fun end(select: Boolean, columns: Int = UNWRAPPED) {
        val line = lineOf(caret)
        val rowEnd = lineStart(line) + rowOf(line, columns).farthest
        move(if (caret == rowEnd) lineEnd(line) else rowEnd, select)
    }

    /** The row of the page the caret is on, [line] being the line it is on. */
    private fun rowOf(line: Int, columns: Int): Row =
        Wrapping(text, columns).let { it.rows[it.placeOf(line, caret - lineStart(line)).row] }

    fun top(select: Boolean) = move(0, select)

    fun bottom(select: Boolean) = move(text.length, select)

    /** To the start of the word the caret is in or after. */
    fun wordLeft(select: Boolean) {
        var at = caret
        while (at > 0 && !text[at - 1].isWordPart()) at--
        while (at > 0 && text[at - 1].isWordPart()) at--
        move(at, select)
    }

    /**
     * To the end of the word the caret is in or before. With select held, that is the
     * rest of the word and no more — which is what replacing a name wants.
     */
    fun wordRight(select: Boolean) {
        var at = caret
        while (at < text.length && !text[at].isWordPart()) at++
        while (at < text.length && text[at].isWordPart()) at++
        move(at, select)
    }

    fun selectAll() {
        anchor = 0
        caret = text.length
        wanted = NONE
        last = Last.OTHER
    }

    private fun move(offset: Int, select: Boolean) {
        caret = offset.coerceIn(0, text.length)
        if (!select) anchor = caret
        wanted = NONE
        last = Last.OTHER
    }

    private fun vertically(by: Int, select: Boolean, columns: Int) {
        val wrapping = Wrapping(text, columns)
        val line = lineOf(caret)
        val here = wrapping.placeOf(line, caret - lineStart(line))
        val column = if (wanted == NONE) here.column else wanted
        val target = here.row + by
        when {
            target < 0 -> move(0, select)
            target >= wrapping.rows.size -> move(text.length, select)
            else -> {
                val row = wrapping.rows[target]
                move(lineStart(row.line) + minOf(row.start + column, row.farthest), select)
            }
        }
        wanted = column
    }

    // ------------------------------------------------------------------- undoing

    private class Moment(val text: String, val caret: Int, val anchor: Int)

    private enum class Last { TYPING, ERASING, OTHER }

    private val past = ArrayList<Moment>()
    private val future = ArrayList<Moment>()
    private var last = Last.OTHER

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Takes back the last change, or the last run of typing. `false` when there is nothing to take back. */
    fun undo(): Boolean {
        val moment = past.removeLastOrNull() ?: return false
        future += Moment(text, caret, anchor)
        restore(moment)
        return true
    }

    fun redo(): Boolean {
        val moment = future.removeLastOrNull() ?: return false
        past += Moment(text, caret, anchor)
        restore(moment)
        return true
    }

    private fun restore(moment: Moment) {
        text = moment.text
        starts = lineStarts(text)
        caret = moment.caret
        anchor = moment.anchor
        wanted = NONE
        last = Last.OTHER
        revision++
    }

    /** Makes a change that can be undone — as part of the one before it, when it [joins] that. */
    private fun change(joins: Boolean, kind: Last, action: () -> Unit) {
        if (!joins) {
            past += Moment(text, caret, anchor)
            if (past.size > REMEMBERED) past.removeAt(0)
        }
        future.clear()
        action()
        wanted = NONE
        last = kind
    }

    companion object {
        /** A page so wide that no line is ever wrapped. */
        const val UNWRAPPED = Int.MAX_VALUE

        private const val NONE = -1
        private const val REMEMBERED = 500

        // Written as their codes so that this file holds no escape sequences.
        private val NEWLINE = Char(10)
        private val RETURN = Char(13)
        private val TAB = Char(9)
        private val DELETE = Char(127)
        private val BYTE_ORDER_MARK = Char(0xFEFF)

        /** What a tab becomes. Mqthy text is one character to a cell, so a tab cannot stay one. */
        const val INDENT = "  "

        private fun Char.isWordPart(): Boolean = isLetterOrDigit() || this == '_'

        /**
         * Text as the buffer keeps it, whatever it came in as: a file saved on Windows, a
         * paste from somewhere else. Line endings become line feeds, tabs become spaces,
         * and characters that are not text at all are dropped.
         */
        fun clean(raw: String): String {
            val cleaned = StringBuilder(raw.length)
            var index = 0
            while (index < raw.length) {
                val character = raw[index]
                when {
                    character == RETURN -> {
                        cleaned.append(NEWLINE)
                        if (index + 1 < raw.length && raw[index + 1] == NEWLINE) index++
                    }
                    character == NEWLINE -> cleaned.append(NEWLINE)
                    character == TAB -> cleaned.append(INDENT)
                    character < ' ' || character == DELETE || character == BYTE_ORDER_MARK -> Unit
                    else -> cleaned.append(character)
                }
                index++
            }
            return cleaned.toString()
        }

        private fun lineStarts(text: String): IntArray {
            val starts = ArrayList<Int>()
            starts += 0
            for (index in text.indices) if (text[index] == NEWLINE) starts += index + 1
            return starts.toIntArray()
        }
    }
}
