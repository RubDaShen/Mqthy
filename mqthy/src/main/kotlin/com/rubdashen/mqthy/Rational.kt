package com.rubdashen.mqthy

/**
 * README §3, §10 — a rational number: two integers, always reduced by GCD.
 *
 * Canonical form, enforced on every construction path:
 *
 *  - the [denominator] is positive — the sign lives in the [numerator], once;
 *  - `gcd(|numerator|, denominator) = 1`;
 *  - zero is `0/1`.
 *
 * With those held, **equality is structural**: `6/8` and `3/4` are not merely equal
 * values, they are the same two fields. That is more than tidiness. Without reduction
 * `a/b + c/d = (ad + cb)/(bd)` grows denominators exponentially (§10.3), and the
 * expression trees built over these would see `x + x` and `2·x` as different objects.
 *
 * The denominator is typed [Natural] rather than [Integer]. A positive integer's
 * magnitude *is* a natural (§10.2), so the type states the invariant instead of leaving a
 * comment to do it.
 *
 * This is the leaf every `Real` tree bottoms out in, and so the last stop for §1's
 * thesis: `0.5` arrives as exactly `1/2` ([fromDecimal]), and nothing in this file is
 * able to turn a value into a `Double`.
 */
class Rational private constructor(
    val numerator: Integer,
    val denominator: Natural,
) : Comparable<Rational> {

    val isZero: Boolean get() = numerator.isZero

    /** `-1`, `0` or `1`. */
    val sign: Int get() = numerator.sign

    /** True when this is a whole number, i.e. its denominator is `1`. */
    val isInteger: Boolean get() = denominator == Natural.ONE

    /**
     * §3 — the **tightest** type this value inhabits: where the number itself sits in
     * `natural ⊂ integer ⊂ rational`, whatever it happened to be declared as. Never
     * [TypeName.REAL]; a rational is at most rational.
     *
     * This is what makes `1/2 + 1/2` a `natural` (golden test 18) without anything having
     * to notice that it happened.
     */
    val tightestType: TypeName
        get() = when {
            !isInteger -> TypeName.RATIONAL
            numerator.isNegative -> TypeName.INTEGER
            else -> TypeName.NATURAL
        }

    operator fun unaryMinus(): Rational = Rational(-numerator, denominator)

    fun abs(): Rational = if (numerator.isNegative) -this else this

    operator fun plus(other: Rational): Rational = reduced(
        numerator * Integer.of(other.denominator) + other.numerator * Integer.of(denominator),
        denominator * other.denominator,
    )

    operator fun minus(other: Rational): Rational = this + (-other)

    operator fun times(other: Rational): Rational =
        reduced(numerator * other.numerator, denominator * other.denominator)

    /**
     * `1 / this`, or `null` **exactly when this is zero**.
     *
     * §5 — division by zero does not throw. It is a mathematical failure, and those are
     * values: whoever asked owes the language an `undefined(division_by_zero)`. Returning
     * `null` instead of throwing turns that debt into a compile-time fact — there is no
     * way to get a quotient out of this class without also saying what happens when there
     * isn't one. For the same reason there is deliberately no `operator fun div`.
     */
    fun reciprocalOrNull(): Rational? {
        if (isZero) return null
        // Already in lowest terms; only the sign has to move back up to the numerator.
        return Rational(Integer.of(denominator, numerator.isNegative), numerator.magnitude)
    }

    /** `this / other`, or `null` exactly when [other] is zero. See [reciprocalOrNull]. */
    fun divOrNull(other: Rational): Rational? = other.reciprocalOrNull()?.let { this * it }

    /**
     * This raised to a non-negative whole power. Requires `exponent >= 0`; for a
     * negative one use [powOrNull], which has an answer to give when the base is zero.
     *
     * A zero exponent gives `1` for every base, zero included — see [Natural.pow] for why
     * that convention lives down here and the language's own `0⁰` rule does not.
     */
    fun pow(exponent: Int): Rational {
        require(exponent >= 0) { "pow needs a non-negative exponent, got $exponent; use powOrNull" }
        // gcd(n, d) = 1 implies gcd(nᵏ, dᵏ) = 1, so the result is already in lowest terms.
        return Rational(numerator.pow(exponent), denominator.pow(exponent))
    }

    /**
     * This raised to any whole power, or `null` **exactly when a negative [exponent]
     * meets a zero base** — division by zero in its other costume (§4.4.1), which the
     * caller reports as `undefined(division_by_zero)`.
     */
    fun powOrNull(exponent: Int): Rational? {
        if (exponent >= 0) return pow(exponent)
        val inverse = reciprocalOrNull() ?: return null
        // -(exponent + 1) cannot overflow, which -exponent would at Int.MIN_VALUE.
        return inverse.pow(-(exponent + 1)) * inverse
    }

    /** §3 — narrowing to `integer`: the numerator if this is whole, otherwise `null`. */
    fun toIntegerOrNull(): Integer? = if (isInteger) numerator else null

    /** §3 — narrowing to `natural`: `null` unless this is whole and not negative. */
    fun toNaturalOrNull(): Natural? = toIntegerOrNull()?.toNaturalOrNull()

    /** With both denominators positive, `a/b < c/d` exactly when `ad < cb`. */
    override fun compareTo(other: Rational): Int =
        (numerator * Integer.of(other.denominator))
            .compareTo(other.numerator * Integer.of(denominator))

    override fun equals(other: Any?): Boolean =
        other is Rational && numerator == other.numerator && denominator == other.denominator

    override fun hashCode(): Int = 31 * numerator.hashCode() + denominator.hashCode()

    /** §9.6 — `3/4`, `-1/2`, and a bare `13` or `-4` when the value is whole. */
    override fun toString(): String =
        if (isInteger) numerator.toString() else "$numerator/$denominator"

    companion object {
        val ZERO: Rational = Rational(Integer.ZERO, Natural.ONE)
        val ONE: Rational = Rational(Integer.ONE, Natural.ONE)

        private val TEN: Natural = Natural.of(10)

        fun of(value: Natural): Rational = Rational(Integer.of(value), Natural.ONE)

        fun of(value: Integer): Rational = Rational(value, Natural.ONE)

        /**
         * `numerator / denominator` in lowest terms — for constants and tests.
         *
         * Requires a non-zero [denominator]. A zero written into Kotlin source is a bug in
         * that source, not a mathematical event in a Mqthy program; values flowing through
         * an evaluation divide with [divOrNull] instead.
         */
        fun of(numerator: Long, denominator: Long = 1): Rational {
            require(denominator != 0L) { "a rational cannot have a zero denominator: $numerator/0" }
            val top = Integer.of(numerator)
            val bottom = Integer.of(denominator)
            return reduced(if (bottom.isNegative) -top else top, bottom.magnitude)
        }

        /**
         * `numerator / denominator` in lowest terms, from parts already in hand.
         * Requires a non-zero [denominator], on the same terms as the overload above.
         */
        fun of(numerator: Integer, denominator: Natural): Rational {
            require(!denominator.isZero) { "a rational cannot have a zero denominator: $numerator/0" }
            return reduced(numerator, denominator)
        }

        /**
         * §4.5 — **a decimal literal is a rational literal.** `0.5` is exactly `1/2`:
         * the digits `05` over `10¹`, reduced. It is never a float, at any stage.
         *
         * Takes the two digit runs the lexer produces (§14), with [fractionPart] `null`
         * for a literal that has no decimal point.
         */
        fun fromDecimal(integerPart: String, fractionPart: String? = null): Rational {
            if (fractionPart == null) return of(Natural.parse(integerPart))
            return reduced(
                Integer.of(Natural.parse(integerPart + fractionPart)),
                TEN.pow(fractionPart.length),
            )
        }

        /** Lowest terms. Requires a positive [denominator], which every caller has. */
        private fun reduced(numerator: Integer, denominator: Natural): Rational {
            // gcd(0, d) = d, so zero falls out as 0/1 with no special case.
            val divisor = numerator.magnitude.gcd(denominator)
            return Rational(
                Integer.of(numerator.magnitude.divRem(divisor).quotient, numerator.isNegative),
                denominator.divRem(divisor).quotient,
            )
        }
    }
}
