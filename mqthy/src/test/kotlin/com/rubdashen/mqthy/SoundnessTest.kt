package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.fail
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Random

/**
 * README §6 — "Two structurally distinct expressions may be mathematically equal — that
 * is acceptable. **A wrong answer is not.**"
 *
 * The other tests check answers someone thought of. This one checks answers nobody
 * thought of. It writes random Mqthy expressions, runs each one through the real parser
 * and the real algebra, and separately works out what the expression *means* with plain
 * 60-digit decimal arithmetic that knows nothing about rules, canonical forms or trees.
 * Then it holds Mqthy to the only standard the README sets:
 *
 *  - if Mqthy returns a number, the mathematics must have one, and it must be that one;
 *  - if the mathematics has a number and Mqthy does not, Mqthy must have said *"I could
 *    not tell"* (`sign_unknown`, `budget_exhausted`) — never *"there is none"*.
 *
 * Incompleteness passes. Wrongness, in either direction, does not.
 */
class SoundnessTest {

    private companion object {
        const val SEED = 2_718_281_828L
        const val ROUNDS = 4_000
        const val DEPTH = 4

        val PRECISION = MathContext(60)

        /** Below this the reference treats a value as exactly zero: nothing this small is otherwise reachable. */
        val NEGLIGIBLE = BigDecimal("1e-40")

        val TOLERANCE = BigDecimal("1e-30")

        /** Exponents as (source text, numerator, denominator), in lowest terms. */
        val EXPONENTS = listOf(
            Triple("2", 2, 1), Triple("3", 3, 1), Triple("-1", -1, 1), Triple("-2", -2, 1),
            Triple("0", 0, 1), Triple("1", 1, 1), Triple("0.5", 1, 2), Triple("divide(1, 3)", 1, 3),
            Triple("divide(2, 3)", 2, 3), Triple("divide(3, 2)", 3, 2), Triple("divide(-1, 2)", -1, 2),
        )

        /** Root indices as (source text, exponent numerator, exponent denominator). */
        val INDICES = listOf(
            Triple("2", 1, 2), Triple("2", 1, 2), Triple("3", 1, 3), Triple("4", 1, 4),
            Triple("-2", -1, 2), Triple("0.5", 2, 1), Triple("divide(3, 2)", 2, 3),
        )
    }

    private val random = Random(SEED)
    private val bench = Workbench()
    private val oracle = SignOracle(Limits.DEFAULT)

    /** A Mqthy expression, and what plain arithmetic says it is — `null` where it has no value. */
    private class Sample(val source: String, val reference: BigDecimal?)

    /** The reference could not follow (a number out of its range). The sample is skipped. */
    private class OutOfRange : RuntimeException()

    // ------------------------------------------------------------ the generator

    private fun expression(depth: Int): Sample {
        if (depth == 0 || random.nextInt(6) == 0) return literal()
        return when (random.nextInt(12)) {
            0, 1 -> binary("add", depth) { a, b -> a.add(b, PRECISION) }
            2, 3 -> binary("subtract", depth) { a, b -> a.subtract(b, PRECISION) }
            4, 5 -> binary("multiply", depth) { a, b -> a.multiply(b, PRECISION) }
            6 -> binary("divide", depth) { a, b -> if (isZero(b)) null else a.divide(b, PRECISION) }
            7 -> unary("negate", depth) { it.negate() }
            8 -> unary("abs", depth) { it.abs() }
            9, 10 -> {
                val (text, up, down) = INDICES[random.nextInt(INDICES.size)]
                val value = expression(depth - 1)
                Sample("root(value=${value.source}, index=$text)", value.reference?.let { power(it, up, down) })
            }
            else -> {
                val (text, up, down) = EXPONENTS[random.nextInt(EXPONENTS.size)]
                val base = expression(depth - 1)
                Sample("pow(${base.source}, $text)", base.reference?.let { power(it, up, down) })
            }
        }
    }

    private fun literal(): Sample = when (random.nextInt(12)) {
        0 -> Sample("0.5", BigDecimal("0.5"))
        1 -> Sample("1.5", BigDecimal("1.5"))
        2 -> Sample("0.25", BigDecimal("0.25"))
        else -> (random.nextInt(13) - 3).let { Sample(it.toString(), BigDecimal(it)) }
    }

    private fun binary(name: String, depth: Int, apply: (BigDecimal, BigDecimal) -> BigDecimal?): Sample {
        val a = expression(depth - 1)
        val b = expression(depth - 1)
        val reference = if (a.reference == null || b.reference == null) null else apply(a.reference, b.reference)
        return Sample("$name(${a.source}, ${b.source})", reference)
    }

    private fun unary(name: String, depth: Int, apply: (BigDecimal) -> BigDecimal): Sample {
        val a = expression(depth - 1)
        return Sample("$name(${a.source})", a.reference?.let(apply))
    }

    // ------------------------------------------- the reference: real-number semantics

    private fun isZero(value: BigDecimal): Boolean = value.abs() < NEGLIGIBLE

    /** `value ^ (up / down)` over the reals, or `null` where the reals have no such number. */
    private fun power(value: BigDecimal, up: Int, down: Int): BigDecimal? {
        val zero = isZero(value)
        if (up == 0) return if (zero) null else BigDecimal.ONE
        if (zero) return if (up < 0) null else BigDecimal.ZERO

        var root = value
        if (down > 1) {
            if (value.signum() < 0 && down % 2 == 0) return null
            val magnitude = nthRoot(value.abs(), down)
            root = if (value.signum() < 0) magnitude.negate() else magnitude
        }
        val powered = root.pow(Math.abs(up), PRECISION)
        return if (up < 0) BigDecimal.ONE.divide(powered, PRECISION) else powered
    }

    private fun nthRoot(value: BigDecimal, index: Int): BigDecimal {
        val start = Math.pow(value.toDouble(), 1.0 / index)
        if (start.isNaN() || start.isInfinite() || start == 0.0) throw OutOfRange()
        var guess = BigDecimal(start)
        repeat(8) {
            val correction = value.divide(guess.pow(index - 1, PRECISION), PRECISION)
            guess = guess.multiply(BigDecimal(index - 1)).add(correction).divide(BigDecimal(index), PRECISION)
        }
        return guess
    }

    private fun decimal(value: Rational): BigDecimal =
        BigDecimal(value.numerator.toString()).divide(BigDecimal(value.denominator.toString()), PRECISION)

    // -------------------------------------------------------------------- the tests

    @Test
    fun `no random expression gets a wrong answer`() {
        var agreed = 0
        var bothUndefined = 0
        var declined = 0
        var skipped = 0

        repeat(ROUNDS) { round ->
            val sample = try {
                expression(DEPTH)
            } catch (outOfRange: OutOfRange) {
                skipped++
                return@repeat
            }
            val context = "seed $SEED, round $round: ${sample.source}"
            val value = bench.value(sample.source)
            val reference = sample.reference

            when (value) {
                is Real -> {
                    if (reference == null) {
                        fail("Mqthy gave ${value.display()} where the reals have no value. $context")
                    }
                    val interval = oracle.enclose(value, Grid(160))
                    if (interval == null) {
                        skipped++
                    } else {
                        val slack = TOLERANCE.multiply(reference.abs().max(BigDecimal.ONE))
                        val low = decimal(interval.low).subtract(slack)
                        val high = decimal(interval.high).add(slack)
                        assertTrue(
                            reference in low..high,
                            "Mqthy gave ${value.display()}, enclosed in [$low, $high]; the value is $reference. $context",
                        )
                        agreed++
                    }
                }

                is Undefined -> {
                    if (reference == null) {
                        bothUndefined++
                    } else {
                        // A number exists and Mqthy has none. That is only acceptable as
                        // an admission of not knowing — never as a claim that it is not there.
                        assertTrue(
                            value.reason == UndefinedReason.SIGN_UNKNOWN || value.reason == UndefinedReason.BUDGET_EXHAUSTED,
                            "Mqthy says $value, but the value is $reference. $context",
                        )
                        declined++
                    }
                }
            }
        }

        // The test must have actually tested something, and "I could not tell" must be
        // the exception rather than the habit.
        val summary = "agreed=$agreed bothUndefined=$bothUndefined declined=$declined skipped=$skipped"
        println("SoundnessTest: $summary")
        assertTrue(agreed > ROUNDS / 2, summary)
        assertTrue(bothUndefined > ROUNDS / 50, summary)
        assertTrue(declined < ROUNDS / 10, summary)
    }

    @Test
    fun `the type filter never calls a whole number a misfit`() {
        // §3, held to the same standard as the algebra. Saying "narrowing" is a claim
        // that the value does not fit; it must never be made of a value that does. Saying
        // "type_unknown" claims nothing and is always allowed — but it should be rare,
        // so a tree that is plainly not whole must actually be called a narrowing.
        val checker = TypeChecker()
        var narrowed = 0
        var undecided = 0

        repeat(ROUNDS) { round ->
            val sample = try {
                expression(DEPTH)
            } catch (outOfRange: OutOfRange) {
                return@repeat
            }
            val value = bench.value(sample.source)
            val reference = sample.reference
            // Rationals are exact and tested exactly elsewhere; this is about trees.
            if (value !is Real || value is Num || reference == null) return@repeat
            // Past this size 60 digits can no longer see the units place.
            if (reference.abs() > BigDecimal("1e25")) return@repeat

            val context = "seed $SEED, round $round: ${sample.source} = $reference"
            val nearest = reference.setScale(0, RoundingMode.HALF_EVEN)
            val distance = reference.subtract(nearest).abs()
            val whole = distance < TOLERANCE
            val natural = whole && nearest.signum() >= 0

            val asRational = checker.fits(value, TypeName.RATIONAL)
            val asInteger = checker.fits(value, TypeName.INTEGER)
            val asNatural = checker.fits(value, TypeName.NATURAL)

            // A tree is never waved through into a narrower type.
            assertTrue(TypeChecker.Fit.YES !in listOf(asRational, asInteger, asNatural), context)
            assertEquals(TypeChecker.Fit.YES, checker.fits(value, TypeName.REAL), context)

            // No false claims.
            if (asInteger == TypeChecker.Fit.NO) assertTrue(!whole, "called not an integer, but it is $nearest. $context")
            if (asNatural == TypeChecker.Fit.NO) assertTrue(!natural, "called not a natural, but it is $nearest. $context")

            // The lattice is nested, so the verdicts have to be too.
            if (asRational == TypeChecker.Fit.NO) assertEquals(TypeChecker.Fit.NO, asInteger, context)
            if (asInteger == TypeChecker.Fit.NO) assertEquals(TypeChecker.Fit.NO, asNatural, context)

            // And where it is easy, it must be said.
            if (distance > BigDecimal("1e-9") && oracle.enclose(value, Grid(256)) != null) {
                assertEquals(TypeChecker.Fit.NO, asInteger, "plainly not whole. $context")
            }

            if (asInteger == TypeChecker.Fit.NO) narrowed++ else undecided++
        }

        val summary = "narrowed=$narrowed undecided=$undecided"
        println("SoundnessTest (types): $summary")
        assertTrue(narrowed > ROUNDS / 20, summary)
    }

    @Test
    fun `the same expression always builds the same tree`() {
        repeat(ROUNDS / 4) {
            val source = sampleSource() ?: return@repeat
            assertEquals(bench.describe(source), bench.describe(source), source)
            assertEquals(bench.value(source), bench.value(source), source)
        }
    }

    @Test
    fun `a sum does not depend on order or grouping`() {
        // §4.3: n-ary, flattened, sorted — so this is the same *tree*, not just the same number.
        repeat(ROUNDS / 4) { round ->
            val a = sampleSource() ?: return@repeat
            val b = sampleSource() ?: return@repeat
            val c = sampleSource() ?: return@repeat
            val context = "seed $SEED, round $round: a=$a b=$b c=$c"

            assertSameValue("add($a, $b)", "add($b, $a)", context)
            assertSameValue("add(add($a, $b), $c)", "add($a, add($b, $c))", context)
        }
    }

    @Test
    fun `a product does not depend on order, and is the same number however it is grouped`() {
        // Order gives the same tree. Grouping is only promised to give the same *number*:
        // with five rules and no factoring, 8^(1/6) · 8^(1/6) · 8^(1/2) comes out as
        // 2√8 one way round and 4 · ⁶√8 the other. Both are right. §6 calls that
        // incomplete by design, and this holds it to never being more than that.
        repeat(ROUNDS / 4) { round ->
            val a = sampleSource() ?: return@repeat
            val b = sampleSource() ?: return@repeat
            val c = sampleSource() ?: return@repeat
            val context = "seed $SEED, round $round: a=$a b=$b c=$c"

            assertSameValue("multiply($a, $b)", "multiply($b, $a)", context)
            assertSameNumber("multiply(multiply($a, $b), $c)", "multiply($a, multiply($b, $c))", context)
        }
    }

    @Test
    fun `everything is its own additive and multiplicative inverse partner`() {
        repeat(ROUNDS / 4) { round ->
            val x = sampleSource() ?: return@repeat
            val value = bench.value(x)
            val context = "seed $SEED, round $round: x=$x"
            if (value !is Real) return@repeat

            assertEquals("natural, 0", bench.describe("subtract($x, $x)"), context)
            assertEquals("natural, 0", bench.describe("add($x, negate($x))"), context)
            assertEquals(value, bench.value("negate(negate($x))"), context)
            assertEquals(value, bench.value("add($x, 0)"), context)
            assertEquals(value, bench.value("multiply(1, $x)"), context)
            assertEquals(value, bench.value("divide($x, 1)"), context)
            assertEquals(value, bench.value("pow($x, 1)"), context)

            // x / x is 1 when x is known not to be zero, and is never anything else that
            // claims to be a number.
            val quotient = bench.value("divide($x, $x)")
            val zeroness = bench.algebra.signOf(value)
            when {
                zeroness.isNonZero -> assertEquals("natural, 1", bench.describe(quotient), context)
                zeroness.isZero -> assertEquals("undefined(division_by_zero)", quotient.toString(), context)
                else -> assertEquals("undefined(sign_unknown)", quotient.toString(), context)
            }
        }
    }

    private fun sampleSource(): String? = try {
        expression(DEPTH - 1).source
    } catch (outOfRange: OutOfRange) {
        null
    }

    /**
     * Equal as values. Where neither side has one, they must at least agree that they do
     * not — the reasons may differ, because "first undefined operand wins" depends on
     * which operand is first.
     */
    private fun assertSameValue(left: String, right: String, context: String) {
        val a = bench.value(left)
        val b = bench.value(right)
        if (a is Real || b is Real) {
            assertEquals(a, b, "$left vs $right. $context")
        }
    }

    /**
     * Equal as numbers, whatever the trees look like: two sound enclosures of one value
     * always overlap, so two that do not are two different values — and one of them is
     * a wrong answer. Compared exactly; there is no tolerance here.
     */
    private fun assertSameNumber(left: String, right: String, context: String) {
        val a = bench.value(left)
        val b = bench.value(right)
        if (a is Real && b is Real) {
            val x = oracle.enclose(a, Grid(200)) ?: return
            val y = oracle.enclose(b, Grid(200)) ?: return
            assertTrue(x.low <= y.high && y.low <= x.high, "$left is in $x but $right is in $y. $context")
        } else {
            assertEquals(a is Real, b is Real, "$left is $a but $right is $b. $context")
        }
    }
}
