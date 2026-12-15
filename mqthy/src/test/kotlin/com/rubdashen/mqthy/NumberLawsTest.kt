package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.util.Random
import kotlin.math.sign

/**
 * README §10.4 — differential testing, started early.
 *
 * §10.4 makes this non-negotiable for the hand-written backend: run the custom
 * implementation and `BigInteger` over random operands and assert that they agree. Today
 * the backend *is* `BigInteger`, so the natural-number half of this file proves little.
 * It is here so that the day the backend changes, the harness already exists and already
 * passes.
 *
 * The [Integer] and [Rational] halves earn their keep now. Those two types are
 * hand-written on top of whatever the backend is, and their sign handling and reduction
 * are exactly the sort of code this finds bugs in.
 *
 * Every test is seeded, so a failure reproduces, and every message carries its operands.
 */
class NumberLawsTest {

    private companion object {
        const val SEED = 1_618_033_988L
        const val ROUNDS = 2_000

        /** Sizes on and around the 32-bit limb boundaries of §10.2, where carries live. */
        val BIT_LENGTHS = intArrayOf(0, 1, 2, 7, 8, 31, 32, 33, 63, 64, 65, 96, 127, 128, 129, 200, 256)
    }

    // JUnit builds a fresh instance per test, so every test starts from the same seed.
    private val random = Random(SEED)

    private fun magnitude(): BigInteger =
        BigInteger(BIT_LENGTHS[random.nextInt(BIT_LENGTHS.size)], random)

    private fun signed(): BigInteger =
        magnitude().let { if (random.nextBoolean()) it.negate() else it }

    private fun nonZero(): BigInteger {
        while (true) {
            val candidate = signed()
            if (candidate.signum() != 0) return candidate
        }
    }

    private fun natural(value: BigInteger): Natural = Natural.parse(value.toString())

    private fun integer(value: BigInteger): Integer = Integer.parse(value.toString())

    private fun rational(numerator: BigInteger, denominator: BigInteger): Rational =
        Rational.of(integer(numerator)).divOrNull(Rational.of(integer(denominator)))!!

    private fun randomRational(): Rational = rational(signed(), nonZero())

    private fun assertCanonical(value: Rational, context: String) {
        assertFalse(value.denominator.isZero, "zero denominator in $value; $context")
        assertEquals(
            Natural.ONE,
            value.numerator.magnitude.gcd(value.denominator),
            "$value is not in lowest terms; $context",
        )
        assertFalse(value.isZero && value.numerator.isNegative, "negative zero; $context")
    }

    /** The obvious implementation on raw `BigInteger`s, to compare [Rational] against. */
    private class Fraction(numerator: BigInteger, denominator: BigInteger) : Comparable<Fraction> {
        val numerator: BigInteger
        val denominator: BigInteger

        init {
            require(denominator.signum() != 0)
            // Never zero, because the denominator is not. Dividing by a negative divisor
            // is what moves the sign up to the numerator.
            val divisor = numerator.gcd(denominator)
            val signedDivisor = if (denominator.signum() < 0) divisor.negate() else divisor
            this.numerator = numerator / signedDivisor
            this.denominator = denominator / signedDivisor
        }

        val isZero: Boolean get() = numerator.signum() == 0

        operator fun plus(other: Fraction) = Fraction(
            numerator * other.denominator + other.numerator * denominator,
            denominator * other.denominator,
        )

        operator fun minus(other: Fraction) = Fraction(
            numerator * other.denominator - other.numerator * denominator,
            denominator * other.denominator,
        )

        operator fun times(other: Fraction) =
            Fraction(numerator * other.numerator, denominator * other.denominator)

        operator fun div(other: Fraction) =
            Fraction(numerator * other.denominator, denominator * other.numerator)

        override fun compareTo(other: Fraction): Int =
            (numerator * other.denominator).compareTo(other.numerator * denominator)

        override fun toString(): String =
            if (denominator == BigInteger.ONE) numerator.toString() else "$numerator/$denominator"
    }

    @Test
    fun `natural arithmetic agrees with BigInteger`() {
        repeat(ROUNDS) { round ->
            val a = magnitude()
            val b = magnitude()
            val x = natural(a)
            val y = natural(b)
            val context = "seed $SEED, round $round: a=$a b=$b"

            assertEquals((a + b).toString(), (x + y).toString(), context)
            assertEquals((a * b).toString(), (x * y).toString(), context)
            assertEquals(a.gcd(b).toString(), x.gcd(y).toString(), context)
            assertEquals(a.compareTo(b).sign, x.compareTo(y).sign, context)
            assertEquals(a == b, x == y, context)

            if (a >= b) {
                assertEquals((a - b).toString(), (x - y).toString(), context)
            }
            if (b.signum() != 0) {
                val expected = a.divideAndRemainder(b)
                val actual = x.divRem(y)
                assertEquals(expected[0].toString(), actual.quotient.toString(), context)
                assertEquals(expected[1].toString(), actual.remainder.toString(), context)
            }
        }
    }

    @Test
    fun `natural powers agree with BigInteger`() {
        repeat(300) { round ->
            val base = BigInteger(random.nextInt(65), random)
            val exponent = random.nextInt(48)
            assertEquals(
                base.pow(exponent).toString(),
                natural(base).pow(exponent).toString(),
                "seed $SEED, round $round: $base ^ $exponent",
            )
        }
    }

    @Test
    fun `floor roots bracket the number between two consecutive powers`() {
        // The definition, checked directly: root^index <= n < (root + 1)^index. Rule 5
        // of §6 stands on this, and so does every tier-2 enclosure of a radical.
        repeat(ROUNDS) { round ->
            val value = magnitude()
            val index = 2 + random.nextInt(8)
            val x = natural(value)
            val root = x.floorRoot(index)
            val context = "seed $SEED, round $round: n=$value index=$index root=$root"

            assertTrue(root.pow(index) <= x, context)
            assertTrue((root + Natural.ONE).pow(index) > x, context)
            assertEquals(value.bitLength(), x.bitLength, context)
            if (index == 2) assertEquals(value.sqrt().toString(), root.toString(), context)
        }
    }

    @Test
    fun `integer arithmetic agrees with BigInteger`() {
        repeat(ROUNDS) { round ->
            val a = signed()
            val b = signed()
            val x = integer(a)
            val y = integer(b)
            val context = "seed $SEED, round $round: a=$a b=$b"

            assertEquals((a + b).toString(), (x + y).toString(), context)
            assertEquals((a - b).toString(), (x - y).toString(), context)
            assertEquals((a * b).toString(), (x * y).toString(), context)
            assertEquals((-a).toString(), (-x).toString(), context)
            assertEquals(a.compareTo(b).sign, x.compareTo(y).sign, context)
            assertEquals(a.signum(), x.sign, context)
            assertEquals(a == b, x == y, context)

            for (result in listOf(x + y, x - y, x * y, -x)) {
                assertFalse(result.isZero && result.isNegative, "negative zero; $context")
            }
        }
    }

    @Test
    fun `rational arithmetic agrees with a reference fraction`() {
        repeat(ROUNDS) { round ->
            val aTop = signed()
            val aBottom = nonZero()
            val bTop = signed()
            val bBottom = nonZero()
            val a = Fraction(aTop, aBottom)
            val b = Fraction(bTop, bBottom)
            val x = rational(aTop, aBottom)
            val y = rational(bTop, bBottom)
            val context = "seed $SEED, round $round: a=$a b=$b"

            assertEquals(a.toString(), x.toString(), context)
            assertEquals((a + b).toString(), (x + y).toString(), context)
            assertEquals((a - b).toString(), (x - y).toString(), context)
            assertEquals((a * b).toString(), (x * y).toString(), context)
            assertEquals(a.compareTo(b).sign, x.compareTo(y).sign, context)

            if (b.isZero) {
                assertNull(x.divOrNull(y), context)
            } else {
                assertEquals((a / b).toString(), x.divOrNull(y).toString(), context)
            }

            for (result in listOf(x, x + y, x - y, x * y)) {
                assertCanonical(result, context)
            }
        }
    }

    @Test
    fun `rationals obey the field laws`() {
        // Asserted with structural equality, so each of these also says the two sides
        // canonicalised to the same two fields.
        repeat(ROUNDS / 4) { round ->
            val a = randomRational()
            val b = randomRational()
            val c = randomRational()
            val context = "seed $SEED, round $round: a=$a b=$b c=$c"

            assertEquals(a + b, b + a, context)
            assertEquals(a * b, b * a, context)
            assertEquals((a + b) + c, a + (b + c), context)
            assertEquals((a * b) * c, a * (b * c), context)
            assertEquals(a * (b + c), a * b + a * c, context)

            assertEquals(a, a + Rational.ZERO, context)
            assertEquals(a, a * Rational.ONE, context)
            assertEquals(Rational.ZERO, a - a, context)
            assertEquals(a, -(-a), context)

            if (!a.isZero) {
                assertEquals(Rational.ONE, a * a.reciprocalOrNull()!!, context)
                assertEquals(b, (b * a).divOrNull(a), context)
            }

            assertEquals((a - b).sign, a.compareTo(b).sign, context)
        }
    }

    @Test
    fun `scaling both halves of a fraction changes nothing`() {
        repeat(ROUNDS / 4) { round ->
            val top = signed()
            val bottom = nonZero()
            val factor = nonZero()
            val plain = rational(top, bottom)
            val scaled = rational(top * factor, bottom * factor)
            val context = "seed $SEED, round $round: $top/$bottom scaled by $factor"

            assertEquals(plain, scaled, context)
            assertEquals(plain.hashCode(), scaled.hashCode(), context)
            assertCanonical(scaled, context)
        }
    }

    @Test
    fun `powers obey the exponent laws`() {
        // aᵐ · aⁿ = aᵐ⁺ⁿ over the rationals — rule 4 of §6, before any tree is involved.
        repeat(300) { round ->
            val top = BigInteger(16, random).let { if (random.nextBoolean()) it.negate() else it }
            val bottom = BigInteger(16, random) + BigInteger.ONE
            val a = rational(top, bottom)
            val m = random.nextInt(13) - 6
            val n = random.nextInt(13) - 6
            val context = "seed $SEED, round $round: a=$a m=$m n=$n"

            if (a.isZero) {
                // A zero base has no negative powers; that is the only way to get null.
                assertEquals(m < 0, a.powOrNull(m) == null, context)
            } else {
                assertEquals(a.powOrNull(m)!! * a.powOrNull(n)!!, a.powOrNull(m + n), context)
                assertEquals(a.powOrNull(m)!!.reciprocalOrNull(), a.powOrNull(-m), context)
            }
        }
    }
}
