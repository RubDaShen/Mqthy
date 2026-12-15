package com.rubdashen.mqthy

/**
 * README §4.4.1 — what has been **proven** about the sign of a real: the set of signs it
 * might still have.
 *
 * Sign is the one thing a symbolic tree does not carry on its face, and three places
 * need it: `abs`, the zero guards on `Pow`, and even roots. Each needs something
 * different — "not zero", "not negative", "which side" — and a proof of one is often
 * available when the full sign is not. `z²` is known to be non-negative without anyone
 * knowing whether `z` is zero. So this is a set rather than a single answer, and
 * [isDecided] is merely its happiest case.
 *
 * Everything here is a proof or an honest absence of one. Nothing is a guess.
 */
class SignKnowledge private constructor(private val mask: Int) {

    val canBeNegative: Boolean get() = mask and NEGATIVE_BIT != 0
    val canBeZero: Boolean get() = mask and ZERO_BIT != 0
    val canBePositive: Boolean get() = mask and POSITIVE_BIT != 0

    val isNegative: Boolean get() = mask == NEGATIVE_BIT
    val isZero: Boolean get() = mask == ZERO_BIT
    val isPositive: Boolean get() = mask == POSITIVE_BIT

    val isNonZero: Boolean get() = !canBeZero
    val isNonNegative: Boolean get() = !canBeNegative
    val isNonPositive: Boolean get() = !canBePositive

    /** Exactly one sign is left. */
    val isDecided: Boolean get() = isNegative || isZero || isPositive

    internal operator fun unaryMinus(): SignKnowledge =
        of(negative = canBePositive, zero = canBeZero, positive = canBeNegative)

    /** What is known about a sum, from what is known about its two halves. */
    internal operator fun plus(other: SignKnowledge): SignKnowledge = of(
        negative = canBeNegative || other.canBeNegative,
        zero = (canBeZero && other.canBeZero) ||
            (canBePositive && other.canBeNegative) || (canBeNegative && other.canBePositive),
        positive = canBePositive || other.canBePositive,
    )

    /** What is known about a product, from what is known about its two halves. */
    internal operator fun times(other: SignKnowledge): SignKnowledge = of(
        negative = (canBePositive && other.canBeNegative) || (canBeNegative && other.canBePositive),
        zero = canBeZero || other.canBeZero,
        positive = (canBePositive && other.canBePositive) || (canBeNegative && other.canBeNegative),
    )

    /**
     * Both facts at once. Two sound facts about the same number always overlap, so an
     * empty result would mean one of them was wrong; rather than invent a sign from a
     * contradiction, this keeps what it already had.
     */
    internal infix fun narrowedBy(other: SignKnowledge): SignKnowledge {
        val both = mask and other.mask
        return if (both == 0) this else SignKnowledge(both)
    }

    override fun equals(other: Any?): Boolean = other is SignKnowledge && mask == other.mask

    override fun hashCode(): Int = mask

    override fun toString(): String = when (mask) {
        NEGATIVE_BIT -> "negative"
        ZERO_BIT -> "zero"
        POSITIVE_BIT -> "positive"
        ZERO_BIT or POSITIVE_BIT -> "non-negative"
        NEGATIVE_BIT or ZERO_BIT -> "non-positive"
        NEGATIVE_BIT or POSITIVE_BIT -> "non-zero"
        else -> "unknown"
    }

    companion object {
        private const val NEGATIVE_BIT = 1
        private const val ZERO_BIT = 2
        private const val POSITIVE_BIT = 4

        val NEGATIVE = SignKnowledge(NEGATIVE_BIT)
        val ZERO = SignKnowledge(ZERO_BIT)
        val POSITIVE = SignKnowledge(POSITIVE_BIT)
        val NON_NEGATIVE = SignKnowledge(ZERO_BIT or POSITIVE_BIT)
        val NON_POSITIVE = SignKnowledge(NEGATIVE_BIT or ZERO_BIT)
        val NON_ZERO = SignKnowledge(NEGATIVE_BIT or POSITIVE_BIT)
        val UNKNOWN = SignKnowledge(NEGATIVE_BIT or ZERO_BIT or POSITIVE_BIT)

        /** The knowledge that goes with a known sign of `-1`, `0` or `1`. */
        internal fun ofSign(sign: Int): SignKnowledge = when {
            sign < 0 -> NEGATIVE
            sign > 0 -> POSITIVE
            else -> ZERO
        }

        private fun of(negative: Boolean, zero: Boolean, positive: Boolean): SignKnowledge =
            SignKnowledge(
                (if (negative) NEGATIVE_BIT else 0) or
                    (if (zero) ZERO_BIT else 0) or
                    (if (positive) POSITIVE_BIT else 0),
            )
    }
}

/**
 * README §4.4.1 — the tier stack, cheapest first.
 *
 * 1. **Structural.** A rational wears its sign. A sum of non-negatives is non-negative,
 *    an even power is non-negative, and so on up the tree. No arithmetic at all.
 * 2. **Numeric.** Enclose the value in an interval with exact rational endpoints, at
 *    increasing precision. The moment that interval excludes zero the sign is *proven* —
 *    this is not an approximation of the answer, it is an exact decision, after which
 *    the untouched tree is what gets returned.
 * 3. **Budget exhausted.** Whatever is still unsettled stays unsettled, and the caller
 *    says `undefined(sign_unknown)`.
 *
 * **Tier 2 is one-sided, and that is not a tuning problem.** An interval can prove a
 * value is not zero by excluding zero. It can never prove a value *is* zero: any sound
 * interval around zero contains zero, at every precision. A value that is exactly zero
 * and does not canonicalise to `0` exhausts any budget whatsoever.
 */
internal class SignOracle(private val limits: Limits) {

    /**
     * Works up the tiers until [enough] is satisfied or the precision budget runs out,
     * and returns what was proven either way. [enough] is how a caller says what it
     * actually needs, so that a question tier 1 can answer never pays for tier 2.
     */
    fun decide(value: Real, enough: (SignKnowledge) -> Boolean): SignKnowledge {
        var known = structural(value)
        if (enough(known)) return known

        var bits = limits.startPrecisionBits
        while (true) {
            val interval = enclose(value, Grid(bits))
            if (interval != null) {
                known = known narrowedBy interval.knowledge()
                if (enough(known)) return known
            }
            if (bits > limits.maxPrecisionBits / 2) return known
            bits *= 2
        }
    }

    /** Tier 1: what the shape of the tree proves on its own. */
    fun structural(value: Real): SignKnowledge = when (value) {
        is Num -> SignKnowledge.ofSign(value.value.sign)
        is Add -> value.operands.map(::structural).reduce { a, b -> a + b }
        is Mul -> value.operands.map(::structural).reduce { a, b -> a * b }
        is Pow -> {
            val base = structural(value.base)
            val evenRoot = value.exponent.denominator.isEven
            val evenPower = value.exponent.numerator.magnitude.isEven
            val result = when {
                // An even root exists only because its base was proven non-negative when
                // the node was built; an even power is non-negative whatever it is of.
                evenRoot || evenPower -> if (base.canBeZero) SignKnowledge.NON_NEGATIVE else SignKnowledge.POSITIVE
                // Odd over odd keeps the sign of its base: the cube root of -8 is -2.
                else -> base
            }
            // A negative exponent likewise exists only over a base proven non-zero.
            if (value.exponent.sign < 0) result narrowedBy SignKnowledge.NON_ZERO else result
        }
    }

    /**
     * Tier 2: an interval with exact rational endpoints that certainly contains [value],
     * or `null` when this precision cannot produce one — a reciprocal of something not
     * yet separated from zero, or a root too large to be worth extracting.
     */
    fun enclose(value: Real, grid: Grid): Interval? = when (value) {
        is Num -> Interval(value.value, value.value)

        is Add -> {
            var total = Interval(Rational.ZERO, Rational.ZERO)
            for (operand in value.operands) total += enclose(operand, grid) ?: return null
            grid.widen(total)
        }

        is Mul -> {
            var total = Interval(Rational.ONE, Rational.ONE)
            for (operand in value.operands) total *= enclose(operand, grid) ?: return null
            grid.widen(total)
        }

        is Pow -> enclose(value.base, grid)?.let { power(it, value.exponent, grid) }
    }

    /** `base^(p/q)` as the `q`-th root raised to the `p`-th power, then turned over if negative. */
    private fun power(base: Interval, exponent: Rational, grid: Grid): Interval? {
        val up = exponent.numerator.magnitude.toIntOrNull() ?: return null
        val down = exponent.denominator.toIntOrNull() ?: return null

        var result = base
        if (down > 1) result = root(result, down, grid) ?: return null
        if (up > 1) result = wholePower(result, up) ?: return null
        if (exponent.sign < 0) result = result.reciprocalOrNull() ?: return null
        return grid.widen(result)
    }

    private fun root(of: Interval, index: Int, grid: Grid): Interval? {
        if (grid.bits.toLong() * index > WORK_LIMIT_BITS) return null

        var low = of.low
        if (index % 2 == 0) {
            if (of.high.sign < 0) return null
            // The node exists, so its base was proven non-negative; a lower bound that
            // dips below zero is only this precision being coarse.
            if (low.sign < 0) low = Rational.ZERO
        }
        return Interval(grid.rootDown(low, index), grid.rootUp(of.high, index))
    }

    private fun wholePower(of: Interval, exponent: Int): Interval? {
        if (exponent.toLong() * of.sizeInBits > WORK_LIMIT_BITS) return null

        val low = of.low.pow(exponent)
        val high = of.high.pow(exponent)
        return when {
            exponent % 2 != 0 || of.low.sign >= 0 -> Interval(low, high)
            of.high.sign <= 0 -> Interval(high, low)
            // An even power of an interval that straddles zero bottoms out at zero.
            else -> Interval(Rational.ZERO, maxOf(low, high))
        }
    }

    private companion object {
        /**
         * The largest intermediate number tier 2 will build. Past this a single root or
         * power would cost more than the answer is worth, and "not at this precision" is
         * a perfectly sound thing for [enclose] to say.
         */
        const val WORK_LIMIT_BITS = 1L shl 22
    }
}

/** A closed interval with exact rational endpoints. */
internal class Interval(val low: Rational, val high: Rational) {

    init {
        require(low <= high) { "an interval's ends are the wrong way round: [$low, $high]" }
    }

    val sizeInBits: Int
        get() = maxOf(low.sizeInBits, high.sizeInBits)

    operator fun plus(other: Interval): Interval = Interval(low + other.low, high + other.high)

    operator fun times(other: Interval): Interval {
        val corners = listOf(low * other.low, low * other.high, high * other.low, high * other.high)
        return Interval(corners.min(), corners.max())
    }

    /** `null` when zero is inside: the reciprocal of that is not an interval. */
    fun reciprocalOrNull(): Interval? {
        if (low.sign <= 0 && high.sign >= 0) return null
        return Interval(checkNotNull(high.reciprocalOrNull()), checkNotNull(low.reciprocalOrNull()))
    }

    /** What containing the value proves about its sign. */
    fun knowledge(): SignKnowledge = when {
        low.sign > 0 -> SignKnowledge.POSITIVE
        high.sign < 0 -> SignKnowledge.NEGATIVE
        low.isZero && high.isZero -> SignKnowledge.ZERO
        low.isZero -> SignKnowledge.NON_NEGATIVE
        high.isZero -> SignKnowledge.NON_POSITIVE
        else -> SignKnowledge.UNKNOWN
    }

    override fun toString(): String = "[$low, $high]"
}

private val Rational.sizeInBits: Int
    get() = numerator.magnitude.bitLength + denominator.bitLength

/**
 * The precision of one tier-2 attempt: every endpoint is rounded *outward* onto
 * multiples of `2^-bits`, which keeps the numbers a fixed size however deep the tree is
 * and can only ever make an interval wider — never wrong.
 */
internal class Grid(val bits: Int) {

    private val scale: Natural = Natural.TWO.pow(bits)

    fun widen(interval: Interval): Interval = Interval(floor(interval.low), ceiling(interval.high))

    /** The largest grid point not above [value]. */
    fun floor(value: Rational): Rational {
        val (quotient, remainder) = (value.numerator.magnitude * scale).divRem(value.denominator)
        // Truncation rounds a negative number towards zero, which is upwards.
        val steps = if (value.numerator.isNegative && !remainder.isZero) quotient + Natural.ONE else quotient
        return Rational.of(Integer.of(steps, value.numerator.isNegative), scale)
    }

    /** The smallest grid point not below [value]. */
    fun ceiling(value: Rational): Rational = -floor(-value)

    /** A grid point not above the [index]-th root of [value]. */
    fun rootDown(value: Rational, index: Int): Rational =
        if (value.sign < 0) -rootUp(-value, index) else Rational.of(Integer.of(rootSteps(value, index)), scale)

    /** A grid point not below the [index]-th root of [value]. */
    fun rootUp(value: Rational, index: Int): Rational = when {
        value.sign < 0 -> -rootDown(-value, index)
        value.isZero -> Rational.ZERO
        else -> Rational.of(Integer.of(rootSteps(value, index) + Natural.ONE), scale)
    }

    /**
     * `floor(value^(1/index) · 2^bits)` for a non-negative [value], as the whole root of
     * `value · 2^(bits · index)`. Flooring before taking the root loses nothing: the
     * whole root of a number and of its floor are the same.
     */
    private fun rootSteps(value: Rational, index: Int): Natural {
        val shifted = (value.numerator.magnitude * Natural.TWO.pow(bits * index)).divRem(value.denominator)
        return shifted.quotient.floorRoot(index)
    }
}
