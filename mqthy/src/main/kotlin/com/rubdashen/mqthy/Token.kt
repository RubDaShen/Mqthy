package com.rubdashen.mqthy

/**
 * README §14 — the terminals of the grammar.
 *
 * `val`, `var` and the eight surface function names (§4.3) are reserved: the grammar
 * gives `funcname` its own production, so an identifier can never shadow one. The four
 * type names are *not* reserved — they are only meaningful after a `:`, so
 * `val natural: natural = 3;` is legal.
 */
enum class TokenKind {
    VAL,
    VAR,

    /** One of the eight surface functions (§4.3). */
    FUNC,

    IDENTIFIER,
    NUMBER,

    COLON,
    EQUALS,
    SEMICOLON,
    COMMA,
    LEFT_PAREN,
    RIGHT_PAREN,

    PLUS,
    MINUS,
    STAR,
    SLASH,

    END_OF_FILE,
}

/** A terminal plus the source range it occupies (§7). */
data class Token(val kind: TokenKind, val text: String, val span: Span) {
    override fun toString(): String = "${kind.name}('$text') @$span"
}
