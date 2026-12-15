package com.rubdashen.mqthy

import java.math.BigInteger

/**
 * README §10.1 — the v0.1 backend: a [Natural] that is a `java.math.BigInteger`
 * underneath.
 *
 * `BigInteger` is already an unbounded limb array with no 32- or 64-bit ceiling, so the
 * semantics are the ones a hand-written bignum would have. It is also signed, which a
 * natural is not, so the one invariant this class adds is that [value] is never negative.
 *
 * Nothing outside this file knows `BigInteger` is involved, and that is what keeps the
 * eventual swap a change to [Natural]'s companion rather than a hunt through the codebase.
 *
 * "Unbounded" has one practical edge worth knowing about: `BigInteger` itself gives up
 * with an `ArithmeticException` somewhere past 2³¹ bits. §5 promises that every valid
 * expression evaluates to a value, so the step budget of §6 has to trip long before an
 * evaluation gets anywhere near that — it is not this class's job to notice.
 */
internal class BigNatural private constructor(private val value: BigInteger) : Natural {

    override val isZero: Boolean get() = value.signum() == 0

    override val bitLength: Int get() = value.bitLength()

    override fun plus(other: Natural): Natural = BigNatural(value.add(unwrap(other)))

    override fun minus(other: Natural): Natural {
        val difference = value.subtract(unwrap(other))
        require(difference.signum() >= 0) {
            "the naturals are not closed under subtraction: $this - $other has no natural value"
        }
        return BigNatural(difference)
    }

    override fun times(other: Natural): Natural = BigNatural(value.multiply(unwrap(other)))

    override fun divRem(divisor: Natural): Natural.DivRem {
        require(!divisor.isZero) { "cannot divide $this by zero" }
        val parts = value.divideAndRemainder(unwrap(divisor))
        return Natural.DivRem(BigNatural(parts[0]), BigNatural(parts[1]))
    }

    override fun gcd(other: Natural): Natural = BigNatural(value.gcd(unwrap(other)))

    override fun compareTo(other: Natural): Int = value.compareTo(unwrap(other))

    override fun equals(other: Any?): Boolean = other is BigNatural && value == other.value

    override fun hashCode(): Int = value.hashCode()

    /** Plain decimal digits: no sign, no leading zeros. */
    override fun toString(): String = value.toString()

    // A `when` over the sealed interface, with no `else`: the day a second backend
    // exists this stops compiling, which is exactly when a decision about mixing two of
    // them is owed.
    private fun unwrap(other: Natural): BigInteger = when (other) {
        is BigNatural -> other.value
    }

    companion object {
        fun of(value: Long): BigNatural {
            require(value >= 0) { "a natural cannot be negative, got $value" }
            return BigNatural(BigInteger.valueOf(value))
        }

        fun parse(digits: String): BigNatural {
            // Checked by hand because BigInteger(String) is more generous than the
            // grammar: it would also take a sign, and digits from any script.
            require(digits.isNotEmpty() && digits.all { it in '0'..'9' }) {
                "expected one or more decimal digits, got '$digits'"
            }
            return BigNatural(BigInteger(digits))
        }
    }
}
