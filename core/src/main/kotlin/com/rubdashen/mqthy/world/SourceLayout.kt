package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.Span

/** A run of columns on one line: the part of a span that falls on it. */
data class Segment(val line: Int, val startColumn: Int, val endColumn: Int)

/**
 * README §7, §9.4 — source text laid out in lines, and the answer to "where on those
 * lines is this span?".
 *
 * Playback highlights one instruction at a time, not one line at a time, so a span has
 * to be turned into exact columns — and a call written across several lines into one
 * run of columns per line. That is done from the span's character offset, which is
 * exact however many lines it crosses.
 *
 * Lines and columns here are both zero-based, and assume the listing is drawn in a
 * monospace face with one cell per character.
 */
class SourceLayout(source: String) {

    private val starts = ArrayList<Int>()
    private val ends = ArrayList<Int>()

    /** Each line as it should be drawn: no line break, and a tab as a single cell. */
    val lines: List<String>

    init {
        val text = ArrayList<String>()
        var start = 0
        while (true) {
            val newline = source.indexOf(NEWLINE, start)
            var end = if (newline < 0) source.length else newline
            // A Windows line ending leaves its carriage return behind; it is not text.
            if (end > start && source[end - 1] == RETURN) end--
            starts += start
            ends += end
            text += source.substring(start, end).replace(TAB, ' ')
            if (newline < 0) break
            start = newline + 1
        }
        lines = text
    }

    /** The cells [span] covers, line by line. Empty lines inside it contribute nothing. */
    fun segments(span: Span): List<Segment> {
        val from = span.offset
        val to = span.offset + span.length
        val result = ArrayList<Segment>()
        for (line in lines.indices) {
            val start = maxOf(from, starts[line])
            val end = minOf(to, ends[line])
            if (start < end) result += Segment(line, start - starts[line], end - starts[line])
        }
        return result
    }

    private companion object {
        // Built from their codes so that this file holds no escape sequences.
        val NEWLINE = Char(10)
        val RETURN = Char(13)
        val TAB = Char(9)
    }
}
