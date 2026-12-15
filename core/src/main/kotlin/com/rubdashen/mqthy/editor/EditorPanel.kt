package com.rubdashen.mqthy.editor

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.rubdashen.mqthy.Highlight
import com.rubdashen.mqthy.Page
import com.rubdashen.mqthy.Sprites
import com.rubdashen.mqthy.highlight
import com.rubdashen.mqthy.world.Beat
import com.rubdashen.mqthy.world.Fonts
import com.rubdashen.mqthy.world.Palette
import com.rubdashen.mqthy.world.Run
import com.rubdashen.mqthy.world.Segment
import kotlin.math.floor
import kotlin.math.round

/**
 * README §15, step 10 — the editor half, drawn: "syntax highlighting, Run button,
 * active-span highlight". The button is the screen's; the other two are here.
 *
 * It draws a [TextBuffer] on its [Page] and nothing else of its own: line numbers, a rule,
 * the text — every line of it wrapped onto as many rows as it takes ([Wrapping]). The
 * colours of the text come from the language ([highlight]), and what is lit up during
 * playback comes from the run. It also answers the one question a mouse asks of it:
 * which place in the text is under this point?
 */
internal class EditorPanel(
    private val batch: SpriteBatch,
    private val sprites: Sprites,
    private val fonts: Fonts,
) {
    /** The rows of the page in view. */
    var view = View(0)
        private set

    // The page as it was drawn last, which is what a click is measured against.
    private var page: Page? = null

    // The colours of the text, worked out again only when the text has changed.
    private var painted: TextBuffer? = null
    private var paintedAt = -1
    private var paints: List<Highlight> = emptyList()

    // The rows the text is wrapped onto, worked out again only when the text or the width
    // of the page has changed.
    private var wrapped: TextBuffer? = null
    private var wrappedAt = -1
    private var wrapping = Wrapping("", 1)

    // The caret as it was last drawn, to know when it has moved: it is brought into view
    // then, and shows steadily for a moment instead of blinking away under the typing.
    private var caretWas = -1
    private var revisionWas = -1
    private var movedAt = 0f

    // The beat that was on show when this was last drawn, to know when a new one comes on.
    private var beatWas: Beat? = null

    /**
     * Draws [buffer] on [page].
     *
     * [run] is the run whose spans may be drawn on this text: `null` once the text has
     * been changed since, because a span of the old text points at the wrong characters
     * of the new. [beat] is the beat on show. With [focused], typing is going here, and
     * the caret shows.
     */
    fun draw(page: Page, buffer: TextBuffer, run: Run?, beat: Beat?, focused: Boolean, clock: Float) {
        this.page = page
        val face = fonts.code
        val height = page.line
        val wrapping = wrapping(buffer, page.columns)

        follow(page, buffer, wrapping, run, beat, focused, clock)
        val visible = view.firstRow until minOf(view.firstRow + page.rows, wrapping.rows.size)
        val error = run?.error

        // A highlight stops a little short of the rows above and below, and an underline
        // is a little more than a hair, whatever size the type is.
        val inset = round(height * INSET)
        val tall = height - 2 * inset
        val stroke = maxOf(2f, round(height * STROKE))

        fun bottomOf(row: Int): Float = page.textTop - (row - view.firstRow + 1) * height

        fun mark(segments: List<Segment>, color: Color, thickness: Float) {
            for (segment in segments) {
                for (piece in wrapping.pieces(segment)) {
                    if (piece.row !in visible) continue
                    val from = piece.from.coerceIn(0, page.columns)
                    val to = piece.to.coerceIn(0, page.columns)
                    if (from >= to) continue
                    val left = page.textLeft + from * page.cell
                    sprites.fill(batch, left, bottomOf(piece.row) + inset, (to - from) * page.cell, thickness, color)
                }
            }
        }

        // The page itself — its colour, and the panel's rounded corners — is the screen's
        // to draw, and is there already. This is what is on it.
        batch.begin()
        sprites.fill(batch, page.rule, Palette.rule)

        // §9.4: the editor half highlights the active source span, in step with the beat.
        if (run != null && beat != null) mark(run.layout.segments(beat.span), Palette.of(beat.event).soft, tall)
        // A selection is the editor's business, and goes over that: it is what is being
        // done now. While watching, only what is being played is lit.
        if (focused && buffer.hasSelection) mark(selected(buffer), Palette.selection, tall)
        if (run != null && error != null) {
            // An error at the very end of the text has no characters to its name; give it one cell.
            val where = run.layout.segments(error.span).ifEmpty {
                listOf(Segment(error.span.line - 1, error.span.column, error.span.column + 1))
            }
            mark(where, Palette.undefined.soft, tall)
            mark(where, Palette.undefined.full, stroke)
        }

        // A line's number goes on the first row it is shown on, and not on the rows it goes on onto.
        for (index in visible) {
            val row = wrapping.rows[index]
            if (row.start > 0) continue
            val number = (row.line + 1).toString().padStart(page.digits)
            face.draw(batch, number, page.numbersLeft, bottomOf(index), height, Palette.muted)
        }
        for (paint in paints(buffer)) {
            val line = paint.span.line - 1
            for (index in wrapping.rowsOf(line)) {
                if (index !in visible) continue
                // The part of it on this row: a word is broken only when it is too long for any row.
                val row = wrapping.rows[index]
                val from = maxOf(paint.span.column, row.start)
                val to = minOf(paint.span.column + paint.span.length, row.end)
                if (from >= to) continue
                val start = paint.span.offset + (from - paint.span.column)
                val text = buffer.text.substring(start, start + (to - from))
                val left = page.textLeft + (from - row.start) * page.cell
                face.draw(batch, text, left, bottomOf(index), height, Palette.of(paint.syntax))
            }
        }

        val caret = wrapping.placeOf(buffer.lineOf(buffer.caret), buffer.columnOf(buffer.caret))
        val showing = (clock - movedAt) % BLINK < BLINK / 2f
        if (focused && showing && caret.row in visible) {
            val left = page.textLeft + caret.column * page.cell - stroke / 2f
            sprites.fill(batch, left, bottomOf(caret.row) + inset, stroke, tall, Palette.text)
        }
        batch.end()
    }

    /**
     * Decides which rows are in view. It goes to the caret when the caret has just moved,
     * and to the beat on show when a new beat has just come on. Otherwise it stays where it
     * is — which is wherever the mouse wheel last left it.
     */
    private fun follow(
        page: Page,
        buffer: TextBuffer,
        wrapping: Wrapping,
        run: Run?,
        beat: Beat?,
        focused: Boolean,
        clock: Float,
    ) {
        val moved = buffer.caret != caretWas || buffer.revision != revisionWas
        val stepped = beat !== beatWas
        caretWas = buffer.caret
        revisionWas = buffer.revision
        beatWas = beat
        view = when {
            moved -> {
                movedAt = clock
                view.revealing(wrapping.placeOf(buffer.lineOf(buffer.caret), buffer.columnOf(buffer.caret)).row, page.rows)
            }
            // §9.4: while watching, the view keeps what is being played in sight.
            stepped && !focused && run != null && beat != null ->
                View(wrapping.centredOn(beat.span.line - 1, beat.span.column, page.rows))
            else -> view
        }
        // However it got here, the view shows text, not the emptiness past the end of it.
        view = view.scrolled(0, wrapping.rows.size, page.rows)
    }

    /** Moves the view by [rows], leaving the caret where it is. */
    fun scroll(rows: Int, buffer: TextBuffer) {
        val page = page ?: return
        view = view.scrolled(rows, wrapping(buffer, page.columns).rows.size, page.rows)
    }

    /** The place in [buffer] that is under the point [x], [y]: the nearest gap between two characters. */
    fun offsetAt(x: Float, y: Float, buffer: TextBuffer): Int {
        val page = page ?: return buffer.caret
        val rows = wrapping(buffer, page.columns).rows
        // Above the first row is the first row, and below the last is the last; past the
        // end of a row is as far along it as the caret can be shown on it.
        val row = rows[(view.firstRow + floor((page.textTop - y) / page.line).toInt()).coerceIn(0, rows.lastIndex)]
        val column = (row.start + round((x - page.textLeft) / page.cell).toInt()).coerceIn(row.start, row.farthest)
        return buffer.lineStart(row.line) + column
    }

    private fun wrapping(buffer: TextBuffer, columns: Int): Wrapping {
        if (wrapped !== buffer || wrappedAt != buffer.revision || wrapping.columns != maxOf(1, columns)) {
            wrapping = Wrapping(buffer.text, columns)
            wrapped = buffer
            wrappedAt = buffer.revision
        }
        return wrapping
    }

    private fun paints(buffer: TextBuffer): List<Highlight> {
        if (painted !== buffer || paintedAt != buffer.revision) {
            paints = highlight(buffer.text)
            painted = buffer
            paintedAt = buffer.revision
        }
        return paints
    }

    /**
     * The cells the selection covers. A line that is selected past its end shows one cell
     * more, for its line break.
     */
    private fun selected(buffer: TextBuffer): List<Segment> {
        val first = buffer.lineOf(buffer.selectionStart)
        val last = buffer.lineOf(buffer.selectionEnd)
        return (first..last).map { line ->
            val from = if (line == first) buffer.columnOf(buffer.selectionStart) else 0
            val whole = buffer.lineEnd(line) - buffer.lineStart(line) + 1
            Segment(line, from, if (line == last) buffer.columnOf(buffer.selectionEnd) else whole)
        }
    }

    private companion object {
        /** How much of a row's height is left clear above and below a highlight, and how much an underline takes. */
        const val INSET = 0.1f
        const val STROKE = 0.05f

        /** How long the caret takes to blink off and on again, in seconds. */
        const val BLINK = 1.06f
    }
}
