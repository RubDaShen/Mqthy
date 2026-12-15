package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §4.4.1, §6 — canonical form, the five rules, and the guards around them. */
class AlgebraTest {

    private val bench = Workbench()

    private val sqrt2 = "root(value=2,index=2)"
    private val sqrt3 = "root(value=3,index=2)"

    /** Exactly zero, and — because §6 does not denest — unable to show it. */
    private val hiddenZero = "root(value=3+2*$sqrt2, index=2) - (1+$sqrt2)"

    private fun step(rule: Rule, before: String, after: String) = RewriteStep(rule, before, after)

    // -------------------------------------------------------------------------- sums

    @Test
    fun `like terms are collected, so x + x and 2x are one object`() {
        val doubled = bench.real("add($sqrt2, $sqrt2)")
        assertEquals("Mul(2, Pow(2, 1/2))", doubled.toString())
        assertEquals("2√2", doubled.display())
        assertEquals(bench.value("multiply(2, $sqrt2)"), doubled)

        assertEquals("5√2", bench.real("add(multiply(2, $sqrt2), multiply(3, $sqrt2))").display())
    }

    @Test
    fun `x minus x is zero, whatever shape x has`() {
        val shapes = listOf(
            "3",
            "divide(2, 7)",
            sqrt2,
            "add(1, $sqrt2)",
            "multiply(3, $sqrt2)",
            "multiply($sqrt2, $sqrt3)",
            "pow(add(1, $sqrt2), 2)",
            "divide(1, add(1, $sqrt2))",
            "add($sqrt2, add($sqrt3, 5))",
        )
        for (x in shapes) {
            assertEquals("natural, 0", bench.describe("subtract($x, $x)"), "x = $x")
            assertEquals("natural, 0", bench.describe("add($x, negate($x))"), "x = $x")
        }
    }

    @Test
    fun `sums are flattened, sorted, and keep their constant last`() {
        val expected = "Add(Pow(2, 1/2), Pow(3, 1/2), 1)"
        assertEquals(expected, bench.value("add(add(1, $sqrt2), $sqrt3)").toString())
        assertEquals(expected, bench.value("add(1, add($sqrt2, $sqrt3))").toString())
        assertEquals(expected, bench.value("add($sqrt3, add($sqrt2, 1))").toString())
        assertEquals("√2 + √3 + 1", bench.real("add($sqrt3, add($sqrt2, 1))").display())
    }

    @Test
    fun `a rational times a sum is that sum, scaled`() {
        // §6 leaves no choice here. Flattening makes x + x a sum with doubled terms, so
        // 2·x has to be that same sum — or `x + x` and `2·x` would be different objects.
        val x = "add(1, $sqrt2)"
        assertEquals(bench.value("add($x, $x)"), bench.value("multiply(2, $x)"))
        assertEquals("Add(Mul(2, Pow(2, 1/2)), 2)", bench.value("multiply(2, $x)").toString())
        assertEquals("2√2 + 2", bench.real("multiply(2, $x)").display())

        val negated = bench.real("negate($x)")
        assertEquals("Add(Mul(-1, Pow(2, 1/2)), -1)", negated.toString())
        assertEquals("-√2 - 1", negated.display())

        assertEquals("√2 / 2 + 1/2", bench.real("divide($x, 2)").display())
        assertEquals("2 - √2", bench.real("subtract(3, $x)").display())

        // Only a rational is spread. A radical times a sum is a product, and stays one.
        assertEquals("√2 · (√2 + 1)", bench.real("multiply($sqrt2, $x)").display())
    }

    @Test
    fun `inside a product a sum is held as its primitive part`() {
        // The rational the terms have in common moves to the coefficient...
        val product = bench.real("multiply($sqrt3, add(2, multiply(2, $sqrt2)))")
        assertEquals("Mul(2, Pow(3, 1/2), Add(Pow(2, 1/2), 1))", product.toString())
        assertEquals("2√3 · (√2 + 1)", product.display())

        // ...signed so the sum opens with a plus...
        assertEquals("-√3 · (√2 - 1)", bench.real("multiply($sqrt3, subtract(1, $sqrt2))").display())

        // ...and fractions are cleared the same way.
        assertEquals("√3 · (2√2 + 1) / 2", bench.real("multiply($sqrt3, add($sqrt2, 0.5))").display())

        // On its own, a sum is left exactly as it is.
        assertEquals("√2 + 1/2", bench.real("add($sqrt2, 0.5)").display())
        assertEquals("2√2 + 2", bench.real("add(2, multiply(2, $sqrt2))").display())
    }

    @Test
    fun `proportional sums are the same base`() {
        // 2 + 2√2 is twice 1 + √2, so rule 4 applies and the quotient is exact.
        val small = "add(1, $sqrt2)"
        val big = "add(2, multiply(2, $sqrt2))"
        assertEquals("natural, 2", bench.describe("divide($big, $small)"))
        assertEquals("rational, 1/2", bench.describe("divide($small, $big)"))
        assertEquals("integer, -1", bench.describe("divide(subtract(1, $sqrt2), subtract($sqrt2, 1))"))

        val outcome = bench.run("multiply($big, $small)")
        assertEquals("Mul(2, Pow(Add(Pow(2, 1/2), 1), 2))", outcome.value.toString())
        assertEquals(
            listOf(step(Rule.POW_SAME_BASE, "(2√2 + 2) · (√2 + 1)", "2(√2 + 1)²")),
            outcome.trace,
        )

        // The same content comes out of a whole power.
        assertEquals(bench.value("multiply($big, $big)"), bench.value("pow($big, 2)"))
        assertEquals("4(√2 + 1)²", bench.real("pow($big, 2)").display())
    }

    @Test
    fun `a rational between two sums does not care how the product was grouped`() {
        // Found by SoundnessTest: (a·k)·c and a·(k·c) once left `k` spread through
        // whichever sum it met first, and came out as two different trees.
        val a = "add(9, root(value=6, index=4))"
        val c = "subtract($sqrt2, 2)"
        val k = "divide(-3, 4)"
        val left = bench.real("multiply(multiply($a, $k), $c)")
        assertEquals(left, bench.value("multiply($a, multiply($k, $c))"))
        assertEquals(left, bench.value("multiply($k, multiply($a, $c))"))
        assertEquals("-3(√2 - 2) · (⁴√6 + 9) / 4", left.display())
    }

    @Test
    fun `identities collapse`() {
        val x = bench.value("add(1, $sqrt2)")
        assertEquals(x, bench.value("add(add(1, $sqrt2), 0)"))
        assertEquals(x, bench.value("multiply(1, add(1, $sqrt2))"))
        assertEquals(x, bench.value("negate(negate(add(1, $sqrt2)))"))
        assertEquals(x, bench.value("subtract(add(1, $sqrt2), 0)"))
        assertEquals(x, bench.value("divide(add(1, $sqrt2), 1)"))
        assertEquals("natural, 0", bench.describe("multiply(0, $sqrt2)"))
    }

    @Test
    fun `a sum never has a trace`() {
        // Nothing a sum does is one of the five rules.
        assertTrue(bench.run("add($sqrt2, $sqrt2)").trace.isEmpty())
        assertTrue(bench.run("subtract(add(1, $sqrt2), add(1, $sqrt2))").trace.isEmpty())
    }

    @Test
    fun `addition and multiplication commute and associate structurally`() {
        val a = sqrt2
        val b = "add(1, $sqrt3)"
        val c = "divide(1, $sqrt3)"
        assertEquals(bench.value("add($a, $b)"), bench.value("add($b, $a)"))
        assertEquals(bench.value("multiply($a, $b)"), bench.value("multiply($b, $a)"))
        assertEquals(bench.value("add(add($a, $b), $c)"), bench.value("add($a, add($b, $c))"))
        assertEquals(bench.value("multiply(multiply($a, $b), $c)"), bench.value("multiply($a, multiply($b, $c))"))
    }

    // ---------------------------------------------------------------------- products

    @Test
    fun `arithmetic is not a rewrite`() {
        // §8: `Mul(3, 4) → 12` produces an empty trace. The absorb is the whole story.
        val outcome = bench.run("multiply(3, 4)")
        assertEquals("natural, 12", bench.describe(outcome.value))
        assertTrue(outcome.trace.isEmpty())
        assertEquals("3 · 4", outcome.combination)
    }

    @Test
    fun `a coefficient sits in front of its radical`() {
        assertEquals("Mul(3, Pow(2, 1/2))", bench.value("multiply(3, $sqrt2)").toString())
        assertEquals("3√2", bench.real("multiply(3, $sqrt2)").display())
        assertEquals("-3√2", bench.real("multiply(-3, $sqrt2)").display())
        assertEquals("-√2", bench.real("negate($sqrt2)").display())

        // A fractional coefficient is read as a division, which is how it is written.
        assertEquals("Mul(1/2, Pow(2, 1/2))", bench.value("divide($sqrt2, 2)").toString())
        assertEquals("√2 / 2", bench.real("divide($sqrt2, 2)").display())
        assertEquals("3√2 / 2", bench.real("multiply(divide(3, 2), $sqrt2)").display())
        assertEquals("-√2 / 2", bench.real("divide($sqrt2, -2)").display())

        assertEquals("√2 · √3", bench.real("multiply($sqrt3, $sqrt2)").display())
    }

    @Test
    fun `rule 4 treats a bare factor as a power of one`() {
        val outcome = bench.run("multiply(add(1, $sqrt2), add(1, $sqrt2))")
        assertEquals("Pow(Add(Pow(2, 1/2), 1), 2)", outcome.value.toString())
        assertEquals(
            listOf(step(Rule.POW_SAME_BASE, "(√2 + 1) · (√2 + 1)", "(√2 + 1)²")),
            outcome.trace,
        )
    }

    @Test
    fun `rule 4 then rule 2 - a thing over itself is one`() {
        val outcome = bench.run("divide($sqrt2, $sqrt2)")
        assertEquals("natural, 1", bench.describe(outcome.value))
        assertEquals(
            listOf(
                step(Rule.POW_SAME_BASE, "√2 / √2", "2⁰"),
                step(Rule.POW_ZERO, "2⁰", "1"),
            ),
            outcome.trace,
        )
    }

    @Test
    fun `x over x is one, whatever shape x has`() {
        val shapes = listOf(
            "3",
            sqrt2,
            "add(1, $sqrt2)",
            "multiply(3, $sqrt2)",
            "multiply($sqrt2, $sqrt3)",
            "pow(add(1, $sqrt2), 2)",
            "divide($sqrt2, add(1, $sqrt3))",
        )
        for (x in shapes) {
            assertEquals("natural, 1", bench.describe("divide($x, $x)"), "x = $x")
            assertEquals("natural, 1", bench.describe("multiply($x, divide(1, $x))"), "x = $x")
        }
    }

    @Test
    fun `rule 4 cascades until no two bases are alike`() {
        val outcome = bench.run("multiply(multiply($sqrt2, $sqrt3), multiply($sqrt2, $sqrt3))")
        assertEquals("natural, 6", bench.describe(outcome.value))
        assertEquals(
            listOf(
                step(Rule.POW_SAME_BASE, "√2 · √3 · √2 · √3", "2¹ · √3 · √3"),
                step(Rule.POW_ONE, "2¹ · √3 · √3", "2√3 · √3"),
                step(Rule.POW_SAME_BASE, "2√3 · √3", "2 · 3¹"),
                step(Rule.POW_ONE, "2 · 3¹", "6"),
            ),
            outcome.trace,
        )
    }

    @Test
    fun `each step starts where the last one ended, and the last ends on the value`() {
        val sources = listOf(
            "multiply($sqrt2, $sqrt2)",
            "multiply(multiply($sqrt2, $sqrt3), multiply($sqrt2, $sqrt3))",
            "divide($sqrt2, $sqrt2)",
            "pow(multiply(2, $sqrt2), 2)",
            "pow($sqrt2, 2)",
            "multiply(multiply(3, $sqrt2), $sqrt2)",
        )
        for (source in sources) {
            val outcome = bench.run(source)
            assertTrue(outcome.trace.isNotEmpty(), source)
            assertEquals(outcome.combination, outcome.trace.first().before, "first before: $source")
            assertEquals(outcome.value.display(), outcome.trace.last().after, "last after: $source")
            for ((earlier, later) in outcome.trace.zipWithNext()) {
                assertEquals(earlier.after, later.before, "chain: $source")
            }
        }
    }

    @Test
    fun `a rule that changes nothing on screen is not a step`() {
        // divide(1, √2) lowers to Pow(Pow(2, 1/2), -1). Rule 3 really does fire, turning
        // it into Pow(2, -1/2) — and both read `1 / √2`. Nothing to animate.
        val outcome = bench.run("divide(1, $sqrt2)")
        assertEquals("Pow(2, -1/2)", outcome.value.toString())
        assertEquals("1 / √2", outcome.value.display())
        assertEquals("1 / √2", outcome.combination)
        assertTrue(outcome.trace.isEmpty())
    }

    // ------------------------------------------------------------------------ powers

    @Test
    fun `rule 1 - a power of one`() {
        assertEquals(listOf(step(Rule.POW_ONE, "5¹", "5")), bench.run("pow(5, 1)").trace)
        assertEquals(listOf(step(Rule.POW_ONE, "(√2)¹", "√2")), bench.run("pow($sqrt2, 1)").trace)
        assertEquals(bench.value(sqrt2), bench.value("pow($sqrt2, 1)"))
    }

    @Test
    fun `rule 2 - a power of zero, only over a base proven non-zero`() {
        assertEquals(listOf(step(Rule.POW_ZERO, "5⁰", "1")), bench.run("pow(5, 0)").trace)
        assertEquals("natural, 1", bench.describe("pow($sqrt2, 0)"))

        // Proven non-zero by tier 2: √2 - 1 is nowhere near zero.
        assertEquals("natural, 1", bench.describe("pow(subtract($sqrt2, 1), 0)"))

        // 0⁰ has no agreed value. Mqthy does not quietly adopt one.
        assertEquals("undefined(not_in_domain)", bench.describe("pow(0, 0)"))
        assertEquals("undefined(not_in_domain)", bench.describe("pow(subtract($sqrt2, $sqrt2), 0)"))

        // And where the base cannot be told from zero, neither answer is given.
        assertEquals("undefined(sign_unknown)", bench.describe("pow($hiddenZero, 0)"))
    }

    @Test
    fun `rule 3 - a power of a power`() {
        assertEquals(
            listOf(step(Rule.POW_OF_POW, "(√2)²", "2¹"), step(Rule.POW_ONE, "2¹", "2")),
            bench.run("pow($sqrt2, 2)").trace,
        )

        // When what follows is arithmetic, the step ends on the folded value.
        assertEquals(listOf(step(Rule.POW_OF_POW, "(√2)⁴", "4")), bench.run("pow($sqrt2, 4)").trace)

        val twoThirds = bench.run("pow(root(value=2, index=3), 2)")
        assertEquals("Pow(2, 2/3)", twoThirds.value.toString())
        assertEquals(listOf(step(Rule.POW_OF_POW, "(³√2)²", "³√(2²)")), twoThirds.trace)
    }

    @Test
    fun `rule 3 does not fire where it would be false`() {
        // Over the reals, (x^a)^b = x^(ab) is not unconditional. x = √2 - 3 is negative,
        // so √(x²) is |x| = 3 - √2. Merging the exponents would give x itself: the wrong
        // sign, and a wrong answer.
        val negative = "subtract($sqrt2, 3)"
        val outcome = bench.run("root(value=pow($negative, 2), index=2)")

        assertEquals("Pow(Pow(Add(Pow(2, 1/2), -3), 2), 1/2)", outcome.value.toString())
        assertEquals("√((√2 - 3)²)", outcome.value.display())
        assertTrue(outcome.trace.isEmpty())
        assertTrue(bench.algebra.signOf(outcome.value as Real).isPositive)
        assertNotEquals(bench.value(negative), outcome.value)

        // It is 3 - √2, to the last digit: their difference cannot be told from zero,
        // while its difference from the wrong answer plainly can.
        assertFalse(bench.algebra.signOf(bench.real("subtract(root(value=pow($negative, 2), index=2), subtract(3, $sqrt2))")).isDecided)
        assertTrue(bench.algebra.signOf(bench.real("subtract(root(value=pow($negative, 2), index=2), $negative)")).isPositive)
    }

    @Test
    fun `a negative sum that can be turned round is, and then rule 3 is true`() {
        // 1 - √2 is negative too, but its square is the square of √2 - 1, which is
        // positive — and of that, the root can be taken exactly.
        val outcome = bench.run("root(value=pow(subtract(1, $sqrt2), 2), index=2)")
        assertEquals("Pow(Add(Pow(2, 1/2), -1), 2)", bench.value("pow(subtract(1, $sqrt2), 2)").toString())
        assertEquals("real, √2 - 1", bench.describe(outcome.value))
    }

    @Test
    fun `rule 3 fires for an even root once the base is proven non-negative`() {
        // The same expression over x = √2 - 1, which is positive: now it is true.
        val positive = "subtract($sqrt2, 1)"
        val outcome = bench.run("root(value=pow($positive, 2), index=2)")

        assertEquals(bench.value(positive), outcome.value)
        assertEquals(
            listOf(
                step(Rule.POW_OF_POW, "√((√2 - 1)²)", "(√2 - 1)¹"),
                step(Rule.POW_ONE, "(√2 - 1)¹", "√2 - 1"),
            ),
            outcome.trace,
        )
    }

    @Test
    fun `rule 3 is always true for whole and odd outer exponents`() {
        // Odd roots are defined across the whole line, so the cube of a cube root is the
        // number, negative or not.
        val negative = "subtract(1, $sqrt2)"
        assertEquals(bench.value(negative), bench.value("pow(root(value=$negative, index=3), 3)"))
        assertEquals(bench.value(negative), bench.value("root(value=pow($negative, 3), index=3)"))
    }

    @Test
    fun `rule 5 - a root is taken only when it comes out exactly`() {
        assertEquals(listOf(step(Rule.ROOT_EXACT, "√4", "2")), bench.run("root(value=4, index=2)").trace)
        assertEquals(listOf(step(Rule.ROOT_EXACT, "³√8", "2")), bench.run("root(value=8, index=3)").trace)
        assertEquals(listOf(step(Rule.ROOT_EXACT, "√(1/4)", "1/2")), bench.run("root(value=divide(1,4), index=2)").trace)
        assertEquals(listOf(step(Rule.ROOT_EXACT, "√(4³)", "8")), bench.run("pow(4, divide(3,2))").trace)
        assertEquals(listOf(step(Rule.ROOT_EXACT, "1 / √4", "1/2")), bench.run("pow(4, divide(-1,2))").trace)
        assertEquals(listOf(step(Rule.ROOT_EXACT, "√0", "0")), bench.run("root(value=0, index=2)").trace)
        assertEquals("rational, 2/3", bench.describe("root(value=divide(8,27), index=3)"))
        assertEquals("natural, 4", bench.describe("pow(-8, divide(2,3))"))

        // Not exact: it stays a tree, with no step. §6 extracts roots, not factors.
        val eight = bench.run("root(value=8, index=2)")
        assertEquals("Pow(8, 1/2)", eight.value.toString())
        assertEquals("√8", eight.value.display())
        assertTrue(eight.trace.isEmpty())

        assertEquals("Pow(-2, 1/3)", bench.value("root(value=-2, index=3)").toString())
        assertEquals("³√(-2)", bench.real("root(value=-2, index=3)").display())
    }

    @Test
    fun `whole powers of rationals are folded`() {
        assertEquals("natural, 8", bench.describe("pow(2, 3)"))
        assertEquals("rational, 1/8", bench.describe("pow(2, -3)"))
        assertEquals("rational, 4/9", bench.describe("pow(divide(2,3), 2)"))
        assertEquals("rational, 9/4", bench.describe("pow(divide(2,3), -2)"))
        assertEquals("integer, -8", bench.describe("pow(-2, 3)"))
        assertEquals("natural, 4", bench.describe("pow(-2, 2)"))
        assertEquals("1 / 2³", bench.run("pow(2, -3)").combination)
        assertTrue(bench.run("pow(2, -3)").trace.isEmpty())
    }

    @Test
    fun `a whole power of a product is the product of the powers`() {
        // Not a rule: it is flattening. The rules it exposes are still rules.
        val outcome = bench.run("pow(multiply(2, $sqrt2), 2)")
        assertEquals("natural, 8", bench.describe(outcome.value))
        assertEquals(
            listOf(
                step(Rule.POW_OF_POW, "(2√2)²", "4 · 2¹"),
                step(Rule.POW_ONE, "4 · 2¹", "8"),
            ),
            outcome.trace,
        )

        assertEquals("natural, 2", bench.describe("pow(negate($sqrt2), 2)"))
        assertEquals("natural, 6", bench.describe("pow(multiply($sqrt2, $sqrt3), 2)"))
    }

    @Test
    fun `a root spreads over a product only where that is true`() {
        // An odd root always does: odd roots exist across the whole line.
        assertEquals("³√(-2) · ⁶√3", bench.real("root(value=multiply(-2, $sqrt3), index=3)").display())

        // An even root does when every factor is non-negative on its own...
        val split = bench.run("root(value=multiply(2, $sqrt3), index=2)")
        assertEquals("Mul(Pow(2, 1/2), Pow(3, 1/4))", split.value.toString())
        assertEquals(listOf(step(Rule.POW_OF_POW, "√(2√3)", "√2 · ⁴√3")), split.trace)

        // ...and is left whole when one is not. (√2 - 3)(√3 - 5) is positive, so its
        // root exists; each factor is negative, so the roots of the factors do not.
        val whole = bench.run("root(value=multiply(subtract($sqrt2, 3), subtract($sqrt3, 5)), index=2)")
        assertEquals("√((√2 - 3) · (√3 - 5))", whole.value.display())
        assertTrue(bench.algebra.signOf(whole.value as Real).isPositive)
    }

    @Test
    fun `powers and roots undo each other where they should`() {
        val negative = "subtract(1, $sqrt2)"
        val big = "add(2, multiply(2, $sqrt2))"
        assertEquals(bench.value(negative), bench.value("root(value=pow($negative, 3), index=3)"))
        assertEquals(bench.value(negative), bench.value("pow(root(value=$negative, index=3), 3)"))
        assertEquals(bench.value(big), bench.value("root(value=pow($big, 2), index=2)"))
        assertEquals(bench.value(big), bench.value("pow(root(value=$big, index=2), 2)"))
        assertEquals(bench.value(big), bench.value("root(value=pow($big, 3), index=3)"))
    }

    @Test
    fun `canonicalisation is incomplete by design, and never wrong about it`() {
        // √8 and 2√2 are the same number and different trees. That is acceptable.
        val root8 = bench.real("root(value=8, index=2)")
        val twoRoot2 = bench.real("multiply(2, $sqrt2)")
        assertNotEquals(root8, twoRoot2)

        // What is not acceptable is acting on the difference as if it were known. The
        // difference is exactly zero and cannot be shown to be, so dividing by it is
        // sign_unknown — not division_by_zero, and above all not a number.
        assertEquals(
            "undefined(sign_unknown)",
            bench.describe("divide(1, subtract(root(value=8, index=2), multiply(2, $sqrt2)))"),
        )

        // The same thing seen through grouping. Rule 5 extracts a root the moment one is
        // exact, and which root that is depends on which two factors met first.
        val sixth = "root(value=8, index=6)"
        val leftFirst = bench.real("multiply(multiply($sixth, $sixth), root(value=8, index=2))")
        val rightFirst = bench.real("multiply($sixth, multiply($sixth, root(value=8, index=2)))")
        assertEquals("2√8", leftFirst.display())
        assertEquals("4 · ⁶√8", rightFirst.display())
        assertNotEquals(leftFirst, rightFirst)
    }

    // ------------------------------------------------------------- the guards (§4.4.1)

    @Test
    fun `division by zero keeps its name however it arrives`() {
        assertEquals("undefined(division_by_zero)", bench.describe("divide(1, 0)"))
        assertEquals("undefined(division_by_zero)", bench.describe("divide(0, 0)"))
        assertEquals("undefined(division_by_zero)", bench.describe("pow(0, -2)"))
        assertEquals("undefined(division_by_zero)", bench.describe("root(value=0, index=-1)"))
        assertEquals("undefined(division_by_zero)", bench.describe("divide(1, subtract($sqrt2, $sqrt2))"))

        // An index of zero asks for the reciprocal of zero as an exponent.
        assertEquals("undefined(division_by_zero)", bench.describe("root(value=2, index=0)"))
    }

    @Test
    fun `a symbolic base is held to the same guards as a literal one`() {
        // Proven non-zero: fine.
        assertEquals("1 / (√2 - 1)", bench.real("divide(1, subtract($sqrt2, 1))").display())
        // Not provable either way: no reciprocal is handed out.
        assertEquals("undefined(sign_unknown)", bench.describe("divide(1, $hiddenZero)"))
        assertEquals("undefined(sign_unknown)", bench.describe("pow($hiddenZero, -2)"))

        // Knowing a little is not knowing enough. z² is certainly not negative, and that
        // is exactly as far as it goes: it may still be zero, so it may not be divided by.
        assertEquals("undefined(sign_unknown)", bench.describe("divide(1, pow($hiddenZero, 2))"))
        assertEquals("undefined(sign_unknown)", bench.describe("pow(pow($hiddenZero, 2), 0)"))
        // ...while its square root, which needs only "not negative", is fine.
        assertEquals(TypeName.REAL, bench.real("root(value=pow($hiddenZero, 2), index=2)").tightestType)
    }

    @Test
    fun `an even root of a negative is reserved for complex`() {
        assertEquals("undefined(not_representable_yet)", bench.describe("root(value=-4, index=2)"))
        assertEquals("undefined(not_representable_yet)", bench.describe("pow(-4, divide(3,2))"))
        assertEquals("undefined(not_representable_yet)", bench.describe("root(value=-1, index=4)"))
        // A symbolic base, proven negative by tier 2.
        assertEquals("undefined(not_representable_yet)", bench.describe("root(value=subtract(1, $sqrt2), index=2)"))
        // And one whose sign cannot be settled.
        assertEquals("undefined(sign_unknown)", bench.describe("root(value=$hiddenZero, index=2)"))

        // Odd roots are real: only the even case is complex's seat.
        assertEquals("integer, -2", bench.describe("root(value=-8, index=3)"))
        assertEquals("real, ³√(1 - √2)", bench.describe("root(value=subtract(1, $sqrt2), index=3)"))
    }

    @Test
    fun `an exponent has to come out rational`() {
        // 2^√2 is transcendental; one irrational exponent leaves the algebraic numbers.
        assertEquals("undefined(non_rational_exponent)", bench.describe("pow(2, $sqrt2)"))
        assertEquals("undefined(non_rational_exponent)", bench.describe("root(value=2, index=$sqrt2)"))

        // What matters is the value, not how it was written: √4 is 2.
        assertEquals("natural, 9", bench.describe("pow(3, root(value=4, index=2))"))
    }

    @Test
    fun `undefined is absorbing, through every function`() {
        val ghost = "divide(1, 0)"
        val calls = listOf(
            "add(1, $ghost)", "add($ghost, 1)", "subtract(1, $ghost)", "multiply(0, $ghost)",
            "divide($ghost, 2)", "divide(2, $ghost)", "negate($ghost)", "abs($ghost)",
            "pow($ghost, 2)", "pow(2, $ghost)", "root(value=$ghost, index=2)", "root(value=2, index=$ghost)",
        )
        for (call in calls) {
            assertEquals("undefined(division_by_zero)", bench.describe(call), call)
        }

        // The first undefined operand is the one that comes through.
        assertEquals("undefined(division_by_zero)", bench.describe("add(divide(1, 0), pow(0, 0))"))
        assertEquals("undefined(not_in_domain)", bench.describe("add(pow(0, 0), divide(1, 0))"))
    }

    @Test
    fun `an absorbed undefined still points at where it went wrong`() {
        // §5: the world is the error console. The ghost carries its own origin with it.
        val source = "add(1, multiply(2, divide(1, 0)))"
        val ghost = bench.value(source) as Undefined

        val offset = "val it = ".length + source.indexOf("divide")
        assertEquals(offset, ghost.origin.span.offset)
        assertEquals("divide(1, 0)".length, ghost.origin.span.length)
    }

    // -------------------------------------------------------------------- the budget

    @Test
    fun `a power too large to hold is budget_exhausted, and says so at once`() {
        // One step, three billion digits. §5 promises a value, so this has to be one.
        assertEquals("undefined(budget_exhausted)", bench.describe("pow(10, 1000000000)"))
        assertEquals("undefined(budget_exhausted)", bench.describe("pow(2, 2000000)"))
        assertEquals("undefined(budget_exhausted)", bench.describe("pow(2, 100000000000000000000)"))
        assertEquals("undefined(budget_exhausted)", bench.describe("pow($sqrt2, 100000000000000000000)"))

        // Size is what is budgeted, not the exponent: these are tiny however far they go.
        assertEquals("natural, 1", bench.describe("pow(1, 100000000000000000000)"))
        assertEquals("integer, -1", bench.describe("pow(-1, 100000000000000000001)"))
        assertEquals("natural, 1", bench.describe("pow(-1, 100000000000000000000)"))
        assertEquals("natural, 0", bench.describe("pow(0, 100000000000000000000)"))

        // And well inside the budget, a big number is just a number.
        val big = bench.real("pow(2, 1000)")
        assertEquals(TypeName.NATURAL, big.tightestType)
        assertEquals(302, big.display().length)
    }

    @Test
    fun `the magnitude budget also stops numbers that grow one step at a time`() {
        val tight = Workbench(Algebra(Limits(maxMagnitudeBits = 64)))
        assertEquals("natural, 4294967296", tight.describe("pow(2, 32)"))
        assertEquals("undefined(budget_exhausted)", tight.describe("multiply(pow(2, 40), pow(2, 40))"))
        // Each half fits; their sum has a 95-bit denominator.
        assertEquals("rational, 1/205891132094649", tight.describe("divide(1, pow(3, 30))"))
        assertEquals("undefined(budget_exhausted)", tight.describe("add(divide(1, pow(3, 30)), divide(1, pow(5, 20)))"))
        // 3^41 is a 65-bit number: one bit over.
        assertEquals("undefined(budget_exhausted)", tight.describe("pow(3, 41)"))
        assertEquals("natural, 12157665459056928801", tight.describe("pow(3, 40)"))
    }

    // --------------------------------------------------------------------------- abs

    @Test
    fun `abs is decided on the spot and never becomes a node`() {
        assertEquals("natural, 4", bench.describe("abs(-4)"))
        assertEquals("natural, 4", bench.describe("abs(4)"))
        assertEquals("natural, 0", bench.describe("abs(0)"))
        assertEquals("rational, 1/2", bench.describe("abs(divide(-1, 2))"))
        assertEquals("real, √2", bench.describe("abs(negate($sqrt2))"))

        // Negative, proven numerically: the tree is negated, exactly.
        assertEquals("real, √2 - 1", bench.describe("abs(subtract(1, $sqrt2))"))
        assertEquals(bench.value("subtract($sqrt2, 1)"), bench.value("abs(subtract(1, $sqrt2))"))

        assertTrue(bench.run("abs(subtract(1, $sqrt2))").trace.isEmpty())
    }

    @Test
    fun `abs needs only as much as it needs`() {
        // The sign of z is unknown — but z² is non-negative whatever z is, and that is
        // all abs has to know. It is answered structurally, at no cost.
        val square = bench.value("pow($hiddenZero, 2)")
        assertEquals(square, bench.value("abs(pow($hiddenZero, 2))"))
    }

    // --------------------------------------------------- spans and provenance (§7, §8)

    @Test
    fun `a result carries the span of the call that produced it`() {
        val source = "add(1, multiply(3, 4))"
        val value = bench.value(source)
        assertEquals(Provenance.WRITTEN, value.origin.provenance)
        assertEquals("val it = ".length, value.origin.span.offset)
        assertEquals(source.length, value.origin.span.length)
    }

    @Test
    fun `what lowering invents is synthesized, what the programmer wrote is not`() {
        val source = "subtract($sqrt2, 1)"
        val sum = bench.value(source) as Add

        // The radical is the operand, untouched: still written, still at its own span.
        val radical = sum.operands[0]
        assertEquals(Provenance.WRITTEN, radical.origin.provenance)
        assertEquals(sqrt2.length, radical.origin.span.length)

        // The -1 is Mqthy's internal form. The programmer wrote `1` and a subtraction.
        val minusOne = sum.operands[1]
        assertEquals("-1", minusOne.toString())
        assertEquals(Provenance.SYNTHESIZED, minusOne.origin.provenance)
        assertEquals(source.length, minusOne.origin.span.length)
    }

    @Test
    fun `where a node came from is not part of what it is`() {
        // Rule 4 depends on this: the two √2s of the acceptance test sit at different
        // spans, and must still be the same base.
        val first = bench.value("multiply(1, $sqrt2)")
        val second = bench.value("multiply($sqrt2, 1)")
        assertNotEquals(first.origin.span, (bench.value(sqrt2)).origin.span)
        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
        assertEquals(bench.value(sqrt2), first)
    }

    // ------------------------------------------------------ the constructors directly

    @Test
    fun `the smart constructors are n-ary and return a trace`() {
        val algebra = bench.algebra
        val span = Span(1, 0, 0, 0)
        val two = algebra.literal(Rational.of(2), span)
        val root2 = algebra.pow(two, Rational.of(1, 2), span).value as Real

        val product = algebra.mul(listOf(root2, root2, root2), span)
        assertEquals("Mul(2, Pow(2, 1/2))", product.value.toString())
        assertEquals(listOf(Rule.POW_SAME_BASE, Rule.POW_ONE), product.trace.map { it.rule }.take(2))

        val sum = algebra.add(listOf(root2, two, root2, two), span)
        assertEquals("Add(Mul(2, Pow(2, 1/2)), 4)", sum.value.toString())
        assertEquals("√2 + 2 + √2 + 2", sum.combination)
        assertTrue(sum.trace.isEmpty())

        assertEquals("natural, 0", bench.describe(algebra.add(emptyList(), span).value))
        assertEquals("natural, 1", bench.describe(algebra.mul(emptyList(), span).value))
    }
}
