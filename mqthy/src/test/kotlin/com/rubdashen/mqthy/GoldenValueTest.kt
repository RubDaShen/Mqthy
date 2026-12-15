package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertAll

/**
 * README §13 — the golden table, as far as values alone can take it.
 *
 * Each row is the README's own input, run from source text, against the README's own
 * expectation. What is missing is what the value layer cannot know: declared types (rows
 * 11 and 13, step 5), the syntax error (row 22, already held by the parser's tests), and
 * the event streams (rows 31 and 32, step 6) — though the *traces* those two rows are
 * built from are asserted here.
 */
class GoldenValueTest {

    private val bench = Workbench()

    private val nestedZero =
        "root(value=3+2*root(value=2,index=2), index=2) - (1+root(value=2,index=2))"

    @Test
    fun `every row the value layer can decide`() {
        val rows = listOf(
            Triple(1, "3", "natural, 3"),
            Triple(2, "-4", "integer, -4"),
            Triple(3, "0.5", "rational, 1/2"),
            Triple(4, "root(value=2, index=2)", "real, √2"),
            Triple(5, "multiply(root(value=2,index=2), root(value=2,index=2))", "natural, 2"),
            Triple(6, "add(1, multiply(3, 4))", "natural, 13"),
            Triple(7, "1 + 3 * 4", "natural, 13"),
            Triple(8, "divide(1, 0)", "undefined(division_by_zero)"),
            Triple(9, "add(1, divide(1, 0))", "undefined(division_by_zero)"),
            Triple(10, "multiply(0, divide(1, 0))", "undefined(division_by_zero)"),
            Triple(12, "subtract(3, 5)", "integer, -2"),
            Triple(14, "root(value=4, index=2)", "natural, 2"),
            Triple(15, "pow(2, 3)", "natural, 8"),
            Triple(16, "root(value=2, index=divide(1,3))", "natural, 8"),
            Triple(17, "divide(1, 3)", "rational, 1/3"),
            Triple(18, "add(divide(1,2), divide(1,2))", "natural, 1"),
            Triple(19, "root(value=-4, index=2)", "undefined(not_representable_yet)"),
            Triple(20, "abs(subtract(3, 5))", "natural, 2"),
            Triple(21, "add(add(1,2), 3)", "natural, 6"),
            Triple(23, "pow(0, 0)", "undefined(not_in_domain)"),
            Triple(24, "pow(0, -2)", "undefined(division_by_zero)"),
            Triple(25, "abs(subtract(root(value=2,index=2), 1))", "real, √2 - 1"),
            Triple(26, "subtract(10, 4)", "natural, 6"),
            Triple(27, "abs($nestedZero)", "undefined(sign_unknown)"),
            Triple(28, "divide(1, $nestedZero)", "undefined(sign_unknown)"),
            Triple(29, "pow(2, root(value=2, index=2))", "undefined(non_rational_exponent)"),
            Triple(30, "root(value=-8, index=3)", "integer, -2"),
        )

        assertAll(
            rows.map { (row, source, expected) ->
                { assertEquals(expected, bench.describe(source), "row $row: $source") }
            },
        )
    }

    @Test
    fun `row 5 - the acceptance test, and the trace row 31 is built from`() {
        // §12: watch √2 · √2 become 2. The becoming is the trace.
        val outcome = bench.run("multiply(root(value=2,index=2), root(value=2,index=2))")

        assertEquals("natural, 2", bench.describe(outcome.value))
        assertEquals("√2 · √2", outcome.combination)
        assertEquals(
            listOf(
                RewriteStep(Rule.POW_SAME_BASE, "√2 · √2", "2¹"),
                RewriteStep(Rule.POW_ONE, "2¹", "2"),
            ),
            outcome.trace,
        )
        // §8.1's ids, which are what row 31 asserts on.
        assertEquals(listOf("pow_same_base", "pow_one"), outcome.trace.map { it.rule.id })
        // And §8.1's caption, word for word.
        assertEquals("√2 · √2 → 2¹  (same base, add exponents)", outcome.trace.first().caption)
    }

    @Test
    fun `row 7 - an operator and its function are the same value`() {
        assertEquals(bench.value("add(1, multiply(3, 4))"), bench.value("1 + 3 * 4"))
    }

    @Test
    fun `row 10 - undefined is absorbing, and zero does not rescue it`() {
        val outcome = bench.run("multiply(0, divide(1, 0))")
        assertEquals("undefined(division_by_zero)", outcome.value.toString())
        assertTrue(outcome.trace.isEmpty())
    }

    @Test
    fun `row 14 - an exact root is rule 5, and so a genuine rewrite`() {
        // §3: because rule 5 fires, this narrowing gets a transform animation.
        val outcome = bench.run("root(value=4, index=2)")
        assertEquals(listOf(RewriteStep(Rule.ROOT_EXACT, "√4", "2")), outcome.trace)
        assertEquals("√4", outcome.combination)
    }

    @Test
    fun `rows 15 and 16 - a whole power is arithmetic, not a rewrite`() {
        // The one question the README left open; see Rule. Folding, so no step.
        val direct = bench.run("pow(2, 3)")
        assertTrue(direct.trace.isEmpty())
        assertEquals("2³", direct.combination)

        // root subsumes pow: an index of 1/3 is an exponent of 3.
        val viaRoot = bench.run("root(value=2, index=divide(1,3))")
        assertTrue(viaRoot.trace.isEmpty())
        assertEquals(direct.value, viaRoot.value)
    }

    @Test
    fun `row 18 - narrowing with no rule firing has no step`() {
        // §3: 1/2 + 1/2 was always going to be 1. There is nothing to morph.
        val outcome = bench.run("add(divide(1,2), divide(1,2))")
        assertTrue(outcome.trace.isEmpty())
        assertEquals("1/2 + 1/2", outcome.combination)
    }

    @Test
    fun `row 21 - nesting does not change the canonical form`() {
        assertEquals(bench.value("add(add(1,2), 3)"), bench.value("add(1, add(2,3))"))

        // The same holds when there is something for flattening to actually do.
        val left = bench.value("add(add(root(value=2,index=2), root(value=3,index=2)), 1)")
        val right = bench.value("add(root(value=2,index=2), add(root(value=3,index=2), 1))")
        assertEquals(left, right)
        assertEquals("Add(Pow(2, 1/2), Pow(3, 1/2), 1)", left.toString())
    }

    @Test
    fun `row 25 - the sign is proven numerically and the tree comes back untouched`() {
        val inner = bench.value("subtract(root(value=2,index=2), 1)")
        val outcome = bench.run("abs(subtract(root(value=2,index=2), 1))")

        assertEquals(inner, outcome.value)
        assertEquals("Add(Pow(2, 1/2), -1)", outcome.value.toString())
        assertEquals("|√2 - 1|", outcome.combination)
        assertTrue(outcome.trace.isEmpty())
    }

    @Test
    fun `row 26 - subtraction is one fold, and the trace row 32 is built from`() {
        val outcome = bench.run("subtract(10, 4)")

        assertEquals("natural, 6", bench.describe(outcome.value))
        // Folding is not a rewrite: zero steps.
        assertTrue(outcome.trace.isEmpty())
        assertEquals("10 - 4", outcome.combination)
        // The lowered -1 lives in the subtitle, never on stage.
        assertEquals("10 + (-1 · 4)", outcome.loweredForm)
    }

    @Test
    fun `rows 27 and 28 - an unprovable zero is sign_unknown, never a guess`() {
        // The value is exactly 0, but §6 does not denest, so it never canonicalises.
        val zero = bench.real(nestedZero)
        assertEquals("√(2√2 + 3) - √2 - 1", zero.display())

        // 27: abs cannot pick a side.
        assertEquals("undefined(sign_unknown)", bench.describe("abs($nestedZero)"))
        // 28: and division must not hand back a reciprocal of zero as if it were a number.
        assertEquals("undefined(sign_unknown)", bench.describe("divide(1, $nestedZero)"))
    }

    @Test
    fun `row 30 - an odd root of a negative is real`() {
        val outcome = bench.run("root(value=-8, index=3)")
        assertEquals(listOf(RewriteStep(Rule.ROOT_EXACT, "³√(-8)", "-2")), outcome.trace)
    }

    @Test
    fun `lowering adds a subtitle only where it adds scaffolding`() {
        assertNull(bench.run("add(1, 2)").loweredForm)
        assertNull(bench.run("multiply(3, 4)").loweredForm)
        assertNull(bench.run("pow(2, 3)").loweredForm)
        assertNull(bench.run("abs(3)").loweredForm)

        assertEquals("1 + (-1 · 2)", bench.run("subtract(1, 2)").loweredForm)
        assertEquals("1 · 3⁻¹", bench.run("divide(1, 3)").loweredForm)
        assertEquals("-1 · 4", bench.run("negate(4)").loweredForm)
        assertEquals("2^(1/2)", bench.run("root(value=2, index=2)").loweredForm)
    }
}
