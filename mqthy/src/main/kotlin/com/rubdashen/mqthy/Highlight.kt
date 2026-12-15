package com.rubdashen.mqthy

/**
 * README §15, step 10 — what a stretch of source text is, as far as an editor needs to
 * know in order to colour it.
 *
 * This is finer than a token's kind. An identifier is one kind of token, but it may be
 * the name being declared, a type, a reference to an earlier value, or the name of an
 * argument — and telling those apart is the point of colouring them.
 */
enum class Syntax {
    /** `val`, `var`. */
    KEYWORD,

    /** The name a declaration gives its value: `e` in `val e = …`. */
    DECLARED,

    /** A type, after the colon: `natural`, `integer`, `rational`, `real` (§3). */
    TYPE,

    /** One of the eight surface functions (§4.3). */
    FUNCTION,

    /** `+`, `-`, `*`, `/` — which are the same functions, spelled differently (§4.2). */
    OPERATOR,

    NUMBER,

    /** A name used for the value it was given earlier. */
    REFERENCE,

    /** The name of an argument, before its `=`: `value` and `index` in `root(value=2, index=2)`. */
    PARAMETER,

    /** `:`, `=`, `;`, `,` and the brackets. */
    PUNCTUATION,

    /**
     * Text that is not Mqthy and cannot be: a character no token starts with, a type that
     * is not one of the four, a call of a function that is not one of the eight.
     */
    UNKNOWN,
}

/** A stretch of source, and what it is. */
data class Highlight(val span: Span, val syntax: Syntax)

/**
 * Colours [source], whatever it is.
 *
 * Text in an editor is half-typed and wrong most of the time, so this never fails: it
 * comes from the lexer's own tolerant scan ([Lexer.scan]) and from looking one token to
 * either side — never from the parser, which would give up at the first mistake and
 * leave the rest of the page without colour.
 *
 * The result is in source order. No two stretches overlap, every character that is not
 * whitespace is in exactly one of them, and none runs over the end of a line.
 */
fun highlight(source: String): List<Highlight> {
    val unknown = ArrayList<Highlight>()
    val tokens = Lexer(source).scan { span, _ -> unknown += Highlight(span, Syntax.UNKNOWN) }

    val highlights = ArrayList<Highlight>(tokens.size + unknown.size)
    var depth = 0
    for ((index, token) in tokens.withIndex()) {
        val before = tokens.getOrNull(index - 1)?.kind
        val after = tokens.getOrNull(index + 1)?.kind
        val syntax = when (token.kind) {
            TokenKind.END_OF_FILE -> continue
            TokenKind.VAL, TokenKind.VAR -> Syntax.KEYWORD
            TokenKind.FUNC -> Syntax.FUNCTION
            TokenKind.NUMBER -> Syntax.NUMBER
            TokenKind.PLUS, TokenKind.MINUS, TokenKind.STAR, TokenKind.SLASH -> Syntax.OPERATOR
            TokenKind.COLON, TokenKind.EQUALS, TokenKind.COMMA -> Syntax.PUNCTUATION

            TokenKind.LEFT_PAREN -> {
                depth++
                Syntax.PUNCTUATION
            }

            TokenKind.RIGHT_PAREN -> {
                depth = maxOf(0, depth - 1)
                Syntax.PUNCTUATION
            }

            // A declaration ends here whatever brackets were left open in it: one
            // mistake should not miscolour every line below.
            TokenKind.SEMICOLON -> {
                depth = 0
                Syntax.PUNCTUATION
            }

            TokenKind.IDENTIFIER -> when {
                before == TokenKind.VAL || before == TokenKind.VAR -> Syntax.DECLARED
                // §14: the type names are not reserved words. They are types only here.
                before == TokenKind.COLON ->
                    if (TypeName.fromSourceName(token.text) != null) Syntax.TYPE else Syntax.UNKNOWN
                // §11: there are no user-defined functions, so a name that is called is a mistake.
                after == TokenKind.LEFT_PAREN -> Syntax.UNKNOWN
                depth > 0 && after == TokenKind.EQUALS -> Syntax.PARAMETER
                else -> Syntax.REFERENCE
            }
        }
        highlights += Highlight(token.span, syntax)
    }

    highlights += unknown
    highlights.sortBy { it.span.offset }
    return highlights
}
