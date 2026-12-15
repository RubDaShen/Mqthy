package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** README §3 — declared against computed: a filter, not a constraint. */
class TypeCheckerTest {

    private val bench = Workbench()

    private val sqrt2 = "root(value=2,index=2)"
    private val sqrt3 = "root(value=3,index=2)"

    /** Exactly 1 — and, because §6 does not denest, unable to show it. */
    private val hiddenOne = "root(value=3+2*$sqrt2, index=2) - $sqrt2"

    private fun declared(source: String): String = bench.describe(bench.declare(source))

    // ----------------------------------------------------- the golden rows with types

    @Test
    fun `golden rows 1 to 4 - a value that is what it says it is`() {
        assertEquals("natural, 3", declared("val a: natural = 3;"))
        assertEquals("integer, -4", declared("val b: integer = -4;"))
        assertEquals("rational, 1/2", declared("val c: rational = 0.5;"))
        assertEquals("real, √2", declared("val d: real = root(value=2, index=2);"))
    }

    @Test
    fun `golden row 11 - narrowing is a value, not an error`() {
        val k = bench.declare("val k: natural = subtract(3, 5);")

        assertEquals("undefined(narrowing)", bench.describe(k))
        assertEquals(UndefinedReason.NARROWING, (k.value as Undefined).reason)
        assertEquals(TypeName.NATURAL, k.declaredType)
        assertEquals(ComputedType.Undefined(UndefinedReason.NARROWING), k.computedType)
        assertEquals("k: undefined(narrowing) = undefined", k.toString())
    }

    @Test
    fun `golden row 12 - with no annotation the type is the computed type`() {
        val l = bench.declare("val l = subtract(3, 5);")
        assertEquals("integer, -2", bench.describe(l))
        assertNull(l.declaredType)
        assertEquals(l.computedType, l.type)
    }

    @Test
    fun `golden row 13 - widening`() {
        val m = bench.declare("val m: integer = 3;")

        // The name goes by its annotation...
        assertEquals("integer, 3", bench.describe(m))
        assertEquals(ComputedType.Numeric(TypeName.INTEGER), m.type)
        assertEquals(TypeName.INTEGER, m.declaredType)
        // ...and the value is still exactly what it was.
        assertEquals(ComputedType.Numeric(TypeName.NATURAL), m.computedType)
        assertEquals(bench.value("3"), m.value)
        assertEquals("m: integer = 3", m.toString())
    }

    // ------------------------------------------------------- widening and narrowing

    @Test
    fun `widening is implicit and always safe`() {
        val fits = listOf(
            "3" to listOf("natural", "integer", "rational", "real"),
            "-4" to listOf("integer", "rational", "real"),
            "0.5" to listOf("rational", "real"),
            sqrt2 to listOf("real"),
        )
        for ((expression, types) in fits) {
            val plain = bench.value(expression)
            for (type in types) {
                val binding = bench.declare("val x: $type = $expression;")
                assertEquals(type, binding.type.sourceName, "$expression as $type")
                // The same value comes out, not a widened copy of it.
                assertEquals(plain, binding.value, "$expression as $type")
            }
        }
    }

    @Test
    fun `an exact value that does not fit is a narrowing`() {
        val misfits = listOf(
            "-4" to listOf("natural"),
            "0.5" to listOf("natural", "integer"),
            "divide(-1, 2)" to listOf("natural", "integer"),
            "divide(7, 3)" to listOf("natural", "integer"),
        )
        for ((expression, types) in misfits) {
            for (type in types) {
                assertEquals("undefined(narrowing)", declared("val x: $type = $expression;"), "$expression as $type")
            }
        }
    }

    @Test
    fun `narrowing never takes an absolute value or rounds`() {
        // §4.6 rejects exactly this. -2 does not become 2, and 7/3 does not become 2.
        assertEquals("undefined(narrowing)", declared("val a: natural = subtract(3, 5);"))
        assertEquals("undefined(narrowing)", declared("val a: integer = divide(7, 3);"))
        // The behaviour is there as an ordinary function, for whoever asks for it.
        assertEquals("natural, 2", declared("val a: natural = abs(subtract(3, 5));"))
    }

    @Test
    fun `a declared type is a filter, not a constraint`() {
        // It is applied once, where the name is declared, and does not travel with the
        // value. 3 is a natural whatever it was called on the way here.
        val bindings = bench.program(
            """
            val m: integer = 3;
            val n: natural = m;
            val x: real = 4;
            val y: natural = add(x, m);
            """.trimIndent(),
        )
        assertEquals(listOf("integer, 3", "natural, 3", "real, 4", "natural, 7"), bindings.map(bench::describe))
        assertSame(bindings[0].value, bindings[1].value)
    }

    @Test
    fun `naming an intermediate never changes the answer`() {
        // §4.6's own example, under the rule the README chose instead: both routes are
        // undefined, where the rejected design would have given 3 and 1.
        val bindings = bench.program(
            """
            val t: natural = subtract(3, 5);
            val u: natural = add(t, 1);
            val v: natural = add(subtract(3, 5), 1);
            """.trimIndent(),
        )
        assertEquals(
            listOf("undefined(narrowing)", "undefined(narrowing)", "undefined(narrowing)"),
            bindings.map(bench::describe),
        )

        // And where nothing is narrowed, a name is only a name.
        val named = bench.program("val t = subtract(3, 5);\nval u: natural = add(t, 6);")
        assertEquals("natural, 4", bench.describe(named.last()))
        assertEquals("natural, 4", declared("val u: natural = add(subtract(3, 5), 6);"))
    }

    // --------------------------------------------------------------------- undefined

    @Test
    fun `an undefined value keeps its own reason through any annotation`() {
        // An annotation cannot rescue it, and does not get to rename what went wrong.
        for (type in listOf("natural", "integer", "rational", "real")) {
            assertEquals("undefined(division_by_zero)", declared("val h: $type = divide(1, 0);"), type)
            assertEquals("undefined(not_in_domain)", declared("val w: $type = pow(0, 0);"), type)
        }
        assertEquals("undefined(division_by_zero)", declared("val h = divide(1, 0);"))
    }

    @Test
    fun `an undefined points at where it went wrong`() {
        // A narrowing went wrong at the annotation.
        val narrowed = "val k: natural = subtract(3, 5);"
        val k = bench.declare(narrowed).value as Undefined
        assertEquals("natural", narrowed.substring(k.origin.span.offset, k.origin.span.endOffset))

        // A division by zero went wrong at the division, however it was then declared.
        val divided = "val h: natural = add(1, divide(1, 0));"
        val h = bench.declare(divided).value as Undefined
        assertEquals("divide(1, 0)", divided.substring(h.origin.span.offset, h.origin.span.endOffset))
    }

    // ------------------------------------------------------------------------- trees

    @Test
    fun `a tree that is provably irrational is a narrowing`() {
        val irrational = listOf(
            sqrt2,
            "multiply(2, $sqrt2)",
            "subtract($sqrt2, 1)",
            "add(divide($sqrt2, 2), divide(1, 3))",
            "divide(1, subtract($sqrt2, 1))",
            "root(value=-2, index=3)",
            "pow(2, divide(-2, 3))",
        )
        for (expression in irrational) {
            for (type in listOf("natural", "integer", "rational")) {
                assertEquals("undefined(narrowing)", declared("val x: $type = $expression;"), "$expression as $type")
            }
            assertEquals(TypeName.REAL.sourceName, bench.declare("val x: real = $expression;").type.sourceName)
        }
    }

    @Test
    fun `a tree pinned between two whole numbers is not whole`() {
        // √2 + √3 is about 3.146. Whether it is rational is beyond v0.1 to show, but it
        // plainly is not an integer: tier 2 puts it strictly between 3 and 4.
        val sum = "add($sqrt2, $sqrt3)"
        assertEquals("undefined(narrowing)", declared("val s: integer = $sum;"))
        assertEquals("undefined(narrowing)", declared("val s: natural = $sum;"))
        assertEquals("undefined(type_unknown)", declared("val s: rational = $sum;"))
        assertEquals("real, √2 + √3", declared("val s: real = $sum;"))
    }

    @Test
    fun `a tree that cannot be told from a whole number is type_unknown`() {
        // √(3 + 2√2) - √2 is exactly 1. Five rules never show it, so its computed type
        // is real — and "does it fit natural?" has no honest answer but this one.
        assertEquals("real, √(2√2 + 3) - √2", bench.describe(hiddenOne))
        for (type in listOf("natural", "integer", "rational")) {
            assertEquals("undefined(type_unknown)", declared("val x: $type = $hiddenOne;"), type)
        }
        assertEquals("real, √(2√2 + 3) - √2", declared("val x: real = $hiddenOne;"))
        assertEquals("real, √(2√2 + 3) - √2", declared("val x = $hiddenOne;"))

        // The same for √2 · √8, which is 4 and does not look it.
        val four = "multiply($sqrt2, root(value=8, index=2))"
        assertEquals("undefined(type_unknown)", declared("val x: natural = $four;"))
        assertEquals("undefined(type_unknown)", declared("val x: rational = $four;"))
    }

    @Test
    fun `a negative that cannot be told from a whole number is still not a natural`() {
        // -(√(3 + 2√2) - √2) is exactly -1. Whether it is an integer cannot be shown —
        // but it is certainly below zero, and that settles natural.
        val minusOne = "negate($hiddenOne)"
        assertEquals("undefined(narrowing)", declared("val x: natural = $minusOne;"))
        assertEquals("undefined(type_unknown)", declared("val x: integer = $minusOne;"))
        assertEquals("undefined(type_unknown)", declared("val x: rational = $minusOne;"))
    }

    @Test
    fun `a near miss is settled by more precision, and capped by the budget`() {
        // √(10⁴⁰ + 1) + √(10⁴⁰ + 3) misses 2·10²⁰ by about 2·10⁻²⁰: too close for 64
        // bits to separate, and plain at 128.
        val near = "add(root(value=add(pow(10, 40), 1), index=2), root(value=add(pow(10, 40), 3), index=2))"
        assertEquals("undefined(narrowing)", declared("val x: integer = $near;"))

        val shortSighted = Workbench(Algebra(Limits(startPrecisionBits = 64, maxPrecisionBits = 64)))
        assertEquals(
            "undefined(type_unknown)",
            shortSighted.describe(shortSighted.declare("val x: integer = $near;")),
        )
    }

    @Test
    fun `what can be proven irrational, and what cannot`() {
        fun proven(expression: String) = provenIrrational(bench.real(expression))

        assertTrue(proven(sqrt2))
        assertTrue(proven("root(value=2, index=3)"))
        assertTrue(proven("multiply(-3, $sqrt2)"))
        assertTrue(proven("add(5, multiply(2, $sqrt2))"))
        assertTrue(proven("divide(1, $sqrt2)"))
        assertTrue(proven("divide(3, subtract($sqrt2, 1))"))

        // A rational is not irrational.
        assertFalse(proven("3"))
        assertFalse(proven("divide(1, 3)"))

        // Two radicals can cancel in ways one cannot, so nothing is claimed about them —
        // which is right for √2 · √8 = 4, and merely cautious for the rest.
        assertFalse(proven("multiply($sqrt2, root(value=8, index=2))"))
        assertFalse(proven("add($sqrt2, $sqrt3)"))
        assertFalse(proven("multiply($sqrt2, $sqrt3)"))
        assertFalse(proven("root(value=add(3, multiply(2, $sqrt2)), index=2)"))
        assertFalse(proven("pow(add(1, $sqrt2), 2)"))
        assertFalse(proven(hiddenOne))
    }

    // ------------------------------------------------------------------------- names

    @Test
    fun `a program whose names are in order passes unchanged`() {
        val program = parse("val a = 2;\nval b: integer = add(a, 1);\nval r = root(value=b, index=a);")
        assertSame(program, TypeChecker().check(program))

        val bindings = bench.program("val a = 2;\nval b: integer = add(a, 1);\nval r = root(value=b, index=a);")
        assertEquals(listOf("natural, 2", "integer, 3", "real, √3"), bindings.map(bench::describe))
    }

    @Test
    fun `a name that was never declared is a compile error`() {
        val source = "val a = add(b, 1);"
        val error = assertThrows<MqthyCompileError> { bench.program(source) }
        assertEquals("'b' is not declared", error.message)
        assertEquals("b", source.substring(error.span.offset, error.span.endOffset))
    }

    @Test
    fun `a name used before its declaration is a compile error that says where it is`() {
        val source = "val a = add(b, 1);\nval b = 2;"
        val error = assertThrows<MqthyCompileError> { bench.program(source) }
        assertEquals("'b' is used before its declaration on line 2", error.message)
        assertEquals(1, error.span.line)
    }

    @Test
    fun `a name cannot be used in its own declaration`() {
        val error = assertThrows<MqthyCompileError> { bench.program("val a = add(a, 1);") }
        assertEquals("'a' cannot be used in its own declaration", error.message)
    }

    @Test
    fun `a name is declared once`() {
        // A second `val a` would be rebinding under another name, and §11 defers that.
        val source = "val a = 1;\nvar a = 2;"
        val error = assertThrows<MqthyCompileError> { bench.program(source) }
        assertTrue(error.message.contains("'a' is already declared on line 1"), error.message)
        assertEquals(2, error.span.line)
        assertEquals("a", source.substring(error.span.offset, error.span.endOffset))

        // `val` and `var` are the same thing in v0.1, so they collide with each other too.
        assertThrows<MqthyCompileError> { bench.program("var a = 1;\nvar a = 2;") }
    }

    @Test
    fun `names are checked before anything is evaluated`() {
        // The mistake is on line 3; lines 1 and 2 are fine and still do not run.
        val error = assertThrows<MqthyCompileError> {
            bench.program("val a = 1;\nval b = 2;\nval c = add(a, missing);")
        }
        assertEquals(3, error.span.line)
    }

    @Test
    fun `a name is found wherever in an expression it sits`() {
        assertThrows<MqthyCompileError> { bench.program("val a = root(value=2, index=add(1, multiply(2, x)));") }
        assertThrows<MqthyCompileError> { bench.program("val a = -x;") }
        assertThrows<MqthyCompileError> { bench.program("val a = (1 + 2) * x;") }
    }

    @Test
    fun `a type name is only a type after a colon`() {
        // §14 does not reserve them, so `natural` is a perfectly good name for a value.
        val bindings = bench.program("val natural: natural = 3;\nval x: integer = add(natural, 1);")
        assertEquals(listOf("natural, 3", "integer, 4"), bindings.map(bench::describe))
    }
}
