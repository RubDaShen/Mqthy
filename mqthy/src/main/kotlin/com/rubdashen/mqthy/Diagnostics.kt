package com.rubdashen.mqthy

/**
 * README §5 — **textual failures are errors, mathematical failures are values.**
 *
 * A syntax error has no expression to hand a value back from, so it is a real compile
 * error: report it, fail the compile. Division by zero is the opposite case — it is
 * mathematically meaningful, so it returns `undefined(division_by_zero)` as a value and
 * never comes through here.
 *
 * If you are ever tempted to throw this from the evaluator, the answer is an
 * `undefined` reason instead.
 */
class MqthyCompileError(
    val span: Span,
    override val message: String,
) : Exception("$span: $message") {

    /**
     * The error with the offending source line beneath it and a caret under [span] —
     * the form worth showing in the editor half (§9.4).
     */
    fun format(source: String): String {
        val line = source.lineSequence().elementAtOrNull(span.line - 1) ?: return message
        val caret = " ".repeat(span.column) + "^".repeat(maxOf(1, span.length))
        return "${span.line}:${span.column}: $message\n$line\n$caret"
    }
}
