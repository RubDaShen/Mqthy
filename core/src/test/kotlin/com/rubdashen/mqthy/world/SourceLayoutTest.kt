package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.Span
import com.rubdashen.mqthy.evaluate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §7, §9.4 — from a span to the cells it covers. */
class SourceLayoutTest {

    @Test
    fun `a span is found on its line`() {
        val source = "val f = add(1, multiply(3, 4));"
        val layout = SourceLayout(source)
        assertEquals(listOf(source), layout.lines)
        assertEquals(listOf(Segment(0, 15, 29)), layout.segments(Span(1, 15, 14, 15)))
        assertEquals(listOf(Segment(0, 0, 31)), layout.segments(Span(1, 0, 31, 0)))
        // A span with nothing in it covers nothing.
        assertTrue(layout.segments(Span(1, 5, 0, 5)).isEmpty())
    }

    @Test
    fun `a span that crosses lines is split between them`() {
        val source = "val f = add(1,\n  multiply(3, 4));"
        val layout = SourceLayout(source)
        assertEquals(listOf("val f = add(1,", "  multiply(3, 4));"), layout.lines)

        // The whole `add(...)`: the tail of line 0, and line 1 up to and including its
        // closing bracket — everything but the semicolon.
        val whole = Span(1, 8, 24, 8)
        assertEquals("add(1,\n  multiply(3, 4))", source.substring(whole.offset, whole.offset + whole.length))
        assertEquals(listOf(Segment(0, 8, 14), Segment(1, 0, 17)), layout.segments(whole))
        assertEquals("  multiply(3, 4))", layout.lines[1].substring(0, 17))

        // And the same thing through the real evaluator: the outer absorb's span.
        val absorb = Timeline(evaluate(source).events).beats[4]
        assertEquals(listOf(Segment(0, 8, 14), Segment(1, 0, 17)), layout.segments(absorb.span))
    }

    @Test
    fun `an empty line inside a span contributes nothing`() {
        val source = "val f = add(1,\n\n  2);"
        val layout = SourceLayout(source)
        val call = Timeline(evaluate(source).events).beats[2].span
        assertEquals(listOf(Segment(0, 8, 14), Segment(2, 0, 4)), layout.segments(call))
    }

    @Test
    fun `carriage returns are not text, and a tab is one cell`() {
        val tab = Char(9)
        val source = "val a = 1;" + Char(13) + Char(10) + tab + "val b = 2;" + Char(13) + Char(10)
        val layout = SourceLayout(source)
        assertEquals(listOf("val a = 1;", " val b = 2;", ""), layout.lines)

        // `b` on the second line: offset 12 (line start) + 1 (tab) + 4.
        val b = Span(2, 5, 1, 17)
        assertEquals("b", source.substring(b.offset, b.offset + 1))
        assertEquals(listOf(Segment(1, 5, 6)), layout.segments(b))
    }

    @Test
    fun `every beat's span lands on the text it names`() {
        // Whatever the evaluator hands over, the cells it lights are the characters it meant.
        val source = "val a = 3;\nval e = multiply(\n  root(value=2, index=2),\n  add(a, 1)\n);\n"
        val layout = SourceLayout(source)
        for (beat in Timeline(evaluate(source).events).beats) {
            val lit = layout.segments(beat.span).joinToString("") {
                layout.lines[it.line].substring(it.startColumn, it.endColumn)
            }
            val meant = source.substring(beat.span.offset, beat.span.endOffset).replace("\n", "")
            assertEquals(meant, lit, "beat ${beat.index}")
        }
    }
}
