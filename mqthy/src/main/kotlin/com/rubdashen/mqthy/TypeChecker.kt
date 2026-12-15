package com.rubdashen.mqthy

/**
 * README §3 — what a value's type came out as: a place in the lattice, or `undefined`
 * with its reason.
 *
 * This is the **computed** type: the tightest one the value actually inhabits, decided
 * after simplification and by nothing else. It is a fact about the value, so it goes
 * wherever the value goes, whatever name the value is later given.
 */
sealed interface ComputedType {

    /** As §13 writes it: `natural`, or `undefined(narrowing)`. */
    val sourceName: String

    data class Numeric(val type: TypeName) : ComputedType {
        override val sourceName: String get() = type.sourceName
    }

    data class Undefined(val reason: UndefinedReason) : ComputedType {
        override val sourceName: String get() = "undefined(${reason.sourceName})"
    }
}

val Value.computedType: ComputedType
    get() = when (this) {
        is Real -> ComputedType.Numeric(tightestType)
        is Undefined -> ComputedType.Undefined(reason)
    }

/**
 * README §3, §8.1 — a value that has become a named citizen.
 *
 * It carries the two types §3 gives every value:
 *
 *  - [declaredType] — the annotation, if one was written;
 *  - [computedType] — what the value itself is.
 *
 * and [type], the one the name goes by: the annotation where there is one and the value
 * passed it, the computed type otherwise. `val m: integer = 3` is an `integer` named `m`
 * holding a value that is, and remains, a `natural`.
 */
class NamedValue internal constructor(
    val name: String,
    val declaredType: TypeName?,
    /** What the name is bound to: the value, or the `undefined` its annotation made of it. */
    val value: Value,
) {
    val computedType: ComputedType get() = value.computedType

    val type: ComputedType
        get() = if (value is Real && declaredType != null) ComputedType.Numeric(declaredType) else computedType

    override fun toString(): String = "$name: ${type.sourceName} = ${value.display()}"
}

/**
 * README §6 — the stage between the parser and the evaluator, in its two halves.
 *
 * **Before anything is evaluated, [check]** settles what can be settled from the text
 * alone. In v0.1 that is names. Types cannot fail here: every function takes and returns
 * `real` (§4.3), and an annotation is not a claim to be verified in advance — it is a
 * filter applied to a value, and whether a value passes is a mathematical question.
 *
 * **As each value is bound, [bind]** applies that filter (§3). Widening is implicit and
 * always safe. Narrowing — a value that does not fit — is `undefined(narrowing)`, a
 * value like any other, and never an error.
 *
 * The filter does not travel with the value. It is applied once, where the name is
 * declared, and what passes through is the same value it was before. Anything else
 * would break substitution exactly as §4.6 describes: `val m: integer = 3` followed by
 * `val n: natural = m` would differ from `val n: natural = 3` only in whether an
 * intermediate got a name.
 */
class TypeChecker(val limits: Limits = Limits.DEFAULT) {

    private val oracle = SignOracle(limits)

    // ---------------------------------------------------------------- before: names

    /**
     * Checks that every name is declared exactly once, and before it is used. Returns
     * the program unchanged, or throws [MqthyCompileError].
     *
     * These are textual failures, so they are errors (§5): a name that refers to nothing
     * has no value to hand back, mathematical or otherwise. And a second `val a` would be
     * rebinding under another name, which §11 defers to v0.2 — where it is meant to be a
     * headline feature, not something that slipped in early.
     */
    fun check(program: Program): Program {
        val everywhere = HashMap<String, Declaration>()
        for (declaration in program.declarations) everywhere.putIfAbsent(declaration.name, declaration)

        val declared = HashSet<String>()
        for (declaration in program.declarations) {
            if (declaration.name in declared) {
                val first = everywhere.getValue(declaration.name)
                throw MqthyCompileError(
                    declaration.nameSpan,
                    "'" + declaration.name + "' is already declared on line " + first.span.line +
                        ". A name is declared once; rebinding arrives in v0.2.",
                )
            }
            checkNames(declaration.initializer, declaration, declared, everywhere)
            declared += declaration.name
        }
        return program
    }

    private fun checkNames(
        expression: Expr,
        within: Declaration,
        declared: Set<String>,
        everywhere: Map<String, Declaration>,
    ) {
        when (expression) {
            is NumberLit -> Unit

            is Call -> expression.arguments.forEach { checkNames(it.value, within, declared, everywhere) }

            is VarRef -> {
                if (expression.name in declared) return
                val later = everywhere[expression.name]
                val problem = when {
                    expression.name == within.name -> "cannot be used in its own declaration"
                    later != null -> "is used before its declaration on line " + later.span.line
                    else -> "is not declared"
                }
                throw MqthyCompileError(expression.span, "'" + expression.name + "' " + problem)
            }
        }
    }

    // ------------------------------------------------------------ during: the filter

    /**
     * Applies [declaration]'s annotation to the [value] its initializer came to.
     *
     * - No annotation: the value is bound as it is, and its type is its computed type.
     * - An `undefined` value stays that `undefined`. An annotation cannot rescue it, and
     *   does not get to replace its reason with a less useful one.
     * - A value that fits is bound unchanged — the *same* value, not a widened copy.
     * - A value that provably does not fit becomes `undefined(narrowing)`. Nothing takes
     *   an absolute value or rounds on anyone's behalf (§4.6).
     * - A value that cannot be shown to fit *or* not to becomes `undefined(type_unknown)`.
     *
     * A new `undefined` points at the annotation: that is where it went wrong.
     */
    fun bind(declaration: Declaration, value: Value): NamedValue {
        val declared = declaration.declaredType
        if (declared == null || value !is Real) return NamedValue(declaration.name, declared, value)

        val origin = Origin(declaration.declaredTypeSpan ?: declaration.span, Provenance.WRITTEN)
        val bound = when (fits(value, declared)) {
            Fit.YES -> value
            Fit.NO -> Undefined(UndefinedReason.NARROWING, origin)
            Fit.UNKNOWN -> Undefined(UndefinedReason.TYPE_UNKNOWN, origin)
        }
        return NamedValue(declaration.name, declared, bound)
    }

    internal enum class Fit { YES, NO, UNKNOWN }

    /**
     * Whether [value] belongs to [declared].
     *
     * A rational is exactly what it is, so for one this is always [Fit.YES] or [Fit.NO].
     *
     * A tree is harder. Its computed type is `real` because five rules could not make
     * it anything tighter — which is a statement about the rules, not about the number.
     * It is never accepted into a narrower type: that would take turning it into a
     * rational, which is canonicalisation's job and one it has already declined. The
     * only question left is whether it can be *shown* not to belong:
     *
     *  - to no narrower type at all, by being provably irrational ([provenIrrational]);
     *  - to `integer` or `natural`, by being pinned strictly between two whole numbers,
     *    or to `natural` by being pinned below zero — tier 2's intervals again (§4.4.1),
     *    and like the sign test, an exact decision rather than an approximation.
     *
     * Shown, it is [Fit.NO]. Not shown, it is [Fit.UNKNOWN], and says so.
     */
    internal fun fits(value: Real, declared: TypeName): Fit {
        if (value.tightestType.widensTo(declared)) return Fit.YES
        if (value is Num) return Fit.NO

        if (provenIrrational(value)) return Fit.NO
        if (declared == TypeName.RATIONAL) return Fit.UNKNOWN
        return if (provenNotWhole(value, orNegative = declared == TypeName.NATURAL)) Fit.NO else Fit.UNKNOWN
    }

    /**
     * Whether some enclosure of [value] contains no whole number at all — or, when
     * [orNegative], lies entirely below zero.
     *
     * One-sided, exactly as the sign test is. An interval can prove a value is *not* a
     * whole number by missing them all. It can never prove that a value *is* one: an
     * interval around `1` contains `1` at every precision. So a tree that is secretly
     * whole exhausts any budget, and that is not a tuning problem.
     */
    private fun provenNotWhole(value: Real, orNegative: Boolean): Boolean {
        var bits = limits.startPrecisionBits
        while (true) {
            val interval = oracle.enclose(value, Grid(bits))
            if (interval != null) {
                if (orNegative && interval.high.sign < 0) return true
                if (WHOLE.ceiling(interval.low) > WHOLE.floor(interval.high)) return true
            }
            if (bits > limits.maxPrecisionBits / 2) return false
            bits *= 2
        }
    }

    private companion object {
        /** The grid whose points are the whole numbers. */
        val WHOLE = Grid(0)
    }
}

/**
 * Whether [value] is **provably** not a rational number.
 *
 * Sound and deliberately small. It knows one fact and three ways to carry it:
 *
 *  - *A root that did not come out exactly is irrational.* A canonical `Pow` over a
 *    rational base has a fractional exponent — whole powers fold — and its base is not
 *    a perfect power, or rule 5 would have extracted it. By unique factorisation, that
 *    is precisely when `b^(p/q)` is irrational.
 *  - A non-zero rational times an irrational is irrational.
 *  - A rational plus an irrational is irrational.
 *  - The reciprocal of an irrational is irrational.
 *
 * So `√2`, `2√2`, `√2 - 1` and `1 / (√2 - 1)` are all proven. `√2 + √3` is not: it is
 * irrational, but two different radicals can cancel in ways one cannot — `√2 · √8` is
 * `4` — and telling the cases apart takes machinery v0.1 does not have. Returning
 * `false` never means "rational". It means "not shown".
 */
internal fun provenIrrational(value: Real): Boolean = when (value) {
    is Num -> false

    is Pow -> when {
        value.base is Num -> !value.exponent.isInteger
        else -> value.exponent == MINUS_ONE && provenIrrational(value.base)
    }

    // Canonically, a rational coefficient is never zero.
    is Mul -> value.operands.size == 2 && value.operands[0] is Num && provenIrrational(value.operands[1])

    // Exactly one term beside the constant, which canonically comes last.
    is Add -> value.operands.size == 2 && value.operands[1] is Num && provenIrrational(value.operands[0])
}

private val MINUS_ONE: Rational = Rational.of(-1)
