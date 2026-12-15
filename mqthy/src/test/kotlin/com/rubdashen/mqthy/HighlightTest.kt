package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Random

/** README §15, step 10 — syntax highlighting: what each stretch of source is, right or wrong. */
class HighlightTest {

    /** Each coloured stretch as `text:SYNTAX`, in order. */
    private fun painted(source: String): List<String> =
        highlight(source).map { source.substring(it.span.offset, it.span.endOffset) + ":" + it.syntax }

    private fun syntaxOf(source: String, text: String): List<Syntax> =
        highlight(source).filter { source.substring(it.span.offset, it.span.endOffset) == text }.map { it.syntax }

    /** The text of every stretch of one kind, in order. */
    private fun textsOf(source: String, syntax: Syntax): List<String> =
        highlight(source).filter { it.syntax == syntax }.map { source.substring(it.span.offset, it.span.endOffset) }

    @Test
    fun `a declaration, piece by piece`() {
        assertEquals(
            listOf(
                "val:KEYWORD", "a:DECLARED", "::PUNCTUATION", "natural:TYPE", "=:PUNCTUATION",
                "add:FUNCTION", "(:PUNCTUATION", "1:NUMBER", ",:PUNCTUATION", "b:REFERENCE", "):PUNCTUATION",
                ";:PUNCTUATION",
            ),
            painted("val a: natural = add(1, b);"),
        )
    }

    @Test
    fun `the acceptance program`() {
        val source =
            "val a: natural = 3;\nval b: integer = -4;\nval c: rational = 0.5;\n" +
                "val e = multiply(root(value=2, index=2), root(value=2, index=2));"

        assertEquals(listOf("val", "val", "val", "val"), textsOf(source, Syntax.KEYWORD))
        assertEquals(listOf("a", "b", "c", "e"), textsOf(source, Syntax.DECLARED))
        assertEquals(listOf("natural", "integer", "rational"), textsOf(source, Syntax.TYPE))
        assertEquals(listOf("multiply", "root", "root"), textsOf(source, Syntax.FUNCTION))
        assertEquals(listOf("3", "4", "0.5", "2", "2", "2", "2"), textsOf(source, Syntax.NUMBER))
        assertEquals(listOf("value", "index", "value", "index"), textsOf(source, Syntax.PARAMETER))
        assertEquals(listOf("-"), textsOf(source, Syntax.OPERATOR))
        assertTrue(textsOf(source, Syntax.UNKNOWN).isEmpty())
        assertTrue(textsOf(source, Syntax.REFERENCE).isEmpty())
    }

    @Test
    fun `operators are their own colour, being functions spelled differently`() {
        assertEquals(
            listOf(
                "1:NUMBER", "+:OPERATOR", "3:NUMBER", "*:OPERATOR", "4:NUMBER",
                "-:OPERATOR", "x:REFERENCE", "/:OPERATOR", "2:NUMBER",
            ),
            painted("1 + 3 * 4 - x / 2"),
        )
    }

    @Test
    fun `a type name is a type only after a colon`() {
        // §14: the four type names are not reserved, so `natural` can be a value's name too.
        val source = "val natural: natural = 3;\nval x = natural;"
        assertEquals(listOf(Syntax.DECLARED, Syntax.TYPE, Syntax.REFERENCE), syntaxOf(source, "natural"))
    }

    @Test
    fun `an argument's name is told from a reference by the equals after it`() {
        val source = "val value = 2;\nval d = root(value=value, index=2);"
        // Declared, then the argument's name, then a reference to the value so named.
        assertEquals(listOf(Syntax.DECLARED, Syntax.PARAMETER, Syntax.REFERENCE), syntaxOf(source, "value"))

        // Outside any brackets, a name before an `=` is not an argument.
        assertEquals(listOf(Syntax.REFERENCE), syntaxOf("x = 3", "x"))
        // And inside nested ones it still is.
        assertEquals(listOf(Syntax.PARAMETER), syntaxOf("val d = add(1, root(value=2, index=2));", "value"))
    }

    @Test
    fun `what cannot be Mqthy is marked as such`() {
        // A type that is not one of the four.
        assertEquals(listOf(Syntax.UNKNOWN), syntaxOf("val a: complex = 3;", "complex"))
        // A function that is not one of the eight: a name with an argument list after it.
        assertEquals(listOf(Syntax.UNKNOWN), syntaxOf("val b = sqroot(2);", "sqroot"))
        // A character no token starts with.
        assertEquals(listOf("3:NUMBER", "#:UNKNOWN", ";:PUNCTUATION"), painted("val a = 3#;").drop(3))
        assertEquals(listOf(Syntax.UNKNOWN), syntaxOf("val a = 3 ^ 2;", "^"))
        // A decimal point with nothing after it: the digits are still a number.
        assertEquals(listOf("1:NUMBER", ".:UNKNOWN", ";:PUNCTUATION"), painted("val a = 1.;").drop(3))
    }

    @Test
    fun `text that is still being typed is coloured as far as it goes`() {
        assertEquals(listOf("val:KEYWORD"), painted("val"))
        assertEquals(
            listOf("val:KEYWORD", "e:DECLARED", "=:PUNCTUATION", "multiply:FUNCTION", "(:PUNCTUATION"),
            painted("val e = multiply("),
        )
        assertEquals(listOf("va:REFERENCE"), painted("va"))
        assertTrue(highlight("").isEmpty())
        assertTrue(highlight("  \n\n   ").isEmpty())
    }

    @Test
    fun `one mistake does not miscolour the lines after it`() {
        // The bracket left open on the first line is forgotten at its semicolon.
        val source = "val a = add(1, 2;\nval b = 3;\nx = 1"
        assertEquals(listOf(Syntax.REFERENCE), syntaxOf(source, "x"))
        assertEquals(listOf(Syntax.DECLARED), syntaxOf(source, "b"))
        // Too many closing brackets do not go below none: the next opening one still opens.
        assertEquals(listOf(Syntax.PARAMETER), syntaxOf("val a = 1)));\nval b = root(value=2, index=2);", "value"))
        assertEquals(listOf(Syntax.PARAMETER), syntaxOf("val a = 1))) + root(value=2, index=2);", "value"))
    }

    @Test
    fun `var declares a name just as val does`() {
        // §4.1: both parse, and mean the same in v0.1.
        assertEquals(
            listOf("var:KEYWORD", "h:DECLARED", "=:PUNCTUATION", "3:NUMBER", ";:PUNCTUATION"),
            painted("var h = 3;"),
        )
    }

    @Test
    fun `every stretch is on one line and says where it is`() {
        val source = "val a = 3;\n  val b = add(a,\n    1);"
        for (highlight in highlight(source)) {
            val text = source.substring(highlight.span.offset, highlight.span.endOffset)
            assertTrue('\n' !in text)
            val line = source.lines()[highlight.span.line - 1]
            assertEquals(text, line.substring(highlight.span.column, highlight.span.column + highlight.span.length))
        }
    }

    @Test
    fun `on text the lexer accepts, the stretches are exactly its tokens`() {
        val programs = listOf(
            "val a: natural = 3;\nval b: integer = -4;\nval c: rational = 0.5;",
            "val e = multiply(root(value=2, index=2), root(value=2, index=2));",
            "val f = add(1, multiply(3, 4));",
            "val g = (1 + 2) * 3 / 4 - 5;",
            "var h = abs(negate(pow(2, 3)));",
            "val natural: natural = 3; val x = natural",
        )
        for (program in programs) {
            val tokens = Lexer(program).tokenize().filter { it.kind != TokenKind.END_OF_FILE }
            assertEquals(tokens.map { it.span }, highlight(program).map { it.span }, program)
        }
    }

    @Test
    fun `the strict lexer still stops at the first thing wrong`() {
        // One lexer, two ways of taking a problem: the tolerant scan must not have softened this one.
        val character = assertThrows<MqthyCompileError> { Lexer("val a = 3#;").tokenize() }
        assertEquals("unexpected character '#'", character.message)
        val point = assertThrows<MqthyCompileError> { Lexer("val a = 1.;").tokenize() }
        assertEquals("a decimal point must be followed by at least one digit", point.message)
        assertEquals(Span(1, 9, 1, 9), point.span)

        // And the tolerant one reports the same problems, in order, without stopping.
        val problems = ArrayList<String>()
        val tokens = Lexer("val a = 1.; @ val b = 2$").scan { span, message -> problems += "${span.column}: $message" }
        assertEquals(
            listOf(
                "9: a decimal point must be followed by at least one digit",
                "12: unexpected character '@'",
                "23: unexpected character '$'",
            ),
            problems,
        )
        assertEquals("val a = 1 ; val b = 2", tokens.dropLast(1).joinToString(" ") { it.text })
        assertEquals(TokenKind.END_OF_FILE, tokens.last().kind)
    }

    @Test
    fun `whatever the text, nothing is thrown and nothing is missed`() {
        val random = Random(1_414_213_562L)
        val words = "val var add root value index natural abc x1 _ 0 12 3.5 . : = ; , ( ) + - * / # @ ^ é √"
        val alphabet = words.split(" ") + listOf(" ", "  ", "\t", "\n", "\r", "\"")
        repeat(4_000) {
            val source = (0 until random.nextInt(30)).joinToString("") { alphabet[random.nextInt(alphabet.size)] }
            val highlights = highlight(source)

            // In order, and never overlapping.
            highlights.zipWithNext { a, b -> assertTrue(a.span.endOffset <= b.span.offset, "overlap in '$source'") }

            // Every character that is not whitespace is in exactly one stretch; no whitespace is in any.
            val covered = BooleanArray(source.length)
            for (highlight in highlights) {
                assertTrue(highlight.span.length > 0, "an empty stretch in '$source'")
                for (index in highlight.span.offset until highlight.span.endOffset) covered[index] = true
            }
            for ((index, character) in source.withIndex()) {
                assertEquals(!character.isWhitespace(), covered[index], "character $index of '$source'")
            }
        }
    }
}
