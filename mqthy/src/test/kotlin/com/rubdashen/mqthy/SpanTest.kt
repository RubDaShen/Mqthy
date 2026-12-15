package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

/**
 * README §7 — the spans are the point of doing this first.
 *
 * The strongest statement of "a node's span covers its entire subtree" is that slicing
 * the source with the span reproduces exactly the text the programmer wrote for that
 * node, so that is what these assert.
 */
class SpanTest {

    private fun Span.textIn(source: String): String = source.substring(offset, endOffset)

    @Test
    fun `every node span slices back to the source text that produced it`() {
        val source = "val f = add(1, multiply(3, 4));"
        val declaration = parse(source).declarations.single()

        assertEquals(source, declaration.span.textIn(source))

        val add = declaration.initializer as Call
        assertEquals("add(1, multiply(3, 4))", add.span.textIn(source))

        val one = add.arguments[0].value
        assertEquals("1", one.span.textIn(source))

        val multiply = add.arguments[1].value as Call
        assertEquals("multiply(3, 4)", multiply.span.textIn(source))
        assertEquals("3", multiply.arguments[0].value.span.textIn(source))
        assertEquals("4", multiply.arguments[1].value.span.textIn(source))
    }

    @Test
    fun `the sub-line range that section 7 exists for`() {
        // Highlighting `multiply(3,4)` inside `add(1, multiply(3,4))` is exactly the
        // case a line-granular span cannot express.
        val source = "val f = add(1, multiply(3, 4));"
        val add = parse(source).declarations.single().initializer as Call
        val multiply = add.arguments[1].value as Call

        assertEquals(Span(1, 15, 14, 15), multiply.span)
        assertEquals(Span(1, 8, 22, 8), add.span)
        assertEquals(Span(1, 0, 31, 0), parse(source).declarations.single().span)
    }

    @Test
    fun `an operator expression spans both operands`() {
        val source = "val g = 1 + 3 * 4;"
        val add = parse(source).declarations.single().initializer as Call
        assertEquals("1 + 3 * 4", add.span.textIn(source))

        val multiply = add.arguments[1].value as Call
        assertEquals("3 * 4", multiply.span.textIn(source))
    }

    @Test
    fun `a parenthesised group spans its parentheses`() {
        // The parens leave no node behind, but they are part of what was written.
        val source = "val a = (1 + 3) * 4;"
        val multiply = parse(source).declarations.single().initializer as Call
        assertEquals("(1 + 3)", multiply.arguments[0].value.span.textIn(source))
    }

    @Test
    fun `a unary minus spans the sign as well as the operand`() {
        val source = "val b: integer = -4;"
        val negate = parse(source).declarations.single().initializer as Call
        assertEquals("-4", negate.span.textIn(source))
        assertEquals("4", negate.arguments.single().value.span.textIn(source))
    }

    @Test
    fun `spans survive crossing lines`() {
        val source = "val f = add(1,\n  multiply(3, 4));"
        val declaration = parse(source).declarations.single()
        assertEquals(source, declaration.span.textIn(source))

        val multiply = (declaration.initializer as Call).arguments[1].value as Call
        assertEquals("multiply(3, 4)", multiply.span.textIn(source))
        assertEquals(2, multiply.span.line)
        assertEquals(2, multiply.span.column)
    }

    @Test
    fun `through extends a span to cover another`() {
        val start = Span(1, 4, 3, 4)
        val end = Span(1, 12, 2, 12)
        assertEquals(Span(1, 4, 10, 4), start.through(end))
    }

    @Test
    fun `through keeps the start position when the end is on a later line`() {
        val start = Span(1, 0, 3, 0)
        val end = Span(3, 5, 2, 40)
        val merged = start.through(end)
        assertEquals(1, merged.line)
        assertEquals(0, merged.column)
        assertEquals(42, merged.length)
    }

    @Test
    fun `through refuses to run backwards`() {
        val later = Span(1, 10, 1, 10)
        val earlier = Span(1, 2, 1, 2)
        assertThrows(IllegalArgumentException::class.java) { later.through(earlier) }
    }

    @Test
    fun `the wire form is the line column length triple`() {
        // §8.2 puts `[line, column, length]` on every event.
        assertEquals(listOf(1, 15, 14), Span(1, 15, 14, 15).toTriple())
    }
}
