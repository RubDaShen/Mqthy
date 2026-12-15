package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.DynamicTest.dynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrows

/**
 * README §13 — the golden tests, and build order step 7: **all green before any
 * rendering code is written.**
 *
 * Every input below is the README's, character for character, run through the whole
 * pipeline from source text. Every expectation is the README's too, with two exceptions
 * that are marked where they occur (rows 31 and 32), because there the table and the
 * rules of §8 do not quite say the same thing.
 */
class GoldenTest {

    private class Row(val number: Int, val source: String, val expected: String)

    private val nestedZero = "root(value=3+2*root(value=2,index=2), index=2) - (1+root(value=2,index=2))"

    private val table = listOf(
        Row(1, "val a: natural = 3;", "natural, 3"),
        Row(2, "val b: integer = -4;", "integer, -4"),
        Row(3, "val c: rational = 0.5;", "rational, 1/2"),
        Row(4, "val d: real = root(value=2, index=2);", "real, √2"),
        Row(5, "val e = multiply(root(value=2,index=2), root(value=2,index=2));", "natural, 2"),
        Row(6, "val f = add(1, multiply(3, 4));", "natural, 13"),
        Row(7, "val g = 1 + 3 * 4;", "natural, 13"),
        Row(8, "val h = divide(1, 0);", "undefined(division_by_zero)"),
        Row(9, "val i = add(1, divide(1, 0));", "undefined(division_by_zero)"),
        Row(10, "val j = multiply(0, divide(1, 0));", "undefined(division_by_zero)"),
        Row(11, "val k: natural = subtract(3, 5);", "undefined(narrowing)"),
        Row(12, "val l = subtract(3, 5);", "integer, -2"),
        Row(13, "val m: integer = 3;", "integer, 3"),
        Row(14, "val n = root(value=4, index=2);", "natural, 2"),
        Row(15, "val o = pow(2, 3);", "natural, 8"),
        Row(16, "val p = root(value=2, index=divide(1,3));", "natural, 8"),
        Row(17, "val q = divide(1, 3);", "rational, 1/3"),
        Row(18, "val r = add(divide(1,2), divide(1,2));", "natural, 1"),
        Row(19, "val s = root(value=-4, index=2);", "undefined(not_representable_yet)"),
        Row(20, "val t = abs(subtract(3, 5));", "natural, 2"),
        Row(21, "val u = add(add(1,2), 3);", "natural, 6"),
        // Row 22 is a compile error and has a test of its own below.
        Row(23, "val w = pow(0, 0);", "undefined(not_in_domain)"),
        Row(24, "val x = pow(0, -2);", "undefined(division_by_zero)"),
        Row(25, "val y = abs(subtract(root(value=2,index=2), 1));", "real, √2 - 1"),
        Row(26, "val z = subtract(10, 4);", "natural, 6"),
        Row(27, "val aa = abs($nestedZero);", "undefined(sign_unknown)"),
        Row(28, "val ab = divide(1, $nestedZero);", "undefined(sign_unknown)"),
        Row(29, "val ac = pow(2, root(value=2, index=2));", "undefined(non_rational_exponent)"),
        Row(30, "val ad = root(value=-8, index=3);", "integer, -2"),
    )

    /** The type the name goes by, then the canonical display — the table's two columns. */
    private fun result(source: String): String {
        val named = evaluate(source).names.last()
        return when (named.value) {
            is Undefined -> named.type.sourceName
            is Real -> named.type.sourceName + ", " + named.value.display()
        }
    }

    private fun kinds(events: List<Event>): List<String> = events.map {
        when (it) {
            is Event.Begin -> "BEGIN"
            is Event.End -> "END"
            is Event.Spawn -> "SPAWN"
            is Event.Absorb -> "ABSORB"
            is Event.Simplify -> "SIMPLIFY"
            is Event.Bind -> "BIND"
            is Event.Undefined -> "UNDEFINED"
        }
    }

    @TestFactory
    fun `rows 1 to 30`(): List<DynamicTest> = table.map { row ->
        dynamicTest("row ${row.number}: ${row.source}") {
            assertEquals(row.expected, result(row.source))
        }
    }

    @Test
    fun `row 7 - desugar equivalence with row 6`() {
        val written = evaluate("val g = 1 + 3 * 4;")
        val called = evaluate("val f = add(1, multiply(3, 4));")
        assertEquals(called["f"].value, written["g"].value)
        assertEquals(kinds(called.events), kinds(written.events))
    }

    @Test
    fun `row 21 - the same canonical form however it is nested`() {
        assertEquals(
            evaluate("val u = add(1, add(2,3));")["u"].value,
            evaluate("val u = add(add(1,2), 3);")["u"].value,
        )
    }

    @Test
    fun `row 22 - a compile error, not undefined`() {
        assertThrows<MqthyCompileError> { evaluate("val v: natural = add(1,;") }
    }

    @Test
    fun `row 25 - the tree is returned untouched`() {
        assertEquals(
            evaluate("val y = subtract(root(value=2,index=2), 1);")["y"].value,
            evaluate("val y = abs(subtract(root(value=2,index=2), 1));")["y"].value,
        )
    }

    @Test
    fun `row 26 - one ABSORB, and its op is subtract`() {
        val absorbs = evaluate("val z = subtract(10, 4);").events.filterIsInstance<Event.Absorb>()
        assertEquals(listOf(Func.SUBTRACT), absorbs.map { it.op })
    }

    @Test
    fun `row 31 - the event stream of row 5`() {
        val evaluation = evaluate("val e = multiply(root(value=2,index=2), root(value=2,index=2));")
        val beats = evaluation.beats

        // The README lists SPAWN, SPAWN, ABSORB, SIMPLIFY, SIMPLIFY, BIND — as if each √2
        // stepped in ready-made. But §8 has the evaluator walk the surface AST, and
        // `root(value=2, index=2)` is a call: its two literals spawn and are absorbed into
        // √2, exactly as `multiply(3, 4)` does in §8.2's own sample. So each √2 arrives
        // in three beats rather than one, and the stream is this:
        assertEquals(
            listOf(
                "SPAWN", "SPAWN", "ABSORB",
                "SPAWN", "SPAWN", "ABSORB",
                "ABSORB", "SIMPLIFY", "SIMPLIFY", "BIND",
            ),
            kinds(beats),
        )

        // From there on it is the README's sequence exactly. The two √2s are the results
        // of the two root calls, and they are what the multiply absorbs —
        val roots = beats.filterIsInstance<Event.Absorb>().take(2)
        val absorb = beats.filterIsInstance<Event.Absorb>().last()
        assertEquals(listOf("√2", "√2"), roots.map { it.display })
        assertEquals(roots.map { it.resultId }, absorb.operandIds)

        // — ABSORB(display "√2 · √2", type real) —
        assertEquals("√2 · √2", absorb.display)
        assertEquals("real", absorb.type.sourceName)

        // — SIMPLIFY(pow_same_base), SIMPLIFY(pow_one, type natural), on ruleId, never caption —
        val simplifies = beats.filterIsInstance<Event.Simplify>()
        assertEquals(listOf("pow_same_base", "pow_one"), simplifies.map { it.rule.id })
        assertEquals("natural", simplifies.last().type.sourceName)

        // — and BIND, with nothing in between.
        assertEquals(listOf("ABSORB", "SIMPLIFY", "SIMPLIFY", "BIND"), kinds(beats.takeLast(4)))
        assertTrue(beats.last() is Event.Bind)
    }

    @Test
    fun `row 32 - the event stream of row 26`() {
        val events = evaluate("val z = subtract(10, 4);").events

        // Exactly one ABSORB, op "subtract"...
        val absorb = events.filterIsInstance<Event.Absorb>().single()
        assertEquals("subtract", absorb.op.surfaceName)

        // ...its loweredForm carrying the scaffolding. The README writes this string with
        // U+2212 MINUS SIGN; rows 2, 12 and 25 of the same table write their minus as the
        // ASCII hyphen. Mqthy uses one minus everywhere, and it is the ASCII one.
        assertEquals("10 + (-1 · 4)", absorb.loweredForm)

        // ...and zero SIMPLIFY events: folding is not a rewrite.
        assertTrue(events.none { it is Event.Simplify })
    }

    @Test
    fun `the table is complete`() {
        // 30 value rows minus the compile error, which has its own test, as do the two
        // event-stream rows. Nothing in §13 is left unrun.
        assertEquals((1..30).filter { it != 22 }, table.map { it.number })
    }
}
