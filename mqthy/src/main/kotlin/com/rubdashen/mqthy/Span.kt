package com.rubdashen.mqthy

/**
 * README §7 — a source range.
 *
 * Playback highlights one *instruction* at a time, not one line at a time: showing
 * `multiply(3,4)` inside `add(1, multiply(3,4))` needs a sub-line character range. So
 * every token carries a span, every AST node carries a span covering its entire
 * subtree, and every event carries the span of the node that produced it.
 *
 * [line] is 1-based and [column] is 0-based, which is the `(line, column, length)`
 * triple §8.2 puts on the wire. [offset] is the 0-based character index of the same
 * position and is what makes spans *mergeable* — `column + length` is only meaningful
 * for a span that stays on one line, whereas `offset + length` is always exact. Treat
 * [offset] and [length] as authoritative and [line]/[column] as their presentation.
 */
data class Span(val line: Int, val column: Int, val length: Int, val offset: Int) {

    init {
        require(line >= 1) { "line is 1-based, got $line" }
        require(column >= 0) { "column is 0-based, got $column" }
        require(length >= 0) { "length cannot be negative, got $length" }
        require(offset >= 0) { "offset cannot be negative, got $offset" }
    }

    /** The character index one past the end of this span. */
    val endOffset: Int get() = offset + length

    /**
     * The span covering this one through [end] inclusive — the operation that grows a
     * node's span to cover its whole subtree. [end] must not start before this span.
     */
    fun through(end: Span): Span {
        require(end.offset >= offset) {
            "cannot extend a span backwards: $this through $end"
        }
        return Span(line, column, end.endOffset - offset, offset)
    }

    /** The `[line, column, length]` triple the event stream serialises (§8.2). */
    fun toTriple(): List<Int> = listOf(line, column, length)

    override fun toString(): String = "$line:$column+$length"
}

/**
 * README §8 — where a canonical node came from.
 *
 * The bit **styles rather than suppresses**: a synthesized node still animates, just in
 * a muted register, so a viewer can tell Mqthy's internal form from their own algebra.
 * Nothing in the world is ever silent.
 *
 * It lives here, beside [Span], because §8 is explicit that it carries the same
 * retrofit cost — add it with spans or pay for it later. The canonical `Real` layer
 * (build order step 4) is what will actually stamp it; every node the parser builds is
 * [WRITTEN] by construction, since it traces directly back to source text.
 */
enum class Provenance {
    /** Traces back to the source. Full-weight character. */
    WRITTEN,

    /** Introduced by lowering (§4.4.1 layer 2); the programmer never wrote it. */
    SYNTHESIZED,
}
