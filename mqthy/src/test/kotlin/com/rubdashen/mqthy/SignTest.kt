package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.sign

/** README §4.4.1 — the tier stack: structural, numeric, and honestly undecided. */
class SignTest {

    private val bench = Workbench()

    private val sqrt2 = "root(value=2,index=2)"
    private val hiddenZero = "root(value=3+2*$sqrt2, index=2) - (1+$sqrt2)"

    private fun signOf(expression: String): SignKnowledge = bench.algebra.signOf(bench.real(expression))

    // ------------------------------------------------------------- what is known

    @Test
    fun `knowledge is a set of signs still possible`() {
        assertTrue(SignKnowledge.POSITIVE.isPositive)
        assertTrue(SignKnowledge.POSITIVE.isDecided)
        assertTrue(SignKnowledge.POSITIVE.isNonZero)
        assertTrue(SignKnowledge.POSITIVE.isNonNegative)

        // Non-negative is real knowledge without being a decision.
        assertFalse(SignKnowledge.NON_NEGATIVE.isDecided)
        assertTrue(SignKnowledge.NON_NEGATIVE.isNonNegative)
        assertFalse(SignKnowledge.NON_NEGATIVE.isNonZero)

        assertFalse(SignKnowledge.UNKNOWN.isDecided)
        assertFalse(SignKnowledge.UNKNOWN.isNonNegative)
        assertFalse(SignKnowledge.UNKNOWN.isNonZero)

        assertEquals("non-negative", SignKnowledge.NON_NEGATIVE.toString())
        assertEquals("unknown", SignKnowledge.UNKNOWN.toString())
    }

    @Test
    fun `sums and products of knowledge agree with every sign they could stand for`() {
        // Each piece of knowledge is a set of signs; an operation on two of them must
        // allow exactly the signs some choice of members can produce. Checked by brute
        // force against small integers standing in for each sign.
        val all = listOf(
            SignKnowledge.NEGATIVE to listOf(-1),
            SignKnowledge.ZERO to listOf(0),
            SignKnowledge.POSITIVE to listOf(1),
            SignKnowledge.NON_NEGATIVE to listOf(0, 1),
            SignKnowledge.NON_POSITIVE to listOf(-1, 0),
            SignKnowledge.NON_ZERO to listOf(-1, 1),
            SignKnowledge.UNKNOWN to listOf(-1, 0, 1),
        )
        // Magnitudes matter for a sum: 1 + (-1) is zero but 2 + (-1) is not.
        val sizes = listOf(1, 2)

        for ((left, leftSigns) in all) {
            for ((right, rightSigns) in all) {
                val sums = HashSet<Int>()
                val products = HashSet<Int>()
                for (a in leftSigns) for (b in rightSigns) for (m in sizes) for (n in sizes) {
                    sums += (a * m + b * n).sign
                    products += (a * m * b * n).sign
                }
                assertEquals(sums, possible(left + right), "$left + $right")
                assertEquals(products, possible(left * right), "$left * $right")
            }
            assertEquals(leftSigns.map { -it }.toSet(), possible(-left), "-$left")
        }
    }

    private fun possible(knowledge: SignKnowledge): Set<Int> = buildSet {
        if (knowledge.canBeNegative) add(-1)
        if (knowledge.canBeZero) add(0)
        if (knowledge.canBePositive) add(1)
    }

    // ----------------------------------------------------------- tier 1: structural

    @Test
    fun `tier 1 reads the sign off the shape of the tree`() {
        val oracle = SignOracle(Limits.DEFAULT)
        fun structural(expression: String) = oracle.structural(bench.real(expression))

        assertEquals(SignKnowledge.POSITIVE, structural("3"))
        assertEquals(SignKnowledge.NEGATIVE, structural("-3"))
        assertEquals(SignKnowledge.ZERO, structural("0"))

        // A Pow with a non-negative rational base is non-negative (§4.4.1).
        assertEquals(SignKnowledge.POSITIVE, structural(sqrt2))
        assertEquals(SignKnowledge.NEGATIVE, structural("negate($sqrt2)"))
        assertEquals(SignKnowledge.POSITIVE, structural("add(1, $sqrt2)"))
        assertEquals(SignKnowledge.POSITIVE, structural("add(3, multiply(2, $sqrt2))"))
        assertEquals(SignKnowledge.POSITIVE, structural("divide(1, $sqrt2)"))

        // The cube root of a negative is negative; its square is not.
        assertEquals(SignKnowledge.NEGATIVE, structural("root(value=-2, index=3)"))
        assertEquals(SignKnowledge.POSITIVE, structural("pow(root(value=-2, index=3), 2)"))

        // Mixed signs are beyond the shape alone.
        assertEquals(SignKnowledge.UNKNOWN, structural("subtract($sqrt2, 1)"))
        // ...but an even power of anything is non-negative, whatever it is of.
        assertEquals(SignKnowledge.NON_NEGATIVE, structural("pow(subtract($sqrt2, 1), 2)"))
    }

    // -------------------------------------------------------------- tier 2: numeric

    @Test
    fun `tier 2 proves a sign by excluding zero`() {
        assertEquals(SignKnowledge.POSITIVE, signOf("subtract($sqrt2, 1)"))
        assertEquals(SignKnowledge.NEGATIVE, signOf("subtract(1, $sqrt2)"))
        assertEquals(SignKnowledge.NEGATIVE, signOf("subtract($sqrt2, root(value=3,index=2))"))
        assertEquals(SignKnowledge.POSITIVE, signOf("subtract(root(value=2, index=3), divide(5, 4))"))
        assertEquals(SignKnowledge.POSITIVE, signOf("pow(subtract($sqrt2, 1), 2)"))
        assertEquals(SignKnowledge.NEGATIVE, signOf("divide(1, subtract(1, $sqrt2))"))
    }

    @Test
    fun `an enclosure really does contain the value`() {
        // √2, checked exactly: the low end squares to at most 2, the high end to at least
        // 2, and the two are one grid step apart. No decimal expansion is trusted.
        val oracle = SignOracle(Limits.DEFAULT)
        val two = Rational.of(2)
        for (bits in listOf(8, 64, 200, 1024)) {
            val interval = checkNotNull(oracle.enclose(bench.real(sqrt2), Grid(bits)))
            assertTrue(interval.low * interval.low <= two, "low end at $bits bits")
            assertTrue(interval.high * interval.high >= two, "high end at $bits bits")
            assertEquals(Rational.of(Integer.ONE, Natural.TWO.pow(bits)), interval.high - interval.low, "width at $bits bits")
        }

        // An odd root of a negative, bracketed from both sides: -2 < ³√(-7) < -1.9.
        val cubeRoot = checkNotNull(oracle.enclose(bench.real("root(value=-7, index=3)"), Grid(64)))
        assertTrue(cubeRoot.low > Rational.of(-2) && cubeRoot.high < Rational.of(-19, 10), cubeRoot.toString())
        assertTrue(cubeRoot.low.pow(3) <= Rational.of(-7) && cubeRoot.high.pow(3) >= Rational.of(-7))
    }

    @Test
    fun `the grid rounds outward and never inward`() {
        val grid = Grid(4) // sixteenths
        assertEquals(Rational.of(5, 16), grid.floor(Rational.of(1, 3)))
        assertEquals(Rational.of(6, 16), grid.ceiling(Rational.of(1, 3)))
        assertEquals(Rational.of(-6, 16), grid.floor(Rational.of(-1, 3)))
        assertEquals(Rational.of(-5, 16), grid.ceiling(Rational.of(-1, 3)))
        // A point already on the grid does not move.
        assertEquals(Rational.of(3, 4), grid.floor(Rational.of(3, 4)))
        assertEquals(Rational.of(3, 4), grid.ceiling(Rational.of(3, 4)))
        assertEquals(Rational.ZERO, grid.floor(Rational.ZERO))
    }

    @Test
    fun `a small difference is settled by more precision`() {
        // √(10⁴⁰ + 1) - 10²⁰ is about 5·10⁻²¹: positive, and far below what 64 bits of
        // absolute precision can tell from zero. Doubling the precision finds it.
        val root = "root(value=add(pow(10, 40), 1), index=2)"
        val tiny = "subtract($root, pow(10, 20))"
        assertEquals(SignKnowledge.POSITIVE, signOf(tiny))

        // abs proves the sign and hands the tree back exactly as it was.
        val expected = "real, √1" + "0".repeat(39) + "1 - 1" + "0".repeat(20)
        assertEquals(expected, bench.describe("abs($tiny)"))

        // Nudged down by 10⁻²⁵ it is still positive, but now a 64-bit interval lands on
        // both sides of zero. Capped at 64 bits there is no answer — and it says so.
        val straddling = "subtract($root, add(pow(10, 20), divide(1, pow(10, 25))))"
        assertEquals(SignKnowledge.POSITIVE, signOf(straddling))

        val shortSighted = Workbench(Algebra(Limits(startPrecisionBits = 64, maxPrecisionBits = 64)))
        assertEquals(SignKnowledge.UNKNOWN, shortSighted.algebra.signOf(shortSighted.real(straddling)))
        assertEquals("undefined(sign_unknown)", shortSighted.describe("abs($straddling)"))
        assertEquals("undefined(sign_unknown)", shortSighted.describe("divide(1, $straddling)"))
    }

    // --------------------------------------------------------- tier 3: the honest end

    @Test
    fun `intervals are one-sided - a true zero is never proven`() {
        // Exactly zero, never canonicalised. Every interval around it straddles zero, at
        // every precision, so no budget would ever be enough.
        val knowledge = signOf(hiddenZero)
        assertFalse(knowledge.isDecided)
        assertTrue(knowledge.canBeZero)
        assertEquals(SignKnowledge.UNKNOWN, knowledge)

        // A bigger budget changes nothing. That is not a tuning problem.
        val patient = Workbench(Algebra(Limits(maxPrecisionBits = 16384)))
        assertEquals(SignKnowledge.UNKNOWN, patient.algebra.signOf(patient.real(hiddenZero)))
    }

    @Test
    fun `a zero that does canonicalise is simply zero`() {
        assertEquals(SignKnowledge.ZERO, signOf("subtract($sqrt2, $sqrt2)"))
        assertEquals(SignKnowledge.ZERO, signOf("subtract(multiply($sqrt2, $sqrt2), 2)"))
    }

    @Test
    fun `partial knowledge is still knowledge`() {
        // The square of the hidden zero: not decided, but provably not negative.
        val square = signOf("pow($hiddenZero, 2)")
        assertFalse(square.isDecided)
        assertEquals(SignKnowledge.NON_NEGATIVE, square)
    }

    @Test
    fun `a root too large to extract is declined, not guessed`() {
        // The millionth root of 2 at 64 bits would mean a 64-million-bit number. Tier 2
        // says "not at this precision", which is sound, and the answer stays open.
        val oracle = SignOracle(Limits.DEFAULT)
        val huge = bench.real("root(value=2, index=1000000)")
        assertNull(oracle.enclose(huge, Grid(64)))

        // Tier 1 still knows it is positive, so nothing is lost here.
        assertEquals(SignKnowledge.POSITIVE, bench.algebra.signOf(huge))
        assertEquals("undefined(sign_unknown)", bench.describe("abs(subtract(root(value=2, index=1000000), 1))"))
    }
}
