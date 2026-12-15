package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class LexerTest {

    private fun kinds(source: String): List<TokenKind> =
        Lexer(source).tokenize().map { it.kind }

    @Test
    fun `classifies keywords, functions and identifiers`() {
        assertEquals(
            listOf(
                TokenKind.VAL,
                TokenKind.IDENTIFIER,
                TokenKind.COLON,
                TokenKind.IDENTIFIER,
                TokenKind.EQUALS,
                TokenKind.FUNC,
                TokenKind.LEFT_PAREN,
                TokenKind.NUMBER,
                TokenKind.COMMA,
                TokenKind.NUMBER,
                TokenKind.RIGHT_PAREN,
                TokenKind.SEMICOLON,
                TokenKind.END_OF_FILE,
            ),
            kinds("val a: natural = add(1, 2);"),
        )
    }

    @Test
    fun `type names are contextual, not reserved`() {
        // `natural` is only a type after a ':' (§14), so it stays a plain identifier.
        val tokens = Lexer("val natural: natural = 3;").tokenize()
        assertEquals(TokenKind.IDENTIFIER, tokens[1].kind)
        assertEquals(TokenKind.IDENTIFIER, tokens[3].kind)
    }

    @Test
    fun `all eight surface functions lex as FUNC`() {
        val names = listOf("add", "subtract", "multiply", "divide", "negate", "abs", "pow", "root")
        for (name in names) {
            assertEquals(TokenKind.FUNC, Lexer(name).tokenize().first().kind, name)
        }
    }

    @Test
    fun `spans carry line, column, length and offset`() {
        val tokens = Lexer("val a = 3;").tokenize()
        assertEquals(Span(1, 0, 3, 0), tokens[0].span, "val")
        assertEquals(Span(1, 4, 1, 4), tokens[1].span, "a")
        assertEquals(Span(1, 6, 1, 6), tokens[2].span, "=")
        assertEquals(Span(1, 8, 1, 8), tokens[3].span, "3")
        assertEquals(Span(1, 9, 1, 9), tokens[4].span, ";")
    }

    @Test
    fun `columns reset on each line while offsets keep counting`() {
        val tokens = Lexer("val a = 3;\nval b = 4;").tokenize()
        val secondVal = tokens.first { it.span.line == 2 }
        // Back at column 0 on line 2, but offset 11 — past the newline at offset 10.
        assertEquals(Span(2, 0, 3, 11), secondVal.span)
        val secondName = tokens.first { it.span.line == 2 && it.text == "b" }
        assertEquals(Span(2, 4, 1, 15), secondName.span)
    }

    @Test
    fun `decimal literals lex as one number token`() {
        val tokens = Lexer("0.5").tokenize()
        assertEquals(TokenKind.NUMBER, tokens[0].kind)
        assertEquals("0.5", tokens[0].text)
        assertEquals(Span(1, 0, 3, 0), tokens[0].span)
    }

    @Test
    fun `a decimal point with no digits after it is a compile error`() {
        val error = assertThrows<MqthyCompileError> { Lexer("val a = 1.;").tokenize() }
        assertTrue(error.message.contains("decimal point"), error.message)
        assertEquals(9, error.span.column)
    }

    @Test
    fun `an unknown character is a compile error naming it`() {
        val error = assertThrows<MqthyCompileError> { Lexer("val a = 3 % 2;").tokenize() }
        assertTrue(error.message.contains("'%'"), error.message)
        assertEquals(10, error.span.column)
    }

    @Test
    fun `formatted errors point a caret at the span`() {
        val source = "val a = 3 % 2;"
        val error = assertThrows<MqthyCompileError> { Lexer(source).tokenize() }
        val formatted = error.format(source)
        assertTrue(formatted.contains(source), formatted)
        assertTrue(formatted.contains("\n" + " ".repeat(10) + "^"), formatted)
    }

    @Test
    fun `letters are ASCII only, as the grammar says`() {
        // §14 — `letter = "a".."z" | "A".."Z"`. A Unicode-aware isLetter() would let a
        // Spanish enye through and quietly widen the language. Built from its code
        // point so this file stays ASCII.
        val enye = Char(0x00F1)
        assertTrue(enye.isLetter(), "the probe must be a letter to Unicode")

        val error = assertThrows<MqthyCompileError> { Lexer("val $enye = 3;").tokenize() }
        assertTrue(error.message.contains("unexpected character"), error.message)
        assertEquals(4, error.span.column)

        // ...including in the middle of a name, where it must not be swallowed.
        val inside = assertThrows<MqthyCompileError> { Lexer("val a${enye}o = 3;").tokenize() }
        assertEquals(5, inside.span.column)
    }

    @Test
    fun `digits are ASCII only, as the grammar says`() {
        // §14 — `digit = "0".."9"`. U+0663 is ARABIC-INDIC DIGIT THREE: a digit to
        // Unicode, and to BigInteger, but not to Mqthy.
        val arabicThree = Char(0x0663)
        assertTrue(arabicThree.isDigit(), "the probe must be a digit to Unicode")

        val error = assertThrows<MqthyCompileError> { Lexer("val a = $arabicThree;").tokenize() }
        assertTrue(error.message.contains("unexpected character"), error.message)
        assertEquals(8, error.span.column)

        val inside = assertThrows<MqthyCompileError> { Lexer("val a = 1$arabicThree;").tokenize() }
        assertEquals(9, inside.span.column)
    }
}
