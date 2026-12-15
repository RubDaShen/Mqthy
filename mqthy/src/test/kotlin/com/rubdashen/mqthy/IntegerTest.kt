package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.math.sign

/** README §10.2 — sign + magnitude, and no negative zero. */
class IntegerTest {

    private fun z(value: Long): Integer = Integer.of(value)

    @Test
    fun `sign and magnitude are separate fields`() {
        val minusFour = z(-4)
        assertTrue(minusFour.isNegative)
        assertEquals(Natural.of(4), minusFour.magnitude)
        assertEquals(-1, minusFour.sign)

        // The lattice in one line: an integer is a natural with a flag beside it.
        assertEquals(z(4).magnitude, minusFour.magnitude)
        assertFalse(z(4).isNegative)
        assertEquals(1, z(4).sign)
        assertEquals(0, z(0).sign)
    }

    @Test
    fun `there is no negative zero`() {
        val candidates = listOf(
            Integer.of(Natural.ZERO, isNegative = true),
            -Integer.ZERO,
            z(3) + z(-3),
            z(-3) - z(-3),
            z(0) * z(-5),
            z(-5) * z(0),
            Integer.parse("-0"),
            z(-7).pow(0) - Integer.ONE,
        )
        for (candidate in candidates) {
            assertFalse(candidate.isNegative, "zero must be positive-signed")
            assertTrue(candidate.isZero)
            assertEquals(Integer.ZERO, candidate)
            assertEquals(Integer.ZERO.hashCode(), candidate.hashCode())
            assertEquals("0", candidate.toString())
        }
    }

    @Test
    fun `arithmetic agrees with Long over every sign combination`() {
        // Small enough to be exhaustive, and it crosses zero in both operands, which is
        // where sign-and-magnitude arithmetic goes wrong.
        for (a in -7L..7L) {
            for (b in -7L..7L) {
                assertEquals(z(a + b), z(a) + z(b), "$a + $b")
                assertEquals(z(a - b), z(a) - z(b), "$a - $b")
                assertEquals(z(a * b), z(a) * z(b), "$a * $b")
                assertEquals(a.compareTo(b).sign, z(a).compareTo(z(b)).sign, "$a <=> $b")
                assertEquals(a == b, z(a) == z(b), "$a == $b")
            }
            assertEquals(z(-a), -z(a), "-($a)")
        }
    }

    @Test
    fun `ordering follows the number line`() {
        val shuffled = listOf(z(3), z(-10), z(0), z(-1), z(7), z(-2))
        assertEquals(listOf(z(-10), z(-2), z(-1), z(0), z(3), z(7)), shuffled.sorted())
        assertTrue(z(-1) < z(0))
        assertTrue(z(-10) < z(-2))
    }

    @Test
    fun `the whole Long range converts, including its awkward end`() {
        // -Long.MIN_VALUE does not fit in a Long.
        assertEquals("-9223372036854775808", z(Long.MIN_VALUE).toString())
        assertEquals("9223372036854775808", (-z(Long.MIN_VALUE)).toString())
        assertEquals("9223372036854775807", z(Long.MAX_VALUE).toString())
        assertEquals(z(Long.MIN_VALUE), z(Long.MIN_VALUE + 1) - Integer.ONE)
    }

    @Test
    fun `magnitude is unbounded in both directions`() {
        val big = Integer.parse("-123456789012345678901234567890")
        assertEquals("-123456789012345678901234567890", big.toString())
        assertEquals("15241578753238836750495351562536198787501905199875019052100", (big * big).toString())
        assertEquals(Integer.ZERO, big - big)
    }

    @Test
    fun `a power keeps a negative sign on odd exponents only`() {
        assertEquals(z(-8), z(-2).pow(3))
        assertEquals(z(4), z(-2).pow(2))
        assertEquals(z(1), z(-2).pow(0))
        assertEquals(z(-2), z(-2).pow(1))
        assertEquals(z(8), z(2).pow(3))
        assertThrows<IllegalArgumentException> { z(2).pow(-1) }
    }

    @Test
    fun `narrowing to natural reads the magnitude or refuses`() {
        // §3 — and §4.6: refusing is the point. Nothing takes an absolute value here.
        assertEquals(Natural.of(5), z(5).toNaturalOrNull())
        assertEquals(Natural.ZERO, z(0).toNaturalOrNull())
        assertNull(z(-5).toNaturalOrNull())
    }

    @Test
    fun `parse takes digits with an optional minus sign`() {
        assertEquals(z(-4), Integer.parse("-4"))
        assertEquals(z(4), Integer.parse("4"))
        assertEquals(z(7), Integer.parse("007"))

        for (bad in listOf("", "-", "--4", "+4", "4-", " 4", "- 4", "4.0")) {
            assertThrows<IllegalArgumentException>("should reject '$bad'") { Integer.parse(bad) }
        }
    }

    @Test
    fun `equality is structural`() {
        assertEquals(z(-4), Integer.of(Natural.of(4), isNegative = true))
        assertEquals(z(-4).hashCode(), Integer.parse("-4").hashCode())
        assertNotEquals(z(-4), z(4))
        assertNotEquals(z(4), z(5))
        assertFalse(z(4).equals(Natural.of(4)))
    }

    @Test
    fun `toString puts a minus sign on negatives`() {
        assertEquals("-4", z(-4).toString())
        assertEquals("4", z(4).toString())
    }
}
