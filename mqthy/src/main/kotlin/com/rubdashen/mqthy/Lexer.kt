package com.rubdashen.mqthy

/**
 * README §14 — source text to tokens, every one of them carrying a span (§7).
 *
 * v0.1 has no comments and no string literals (§11), so this stays small: whitespace,
 * punctuation, four operators, numbers, and words.
 */
class Lexer(private val source: String) {

    private var offset = 0
    private var line = 1
    private var lineStart = 0

    private val column: Int get() = offset - lineStart

    /** The tokens of a program. Text that is not one is a compile error (§5), thrown at the first thing wrong. */
    fun tokenize(): List<Token> = scan { span, message -> throw MqthyCompileError(span, message) }

    /**
     * The same tokens, for text that may not be a program at all — which is what text is
     * for most of the time it is being typed. Nothing is thrown: each stretch that is not
     * part of any token is reported to [problem], with the reason, and passed over. An
     * editor colours what is left.
     *
     * [tokenize] is this with a [problem] that throws, so there is one lexer and the two
     * cannot disagree about what a token is.
     */
    fun scan(problem: (Span, String) -> Unit): List<Token> {
        val tokens = mutableListOf<Token>()
        while (true) {
            skipWhitespace()
            if (offset >= source.length) {
                tokens += Token(TokenKind.END_OF_FILE, "", spanFrom(offset, line, column))
                return tokens
            }
            nextToken(problem)?.let { tokens += it }
        }
    }

    /** The token starting here; or `null`, having reported a character that starts none and stepped past it. */
    private fun nextToken(problem: (Span, String) -> Unit): Token? {
        val startOffset = offset
        val startLine = line
        val startColumn = column
        val c = source[offset]

        fun punctuation(kind: TokenKind): Token {
            offset++
            return Token(kind, c.toString(), spanFrom(startOffset, startLine, startColumn))
        }

        return when {
            c.isAsciiDigit() -> number(startOffset, startLine, startColumn, problem)
            c.isAsciiLetter() -> word(startOffset, startLine, startColumn)
            c == ':' -> punctuation(TokenKind.COLON)
            c == '=' -> punctuation(TokenKind.EQUALS)
            c == ';' -> punctuation(TokenKind.SEMICOLON)
            c == ',' -> punctuation(TokenKind.COMMA)
            c == '(' -> punctuation(TokenKind.LEFT_PAREN)
            c == ')' -> punctuation(TokenKind.RIGHT_PAREN)
            c == '+' -> punctuation(TokenKind.PLUS)
            c == '-' -> punctuation(TokenKind.MINUS)
            c == '*' -> punctuation(TokenKind.STAR)
            c == '/' -> punctuation(TokenKind.SLASH)
            else -> {
                problem(spanFrom(startOffset, startLine, startColumn, length = 1), "unexpected character '$c'")
                offset++
                null
            }
        }
    }

    /**
     * `number = digit { digit } [ "." digit { digit } ]` (§14).
     *
     * A trailing `.` with no digits after it is a syntax error rather than an integer
     * followed by something: `1.` cannot be the start of anything else in this grammar,
     * and saying so at the point of failure beats a confusing parse error later.
     */
    private fun number(startOffset: Int, startLine: Int, startColumn: Int, problem: (Span, String) -> Unit): Token {
        while (offset < source.length && source[offset].isAsciiDigit()) offset++
        var end = offset

        if (offset < source.length && source[offset] == '.') {
            val dotOffset = offset
            val dotColumn = column
            offset++
            if (offset >= source.length || !source[offset].isAsciiDigit()) {
                problem(
                    spanFrom(dotOffset, startLine, dotColumn, length = 1),
                    "a decimal point must be followed by at least one digit",
                )
                // Still here, so the point is passed over, and the digits before it are the number.
            } else {
                while (offset < source.length && source[offset].isAsciiDigit()) offset++
                end = offset
            }
        }

        val span = Span(startLine, startColumn, end - startOffset, startOffset)
        return Token(TokenKind.NUMBER, source.substring(startOffset, end), span)
    }

    /** `identifier = letter { letter | digit | "_" }` (§14), then keyword classification. */
    private fun word(startOffset: Int, startLine: Int, startColumn: Int): Token {
        while (offset < source.length && source[offset].isIdentifierPart()) {
            offset++
        }
        val text = source.substring(startOffset, offset)
        val kind = when {
            text == "val" -> TokenKind.VAL
            text == "var" -> TokenKind.VAR
            Func.fromSourceName(text) != null -> TokenKind.FUNC
            else -> TokenKind.IDENTIFIER
        }
        return Token(kind, text, spanFrom(startOffset, startLine, startColumn))
    }

    private fun skipWhitespace() {
        while (offset < source.length && source[offset].isWhitespace()) {
            if (source[offset] == '\n') {
                line++
                lineStart = offset + 1
            }
            offset++
        }
    }

    private fun spanFrom(
        startOffset: Int,
        startLine: Int,
        startColumn: Int,
        length: Int = offset - startOffset,
    ) = Span(startLine, startColumn, length, startOffset)
}

// §14 spells its character classes out, and they are ASCII: `digit = "0".."9"` and
// `letter = "a".."z" | "A".."Z"`. Kotlin's own isDigit()/isLetter() follow Unicode instead,
// which would quietly widen the language to every script — and hand the number layer
// digits such as U+0663 that BigInteger happens to understand. These say what the
// grammar says.

private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'

private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

/** `identifier = letter { letter | digit | "_" }` — everything after the first letter. */
private fun Char.isIdentifierPart(): Boolean = isAsciiLetter() || isAsciiDigit() || this == '_'
