package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** README §3, §4.5, §10 — two integers, always reduced, and never a float. */
class RationalTest {

    private fun q(numerator: Long, denominator: Long = 1): Rational =
        Rational.of(numerator, denominator)

    /** The three canonical-form invariants, checked from the outside. */
    private fun assertCanonical(value: Rational) {
        assertFalse(value.denominator.isZero, "the denominator must be positive: $value")
        assertEquals(
            Natural.ONE,
            value.numerator.magnitude.gcd(value.denominator),
            "must be in lowest terms: $value",
        )
        if (value.isZero) {
            assertEquals(Natural.ONE, value.denominator, "zero must be 0/1")
            assertFalse(value.numerator.isNegative, "zero must be positive-signed")
        }
    }

    // ---------------------------------------------------------------- canonical form

    @Test
    fun `six eighths and three quarters are the same value`() {
        // §10.3's own example. Not merely equal: the same two fields.
        val sixEighths = q(6, 8)
        assertEquals(q(3, 4), sixEighths)
        assertEquals(q(3, 4).hashCode(), sixEighths.hashCode())
        assertEquals(Integer.of(3), sixEighths.numerator)
        assertEquals(Natural.of(4), sixEighths.denominator)
        assertEquals("3/4", sixEighths.toString())
    }

    @Test
    fun `the sign lives in the numerator`() {
        assertEquals(q(-1, 2), q(1, -2))
        assertEquals(q(1, 2), q(-1, -2))
        assertEquals(Natural.of(2), q(1, -2).denominator)
        assertTrue(q(1, -2).numerator.isNegative)
        assertEquals("9223372036854775808", q(Long.MIN_VALUE, -1).toString())
    }

    @Test
    fun `zero is zero over one, however it was reached`() {
        val zeros = listOf(q(0), q(0, 5), q(0, -5), q(1, 2) - q(1, 2), q(0) * q(3, 4), -q(0))
        for (zero in zeros) {
            assertEquals(Rational.ZERO, zero)
            assertCanonical(zero)
            assertEquals("0", zero.toString())
        }
    }

    @Test
    fun `a zero denominator written in Kotlin is a bug in that Kotlin`() {
        assertThrows<IllegalArgumentException> { q(1, 0) }
    }

    @Test
    fun `equality is structural`() {
        assertEquals(q(1, 2), q(2, 4))
        assertEquals(q(1, 2).hashCode(), q(50, 100).hashCode())
        assertNotEquals(q(1, 2), q(1, 3))
        assertNotEquals(q(1, 2), q(-1, 2))
        assertFalse(q(2).equals(Integer.of(2)))
    }

    // ------------------------------------------------------------------- arithmetic

    @Test
    fun `the four operations`() {
        assertEquals(q(5, 6), q(1, 2) + q(1, 3))
        assertEquals(q(1, 6), q(1, 2) - q(1, 3))
        assertEquals(q(1, 2), q(2, 3) * q(3, 4))
        assertEquals(q(2), q(1, 2).divOrNull(q(1, 4)))
        assertEquals(q(-1, 2), -q(1, 2))
        assertEquals(q(1, 2), q(-1, 2).abs())
        assertEquals(q(1, 2), q(1, 2).abs())
    }

    @Test
    fun `division by zero is a value, not an exception`() {
        // §5 — the caller gets a null and owes the language undefined(division_by_zero).
        assertNull(q(1).divOrNull(q(0)))
        assertNull(q(0).divOrNull(q(0)))
        assertNull(q(0).reciprocalOrNull())
        assertNull(q(0).powOrNull(-2))

        // Zero on top is just zero.
        assertEquals(Rational.ZERO, q(0).divOrNull(q(5)))
    }

    @Test
    fun `one tenth plus two tenths is exactly three tenths`() {
        // §1 in one assertion. The same sum in doubles is 0.30000000000000004.
        val sum = Rational.fromDecimal("0", "1") + Rational.fromDecimal("0", "2")
        assertEquals(Rational.fromDecimal("0", "3"), sum)
        assertEquals("3/10", sum.toString())

        assertNotEquals(0.3, 0.1 + 0.2, "the floating-point version of this really is wrong")
    }

    @Test
    fun `a reciprocal moves the sign back to the numerator`() {
        val inverse = q(-2, 3).reciprocalOrNull()!!
        assertEquals(q(-3, 2), inverse)
        assertCanonical(inverse)
        assertEquals(q(1, 5), q(5).reciprocalOrNull())
    }

    @Test
    fun `powers, positive and negative`() {
        assertEquals(q(8, 27), q(2, 3).pow(3))
        assertEquals(q(9, 4), q(2, 3).powOrNull(-2))
        assertEquals(q(-1, 8), q(-2).powOrNull(-3))
        assertEquals(q(-8), q(-1, 2).powOrNull(-3))
        assertEquals(q(1), q(7, 9).pow(0))
        assertEquals(q(0), q(0).pow(5))
        assertEquals(q(8), q(2).powOrNull(3))

        assertThrows<IllegalArgumentException> { q(2).pow(-1) }
    }

    @Test
    fun `zero to the zero is the empty product down here`() {
        // Not the language's answer: pow(0, 0) is undefined(not_in_domain), decided in
        // the Real layer (§4.4.1). Golden test 23 is what holds that rule in place.
        assertEquals(q(1), q(0).pow(0))
    }

    @Test
    fun `the most negative exponent does not overflow`() {
        // -Int.MIN_VALUE is not an Int. The exponent is even, so (-1) to it is +1.
        assertEquals(q(1), q(1).powOrNull(Int.MIN_VALUE))
        assertEquals(q(1), q(-1).powOrNull(Int.MIN_VALUE))
        assertNull(q(0).powOrNull(Int.MIN_VALUE))
    }

    @Test
    fun `values stay reduced through a long chain`() {
        // §10.3 — without reduction these denominators grow exponentially.
        var harmonic = Rational.ZERO
        for (k in 1L..10L) {
            harmonic += q(1, k)
            assertCanonical(harmonic)
        }
        assertEquals("7381/2520", harmonic.toString())

        // 1/(1·2) + 1/(2·3) + … + 1/(50·51) telescopes to 50/51.
        var telescoping = Rational.ZERO
        for (k in 1L..50L) {
            telescoping += q(1, k * (k + 1))
            assertCanonical(telescoping)
        }
        assertEquals(q(50, 51), telescoping)
    }

    // --------------------------------------------------------------------- ordering

    @Test
    fun `ordering follows the number line`() {
        assertTrue(q(1, 3) < q(1, 2))
        assertTrue(q(-1, 2) < q(-1, 3))
        assertTrue(q(-1, 2) < q(1, 3))
        assertEquals(0, q(2, 4).compareTo(q(1, 2)))

        val shuffled = listOf(q(1, 2), q(-3), q(1, 3), q(0), q(-1, 2), q(7, 2))
        assertEquals(listOf(q(-3), q(-1, 2), q(0), q(1, 3), q(1, 2), q(7, 2)), shuffled.sorted())
    }

    // ---------------------------------------------------------- the type lattice (§3)

    @Test
    fun `the tightest type is where the number itself sits`() {
        assertEquals(TypeName.NATURAL, q(3).tightestType)
        assertEquals(TypeName.NATURAL, q(0).tightestType)
        assertEquals(TypeName.INTEGER, q(-3).tightestType)
        assertEquals(TypeName.RATIONAL, q(1, 2).tightestType)
        assertEquals(TypeName.RATIONAL, q(-1, 2).tightestType)

        // Decided after reduction, not by how the value was written.
        assertEquals(TypeName.NATURAL, q(4, 2).tightestType)
        assertEquals(TypeName.INTEGER, q(-4, 2).tightestType)
    }

    @Test
    fun `narrowing reads a field or refuses`() {
        assertEquals(Integer.of(3), q(3).toIntegerOrNull())
        assertEquals(Integer.of(-3), q(-3).toIntegerOrNull())
        assertNull(q(1, 2).toIntegerOrNull())

        assertEquals(Natural.of(3), q(3).toNaturalOrNull())
        assertNull(q(-3).toNaturalOrNull())
        assertNull(q(1, 2).toNaturalOrNull())
    }

    // ------------------------------------------------------- decimal literals (§4.5)

    @Test
    fun `a decimal literal is a rational literal`() {
        assertEquals(q(1, 2), Rational.fromDecimal("0", "5"))
        assertEquals(q(1, 2), Rational.fromDecimal("0", "50"))
        assertEquals(q(1, 8), Rational.fromDecimal("0", "125"))
        assertEquals(q(51, 4), Rational.fromDecimal("12", "75"))
        assertEquals(q(3), Rational.fromDecimal("3", "0"))
        assertEquals(q(7), Rational.fromDecimal("007"))
        assertEquals(Rational.ZERO, Rational.fromDecimal("0", "0"))
        assertEquals(TypeName.NATURAL, Rational.fromDecimal("3", "0").tightestType)
    }

    @Test
    fun `no digit of a long literal is lost`() {
        // The double nearest to one tenth, written out in full: all 55 digits of it. As a
        // Mqthy literal it is its own exact number, 3602879701896397 / 2^55 — close to
        // 1/10, not equal to it, and reduction strips the 5^55 the two halves share.
        val digits = "1000000000000000055511151231257827021181583404541015625"
        val value = Rational.fromDecimal("0", digits)

        assertEquals("3602879701896397/36028797018963968", value.toString())
        assertEquals(Natural.of(2).pow(55), value.denominator)
        assertNotEquals(q(1, 10), value)
        assertTrue(value > q(1, 10))
    }

    @Test
    fun `a literal parsed from source lands on its exact value`() {
        // Steps 2 and 3 meeting: source text to an exact number, with no float between.
        val literal = parse("val c: rational = 0.5;").declarations.single().initializer as NumberLit
        assertEquals(q(1, 2), literal.toRational())

        val whole = parse("val a: natural = 3;").declarations.single().initializer as NumberLit
        assertEquals(q(3), whole.toRational())
    }

    // ----------------------------------- §13's golden rows, as far as numbers alone go

    @Test
    fun `golden rows that need nothing but rational arithmetic`() {
        fun assertValue(expectedType: TypeName, expectedDisplay: String, actual: Rational, row: String) {
            assertEquals(expectedType, actual.tightestType, "$row: type")
            assertEquals(expectedDisplay, actual.toString(), "$row: display")
        }

        assertValue(TypeName.NATURAL, "3", q(3), "1: val a: natural = 3")
        assertValue(TypeName.INTEGER, "-4", -q(4), "2: val b: integer = -4")
        assertValue(TypeName.RATIONAL, "1/2", Rational.fromDecimal("0", "5"), "3: val c: rational = 0.5")
        assertValue(TypeName.NATURAL, "13", q(1) + q(3) * q(4), "6: add(1, multiply(3, 4))")
        assertValue(TypeName.INTEGER, "-2", q(3) - q(5), "12: subtract(3, 5)")
        assertValue(TypeName.NATURAL, "8", q(2).pow(3), "15: pow(2, 3)")
        assertValue(TypeName.RATIONAL, "1/3", q(1).divOrNull(q(3))!!, "17: divide(1, 3)")
        assertValue(
            TypeName.NATURAL, "1",
            q(1).divOrNull(q(2))!! + q(1).divOrNull(q(2))!!,
            "18: add(divide(1,2), divide(1,2))",
        )
        assertValue(TypeName.NATURAL, "2", (q(3) - q(5)).abs(), "20: abs(subtract(3, 5))")
        assertValue(TypeName.NATURAL, "6", q(10) - q(4), "26: subtract(10, 4)")

        // 21: add(add(1,2), 3) has the same canonical form as add(1, add(2,3)).
        assertEquals((q(1) + q(2)) + q(3), q(1) + (q(2) + q(3)))
        assertValue(TypeName.NATURAL, "6", (q(1) + q(2)) + q(3), "21: add(add(1,2), 3)")
    }

    @Test
    fun `display forms`() {
        assertEquals("3/4", q(3, 4).toString())
        assertEquals("-3/4", q(-3, 4).toString())
        assertEquals("5", q(5).toString())
        assertEquals("-2", q(-2).toString())
        assertEquals("0", q(0).toString())
    }
}
