package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * README §10 — the floor of the number tower.
 *
 * These are written against the [Natural] interface and never mention the backend, so
 * they are the safety net §10.1 asks for when the hand-written bignum is swapped in.
 */
class NaturalTest {

    private fun n(value: Long): Natural = Natural.of(value)

    private fun n(digits: String): Natural = Natural.parse(digits)

    @Test
    fun `zero and one are what they say`() {
        assertTrue(Natural.ZERO.isZero)
        assertFalse(Natural.ONE.isZero)
        assertEquals(n(0), Natural.ZERO)
        assertEquals(n(1), Natural.ONE)
    }

    @Test
    fun `a natural cannot be negative`() {
        assertThrows<IllegalArgumentException> { Natural.of(-1) }
    }

    @Test
    fun `parse takes ASCII digits and nothing else`() {
        assertEquals(n(13), n("13"))

        val arabicThree = Char(0x0663).toString()
        for (bad in listOf("", "-1", "+1", "1.5", " 1", "1 ", "1e3", "0x10", "1_000", arabicThree)) {
            assertThrows<IllegalArgumentException>("should reject '$bad'") { Natural.parse(bad) }
        }
    }

    @Test
    fun `leading zeros do not change the number`() {
        assertEquals(n(7), n("007"))
        assertTrue(n("000").isZero)
        assertEquals("7", n("007").toString())
    }

    @Test
    fun `magnitude is unbounded`() {
        // Past every fixed-width type the JVM has.
        val twoToThe64 = n(Long.MAX_VALUE) + n(Long.MAX_VALUE) + n(2)
        assertEquals("18446744073709551616", twoToThe64.toString())
        assertEquals(n("18446744073709551616"), n(2).pow(64))
        assertEquals("1267650600228229401496703205376", n(2).pow(100).toString())
    }

    @Test
    fun `addition and multiplication`() {
        assertEquals(n(13), n(1) + n(12))
        assertEquals(n(12), n(3) * n(4))
        assertEquals(n(5), n(5) + Natural.ZERO)
        assertEquals(Natural.ZERO, n(5) * Natural.ZERO)
        assertEquals(n(5), n(5) * Natural.ONE)
        assertEquals(
            n("121932631137021795226185032733622923332237463801111263526900"),
            n("123456789012345678901234567890") * n("987654321098765432109876543210"),
        )
    }

    @Test
    fun `subtraction needs the larger operand first`() {
        assertEquals(n(2), n(5) - n(3))
        assertEquals(Natural.ZERO, n(5) - n(5))

        // 3 - 5 is an integer, not a natural; asking for it here is a caller bug.
        val error = assertThrows<IllegalArgumentException> { n(3) - n(5) }
        assertTrue(error.message!!.contains("not closed under subtraction"), error.message)
    }

    @Test
    fun `division gives a quotient and a remainder`() {
        assertEquals(Natural.DivRem(n(3), n(2)), n(17).divRem(n(5)))
        assertEquals(Natural.DivRem(n(0), n(5)), n(5).divRem(n(17)))
        assertEquals(Natural.DivRem(n(0), n(0)), n(0).divRem(n(5)))
        assertEquals(Natural.DivRem(n(4), n(0)), n(20).divRem(n(5)))

        val big = n(2).pow(100) + n(7)
        assertEquals(Natural.DivRem(n(2).pow(50), n(7)), big.divRem(n(2).pow(50)))
    }

    @Test
    fun `dividing by zero is a caller bug at this layer`() {
        // The language's own division by zero becomes a value two layers up (§5).
        assertThrows<IllegalArgumentException> { n(5).divRem(Natural.ZERO) }
    }

    @Test
    fun `greatest common divisor`() {
        assertEquals(n(6), n(12).gcd(n(18)))
        assertEquals(n(1), n(17).gcd(n(5)))
        assertEquals(n(5), n(0).gcd(n(5)))
        assertEquals(n(5), n(5).gcd(n(0)))
        assertEquals(n(0), n(0).gcd(n(0)))
        assertEquals(n(2).pow(40), n(2).pow(100).gcd(n(2).pow(40) * n(3)))
    }

    @Test
    fun `powers by repeated squaring`() {
        assertEquals(n(8), n(2).pow(3))
        assertEquals(n(1024), n(2).pow(10))
        assertEquals(n(7), n(7).pow(1))
        assertEquals(n(1), n(7).pow(0))
        assertEquals(n(0), n(0).pow(5))
        assertEquals("1" + "0".repeat(30), n(10).pow(30).toString())
        assertEquals(n(3).pow(7) * n(3).pow(6), n(3).pow(13))
    }

    @Test
    fun `zero to the zero is the empty product down here`() {
        // Arithmetic's convention, not the language's: `pow(0, 0)` in Mqthy source is
        // undefined(not_in_domain), and that rule belongs to the Real layer (§4.4.1).
        assertEquals(n(1), n(0).pow(0))
    }

    @Test
    fun `a natural has no negative powers`() {
        assertThrows<IllegalArgumentException> { n(2).pow(-1) }
    }

    @Test
    fun `ordering follows the number line`() {
        assertTrue(n(3) < n(5))
        assertTrue(n(5) > n(3))
        assertEquals(0, n(5).compareTo(n("5")))
        assertTrue(n(Long.MAX_VALUE) < n(2).pow(64))
        assertEquals(listOf(n(0), n(1), n(7), n(100)), listOf(n(100), n(1), n(0), n(7)).sorted())
    }

    @Test
    fun `equality is structural`() {
        assertEquals(n(5), n("5"))
        assertEquals(n(5), n("005"))
        assertEquals(n(5).hashCode(), n("005").hashCode())
        assertEquals(n(2) + n(3), n(5))
        assertNotEquals(n(5), n(6))
        assertFalse(n(5).equals(5L))
    }

    @Test
    fun `toString is plain decimal digits`() {
        assertEquals("0", Natural.ZERO.toString())
        assertEquals("13", n(13).toString())
    }

    @Test
    fun `bit length is the size of the magnitude`() {
        assertEquals(0, n(0).bitLength)
        assertEquals(1, n(1).bitLength)
        assertEquals(2, n(2).bitLength)
        assertEquals(2, n(3).bitLength)
        assertEquals(8, n(255).bitLength)
        assertEquals(9, n(256).bitLength)
        assertEquals(65, n(2).pow(64).bitLength)

        // The defining property: 2^(bits-1) <= n < 2^bits.
        for (value in listOf(n(1), n(7), n(8), n(1000), n(2).pow(100) + n(1), n(10).pow(50))) {
            val bits = value.bitLength
            assertTrue(n(2).pow(bits - 1) <= value && value < n(2).pow(bits), "$value")
        }
    }

    @Test
    fun `parity and narrowing to Int`() {
        assertTrue(n(0).isEven)
        assertFalse(n(1).isEven)
        assertTrue(n(2).pow(100).isEven)
        assertFalse((n(2).pow(100) + n(1)).isEven)

        assertEquals(0, n(0).toIntOrNull())
        assertEquals(Int.MAX_VALUE, n(Int.MAX_VALUE.toLong()).toIntOrNull())
        assertEquals(null, n(Int.MAX_VALUE.toLong() + 1).toIntOrNull())
        assertEquals(null, n(2).pow(100).toIntOrNull())
    }

    @Test
    fun `floor root is the largest whole root`() {
        assertEquals(n(2), n(4).floorRoot(2))
        assertEquals(n(2), n(8).floorRoot(2))
        assertEquals(n(3), n(9).floorRoot(2))
        assertEquals(n(3), n(15).floorRoot(2))
        assertEquals(n(4), n(16).floorRoot(2))
        assertEquals(n(2), n(8).floorRoot(3))
        assertEquals(n(2), n(26).floorRoot(3))
        assertEquals(n(3), n(27).floorRoot(3))

        // Zero, one, and an index of one are their own answers.
        assertEquals(n(0), n(0).floorRoot(5))
        assertEquals(n(1), n(1).floorRoot(5))
        assertEquals(n(77), n(77).floorRoot(1))

        // An index beyond the number's own size leaves only 1.
        assertEquals(n(1), n(5).floorRoot(10))
        assertEquals(n(1), n(1000).floorRoot(64))

        // A perfect power far past any fixed width, and its neighbours either side.
        val root = n("123456789012345678901234567890")
        val cube = root.pow(3)
        assertEquals(root, cube.floorRoot(3))
        assertEquals(root, (cube + n(1)).floorRoot(3))
        assertEquals(root - n(1), (cube - n(1)).floorRoot(3))

        assertThrows<IllegalArgumentException> { n(4).floorRoot(0) }
    }
}
