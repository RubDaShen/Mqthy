package com.rubdashen.mqthy

/**
 * A small bench for the tests of the layers beneath the evaluator.
 *
 * Whole programs go through the real pipeline ([evaluate]). Single expressions are
 * walked here instead, straight into [Algebra], because what those tests want to look at
 * is the [Outcome] — the trace, the combination, the lowered form — before the evaluator
 * has turned it into events.
 */
internal class Workbench(val algebra: Algebra = Algebra()) {

    /** Runs a whole program and returns its named values, in order. */
    fun program(source: String): List<NamedValue> = evaluate(source, algebra.limits).names

    /** Runs a program and returns its last named value, e.g. `val m: integer = 3;`. */
    fun declare(source: String): NamedValue = program(source).last()

    /** Evaluates one expression, e.g. `add(1, multiply(3, 4))`. It may not use names. */
    fun run(expression: String): Outcome =
        walk(parse("val it = $expression;").declarations.single().initializer)

    fun value(expression: String): Value = run(expression).value

    fun real(expression: String): Real = value(expression) as Real

    /** `natural, 13` — or `undefined(division_by_zero)` — the way §13 writes its expectations. */
    fun describe(expression: String): String = describe(value(expression))

    fun describe(value: Value): String = when (value) {
        is Undefined -> value.toString()
        is Real -> value.tightestType.sourceName + ", " + value.display()
    }

    /** The same, for a named value: the type the name goes by, then the display. */
    fun describe(named: NamedValue): String = when (named.value) {
        is Undefined -> named.type.sourceName
        is Real -> named.type.sourceName + ", " + named.value.display()
    }

    private fun walk(expression: Expr): Outcome = when (expression) {
        is NumberLit -> Outcome(
            algebra.literal(expression.toRational(), expression.span),
            trace = emptyList(),
            combination = expression.text,
            loweredForm = null,
        )

        is VarRef -> error("an expression on the bench has no names: '${expression.name}'")

        is Call -> algebra.apply(
            expression.function,
            expression.arguments.map { walk(it.value).value },
            expression.span,
        )
    }
}
