package com.rubdashen.mqthy

/**
 * README §10 — a natural number of unbounded magnitude: `0, 1, 2, …`.
 *
 * This is the floor of the number tower. An [Integer] is a `Natural` plus a sign flag, a
 * [Rational] is built from those, and `Real` trees are built over rationals — so
 * everything above lands here, and whatever stands behind this interface is the
 * arithmetic of the whole language.
 *
 * For v0.1 that is `java.math.BigInteger` ([BigNatural]). §10.1 is explicit that writing
 * the bignum by hand is a side quest that must never block the fun part, and §10.2 is
 * equally explicit that the interface should be shaped for it now. So the abstract
 * members are the primitives §10.3 says a hand-written backend has to supply — add,
 * subtract, compare, multiply, GCD, division — plus [bitLength], which for a limb array is
 * a length and a glance at the top limb. What can be derived from those ([pow],
 * [floorRoot]) is derived here, once, for every backend.
 *
 * The interface is `sealed`: an implementation lives *behind* it, inside this module.
 *
 * Implementations must be immutable, and must make equality structural — two naturals are
 * `equal` exactly when they are the same number. §10.2's invariant (no leading zero limbs,
 * ever) exists to make that true of the hand-written version.
 */
sealed interface Natural : Comparable<Natural> {

    val isZero: Boolean

    /**
     * How many bits the magnitude needs: `0` for zero, otherwise `floor(log2(this)) + 1`,
     * so that `this < 2^bitLength` always holds.
     *
     * This is what lets the layers above reason about *size* without doing the
     * arithmetic — estimating how big a power will be before committing to it (§6's
     * budget), and seeding [floorRoot].
     */
    val bitLength: Int

    val isEven: Boolean get() = divRem(TWO).remainder.isZero

    /** This as an `Int`, or `null` if it does not fit in one. */
    fun toIntOrNull(): Int? = if (bitLength <= 31) toString().toInt() else null

    operator fun plus(other: Natural): Natural

    /**
     * Requires `this >= other`.
     *
     * The naturals are not closed under subtraction: `3 - 5` is an [Integer]. Breaking
     * this precondition is a bug in the caller, never a mathematical event in a Mqthy
     * program — the language subtracts integers and rationals, where subtraction is total
     * — so it throws instead of returning a value.
     */
    operator fun minus(other: Natural): Natural

    operator fun times(other: Natural): Natural

    /**
     * Floor division with remainder, so that `this = quotient * divisor + remainder` and
     * `remainder < divisor`. Requires a non-zero [divisor].
     *
     * As with [minus], a zero here is a caller bug. The language's own division by zero
     * is caught a layer up, where it becomes `undefined(division_by_zero)` (§5), and never
     * reaches this far.
     */
    fun divRem(divisor: Natural): DivRem

    /** The greatest common divisor. `gcd(a, 0) = a`, and so `gcd(0, 0) = 0`. */
    fun gcd(other: Natural): Natural

    /**
     * This multiplied by itself [exponent] times, by repeated squaring. Requires
     * `exponent >= 0`.
     *
     * A zero exponent gives the empty product, `1` — **for a zero base too**. That is
     * arithmetic's convention and not the language's: §4.4.1 makes `Pow(0, 0)`
     * `undefined(not_in_domain)`, and that rule belongs to the `Real` constructor, in
     * exactly one place. Removing that single guard is what would give Mqthy the
     * combinatorial `0⁰ = 1`; nothing down here would have to change.
     */
    fun pow(exponent: Int): Natural {
        require(exponent >= 0) { "a natural has no negative powers, got exponent $exponent" }
        var result = ONE
        var square = this
        var remaining = exponent
        while (remaining > 0) {
            if (remaining and 1 == 1) result *= square
            remaining = remaining shr 1
            if (remaining > 0) square *= square
        }
        return result
    }

    /**
     * The whole part of the [index]-th root: the largest `r` whose [index]-th power does
     * not exceed this. Requires `index >= 1`.
     *
     * This is what rule 5 of §6 stands on. A root is *exact* precisely when raising this
     * back to [index] gives the original number, and nothing short of that check is
     * allowed to turn `Pow(4, 1/2)` into `2`.
     *
     * Newton's iteration on integers, started from a power of two that is certainly not
     * below the root. From there every step strictly decreases until it reaches the
     * floor, and the first step that fails to decrease is the proof that it has.
     */
    fun floorRoot(index: Int): Natural {
        require(index >= 1) { "a root needs a positive index, got $index" }
        if (index == 1 || bitLength <= 1) return this // 0 and 1 are their own roots

        val indexAsNatural = of(index.toLong())
        val indexLessOne = of(index.toLong() - 1)
        var estimate = TWO.pow((bitLength + index - 1) / index)
        while (true) {
            val next = (estimate * indexLessOne + divRem(estimate.pow(index - 1)).quotient)
                .divRem(indexAsNatural).quotient
            if (next >= estimate) return estimate
            estimate = next
        }
    }

    /** The result of [divRem]. */
    data class DivRem(val quotient: Natural, val remainder: Natural)

    /**
     * The only place that knows which backend is in use. Swapping the hand-written
     * bignum in (§10.1) is a change to these few lines.
     */
    companion object {
        val ZERO: Natural = BigNatural.of(0)
        val ONE: Natural = BigNatural.of(1)
        val TWO: Natural = BigNatural.of(2)

        /** The natural with this value. Requires `value >= 0`. */
        fun of(value: Long): Natural = BigNatural.of(value)

        /**
         * Parses a run of decimal digits such as `"13"` or `"007"`.
         *
         * Requires at least one digit and nothing but the ASCII digits `0`–`9`: no sign,
         * no spaces, no digits from other scripts. That is the shape the lexer guarantees
         * for a number (§14), and it is checked here rather than trusted.
         */
        fun parse(digits: String): Natural = BigNatural.parse(digits)
    }
}
