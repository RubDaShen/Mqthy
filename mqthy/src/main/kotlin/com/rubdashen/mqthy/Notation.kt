package com.rubdashen.mqthy

/**
 * README §9.6 — display, kept separate from canonical form.
 *
 * A canonical tree knows nothing about subtraction, division, radicals, precedence or
 * parentheses; it has sums, products and rational powers. What a person reads is the
 * *raised* form — the full inverse of §4.4.1's lowering table — and this is the shape
 * raising produces, one step before it becomes a string. Raising is a rendering pass: it
 * reads the canonical tree and never changes it.
 *
 * Having a tree here, rather than going straight to text, is what lets a rewrite step
 * show forms that were never built. `2¹` in `√2 · √2 → 2¹ → 2` is not a value (§8.1) —
 * but it is a perfectly good [Power], and it can be printed.
 */
internal sealed interface Notation {

    /** A non-negative number. [whole] numbers are the one thing that never needs brackets. */
    data class Numeral(val text: String, val whole: Boolean) : Notation

    /** A word standing where a number would, such as `undefined`. */
    data class Word(val text: String) : Notation

    data class Sum(val first: Notation, val rest: List<Addend>) : Notation

    data class Addend(val subtracted: Boolean, val term: Notation)

    /**
     * [tight] products write a whole-number coefficient straight against a radical or a
     * bracket, the way a value is normally read: `2√2`, `2(√2 + 1)²`. Loose ones keep
     * every dot, which is what an operation still being performed should look like:
     * `2 · √2`.
     */
    data class Product(val factors: List<Notation>, val tight: Boolean) : Notation

    data class Quotient(val top: Notation, val bottom: Notation) : Notation

    data class Negation(val operand: Notation) : Notation

    data class Power(val base: Notation, val exponent: Rational) : Notation

    data class Root(val index: Natural, val radicand: Notation) : Notation

    data class Absolute(val operand: Notation) : Notation

    /** Brackets that are part of the meaning being shown, not a precedence decision. */
    data class Group(val inner: Notation) : Notation
}

/** One factor of a product, as `base` to the power `exponent`. */
internal class Factor(
    val base: Real,
    val exponent: Rational,
    /** Show the exponent even when it is `1` or `0` — a form caught mid-rewrite, like `2¹`. */
    val literal: Boolean = false,
)

private const val RADICAL = "√"
private const val TIMES = " · "

/** What a coefficient may be written directly against. */
private const val OPENERS = "(√|"
private const val SUPERSCRIPT_DIGITS = "⁰¹²³⁴⁵⁶⁷⁸⁹"
private const val SUPERSCRIPT_MINUS = '⁻'

/**
 * README §9.6 — the canonical display of a value: `√2`, `3/4`, `√2 - 1`, and plain
 * `undefined` for an undefined one, whose reason belongs in the thought bubble.
 */
fun Value.display(): String = notation().render()

// ------------------------------------------------------------------------- raising

internal fun Value.notation(): Notation = when (this) {
    is Undefined -> Notation.Word("undefined")
    is Num -> numeral(value)
    is Pow -> productNotation(Rational.ONE, listOf(Factor(base, exponent)))
    is Mul -> productNotation(coefficient, factors.map(::factorOf))
    is Add -> sumNotation(operands)
}

internal fun numeral(value: Rational): Notation =
    if (value.sign < 0) {
        Notation.Negation(numeral(-value))
    } else {
        Notation.Numeral(value.toString(), whole = value.isInteger)
    }

internal fun factorOf(node: Real): Factor =
    if (node is Pow) Factor(node.base, node.exponent) else Factor(node, Rational.ONE)

/**
 * A product, raised: `Mul(a, Pow(b, -1))` reads `a / b`, `Mul(-1, a)` reads `-a`, and a
 * rational coefficient is split so its denominator joins the others below the line.
 *
 * This serves canonical products and products caught mid-rewrite alike, which is why it
 * takes the pieces rather than a node.
 */
internal fun productNotation(coefficient: Rational, factors: List<Factor>): Notation {
    if (factors.isEmpty()) return numeral(coefficient)

    val top = ArrayList<Notation>()
    val bottom = ArrayList<Notation>()
    for (factor in factors) {
        if (factor.exponent.sign < 0) {
            bottom += power(factor.base, -factor.exponent, literal = false)
        } else {
            top += power(factor.base, factor.exponent, factor.literal)
        }
    }

    val size = coefficient.abs()
    val over = size.numerator.magnitude
    val under = size.denominator
    if (over != Natural.ONE || top.isEmpty()) top.add(0, Notation.Numeral(over.toString(), whole = true))
    if (under != Natural.ONE) bottom.add(0, Notation.Numeral(under.toString(), whole = true))

    val numerator = top.asProduct()
    val whole = if (bottom.isEmpty()) numerator else Notation.Quotient(numerator, bottom.asProduct())
    return if (coefficient.sign < 0) Notation.Negation(whole) else whole
}

private fun List<Notation>.asProduct(): Notation =
    if (size == 1) this[0] else Notation.Product(this, tight = true)

/** `base` to a non-negative power: `x²`, `√x`, `³√(x²)`. Radicals are a display form (§4.4). */
private fun power(base: Real, exponent: Rational, literal: Boolean): Notation {
    val shown = base.notation()
    val up = exponent.numerator.magnitude
    val down = exponent.denominator
    if (down == Natural.ONE) {
        return if (up == Natural.ONE && !literal) shown else Notation.Power(shown, exponent)
    }
    val radicand = if (up == Natural.ONE) shown else Notation.Power(shown, Rational.of(up))
    return Notation.Root(down, radicand)
}

/**
 * A sum, raised: `Add(a, Mul(-1, b))` reads `a - b`. Terms keep their canonical order,
 * except that a sum never opens with a minus sign when it has a positive term to open
 * with — `1 - √2`, not `-√2 + 1`.
 */
internal fun sumNotation(operands: List<Real>): Notation {
    val addends = operands.mapTo(ArrayList()) { operand ->
        when {
            operand is Num && operand.value.sign < 0 ->
                Notation.Addend(subtracted = true, term = numeral(-operand.value))

            operand is Mul && operand.coefficient.sign < 0 ->
                Notation.Addend(
                    subtracted = true,
                    term = productNotation(-operand.coefficient, operand.factors.map(::factorOf)),
                )

            else -> Notation.Addend(subtracted = false, term = operand.notation())
        }
    }

    val firstPositive = addends.indexOfFirst { !it.subtracted }
    if (firstPositive > 0) addends.add(0, addends.removeAt(firstPositive))

    val head = addends.removeAt(0)
    return Notation.Sum(if (head.subtracted) Notation.Negation(head.term) else head.term, addends)
}

// ----------------------------------------------------------------------- rendering

/** Notation to text. Precedence and parentheses are decided here and nowhere else. */
internal fun Notation.render(): String = when (this) {
    is Notation.Numeral -> text

    is Notation.Word -> text

    is Notation.Group -> "(" + inner.render() + ")"

    is Notation.Absolute -> "|" + operand.render() + "|"

    is Notation.Negation ->
        "-" + operand.bracketedIf(operand is Notation.Sum || operand is Notation.Negation)

    is Notation.Sum -> buildString {
        append(first.bracketedIf(first is Notation.Sum))
        for (addend in rest) {
            append(if (addend.subtracted) " - " else " + ")
            append(addend.term.bracketedIf(addend.term is Notation.Sum || addend.term is Notation.Negation))
        }
    }

    is Notation.Product -> buildString {
        factors.forEachIndexed { index, factor ->
            val text = factor.bracketedIf(
                factor is Notation.Sum || factor is Notation.Negation ||
                    factor is Notation.Quotient || factor.isFraction,
            )
            if (index > 0) {
                // A whole coefficient goes straight against whatever opens with a bracket
                // or a radical sign: `2√2`, `2(√2 + 1)`, `3(√2 + 1)²`. Anything else keeps
                // its dot — `2 · 3¹` must not become `23¹`, and `4 · ⁶√8` must not read
                // as four to the sixth.
                val previous = factors[index - 1]
                val juxtaposed = tight && previous is Notation.Numeral && previous.whole && text[0] in OPENERS
                if (!juxtaposed) append(TIMES)
            }
            append(text)
        }
    }

    is Notation.Quotient ->
        top.bracketedIf(
            top is Notation.Sum || top is Notation.Negation || top is Notation.Quotient || top.isFraction,
        ) + " / " + bottom.bracketedIf(
            bottom is Notation.Sum || bottom is Notation.Product || bottom is Notation.Quotient ||
                bottom is Notation.Negation || bottom.isFraction,
        )

    is Notation.Power -> base.bracketedIf(!base.isAtomic) + exponentText(exponent)

    is Notation.Root -> {
        // A square root goes without its index; every other root wears it.
        val prefix = if (this.index == Natural.TWO) "" else superscript(this.index.toString())
        prefix + RADICAL + radicand.bracketedIf(!radicand.isAtomic)
    }
}

private fun Notation.bracketedIf(needed: Boolean): String =
    if (needed) "(" + render() + ")" else render()

/** Never needs brackets, whatever is done to it. */
private val Notation.isAtomic: Boolean
    get() = when (this) {
        is Notation.Numeral -> whole
        is Notation.Word, is Notation.Absolute, is Notation.Group -> true
        else -> false
    }

/** `3/4` is one number, but it reads as a division and has to be bracketed like one. */
private val Notation.isFraction: Boolean get() = this is Notation.Numeral && !whole

private fun exponentText(exponent: Rational): String =
    if (exponent.isInteger) superscript(exponent.toString()) else "^($exponent)"

private fun superscript(digits: String): String = buildString {
    for (character in digits) {
        append(if (character == '-') SUPERSCRIPT_MINUS else SUPERSCRIPT_DIGITS[character - '0'])
    }
}
