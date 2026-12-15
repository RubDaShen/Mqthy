package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** README §9.6 — display is the full inverse of lowering, and decides its own brackets. */
class NotationTest {

    private val bench = Workbench()

    private val sqrt2 = "root(value=2,index=2)"
    private val sqrt3 = "root(value=3,index=2)"

    private fun display(expression: String): String = bench.value(expression).display()

    private fun whole(value: Long): Notation = numeral(Rational.of(value))

    @Test
    fun `the raising table`() {
        // Each row of §9.6, canonical form on the left of its comment.
        assertEquals("√3 - √2", display("subtract($sqrt3, $sqrt2)")) // Add(a, Mul(-1, b))
        assertEquals("-√2", display("negate($sqrt2)")) // Mul(-1, a)
        assertEquals("√2 / √3", display("divide($sqrt2, $sqrt3)")) // Mul(a, Pow(b, -1))
        assertEquals("1 / (√2 + 1)", display("divide(1, add(1, $sqrt2))")) // Pow(x, -1)
        assertEquals("√2", display(sqrt2)) // Pow(x, 1/2)
        assertEquals("³√2", display("root(value=2, index=3)")) // Pow(x, 1/n)
        assertEquals("¹⁰√2", display("root(value=2, index=10)"))
        assertEquals("1 / ³√(2²)", display("pow(2, divide(-2, 3))")) // Pow(x, -p/q)
        assertEquals("(√2 + 1)²", display("pow(add(1, $sqrt2), 2)")) // Pow(x, 2)
        assertEquals("3/4", display("divide(3, 4)")) // Rational(3, 4)
        assertEquals("undefined", display("divide(1, 0)")) // the reason is for the bubble
    }

    @Test
    fun `the canonical tree is not changed by being displayed`() {
        // Raising is a rendering pass. `√2 - 1` on screen is still Add(Pow(2, 1/2), -1).
        val value = bench.value("subtract($sqrt2, 1)")
        val before = value.toString()
        assertEquals("√2 - 1", value.display())
        assertEquals(before, value.toString())
        assertEquals("Add(Pow(2, 1/2), -1)", before)
    }

    @Test
    fun `brackets go exactly where the meaning needs them`() {
        assertEquals("√(√2 + 1)", display("root(value=add(1, $sqrt2), index=2)"))
        assertEquals("√(1/2)", display("root(value=divide(1, 2), index=2)"))
        assertEquals("³√(2²)", display("pow(root(value=2, index=3), 2)"))
        assertEquals("³√(1 - √2)", display("root(value=subtract(1, $sqrt2), index=3)"))
        assertEquals("1 / (√2 · √3)", display("divide(1, multiply($sqrt2, $sqrt3))"))
        assertEquals("1 / (√2 + 1)²", display("pow(add(1, $sqrt2), -2)"))
        assertEquals("(√2 + 1) / (√3 + 1)", display("divide(add(1, $sqrt2), add(1, $sqrt3))"))
        assertEquals("√2 · (√2 + 1)", display("multiply($sqrt2, add(1, $sqrt2))"))

        // No bracket where none is needed.
        assertEquals("⁴√2", display("root(value=$sqrt2, index=2)"))
        assertEquals("√2 · √3", display("multiply($sqrt2, $sqrt3)"))
    }

    @Test
    fun `coefficients`() {
        assertEquals("2√2", display("multiply(2, $sqrt2)"))
        assertEquals("-2√2", display("multiply(-2, $sqrt2)"))
        assertEquals("√2 / 2", display("divide($sqrt2, 2)"))
        assertEquals("2√2 / 3", display("multiply(divide(2, 3), $sqrt2)"))
        assertEquals("-√2 / 2", display("divide($sqrt2, -2)"))
        assertEquals("2 / √3", display("divide(2, $sqrt3)"))
        assertEquals("2√2 · √3", display("multiply(2, multiply($sqrt2, $sqrt3))"))

        // A whole coefficient is written straight against a bracket or a radical sign...
        assertEquals("2(√2 + 1) · (√3 + 1)", display("multiply(2, multiply(add(1, $sqrt2), add(1, $sqrt3)))"))
        assertEquals("3(√2 + 1)²", display("multiply(3, pow(add(1, $sqrt2), 2))"))
        assertEquals("-3(√2 + 1)² / 2", display("multiply(-1.5, pow(add(1, $sqrt2), 2))"))
        // ...and against nothing else, where it would be misread.
        assertEquals("4 · ⁶√8", display("multiply(4, root(value=8, index=6))"))
        assertEquals("2 · ³√2", display("multiply(2, root(value=2, index=3))"))
    }

    @Test
    fun `sums read left to right and never open with a minus they could avoid`() {
        assertEquals("√2 - 1", display("subtract($sqrt2, 1)"))
        assertEquals("1 - √2", display("subtract(1, $sqrt2)"))
        assertEquals("-√2 - √3", display("subtract(negate($sqrt2), $sqrt3)"))
        assertEquals("√2 + √3 - 1", display("subtract(add($sqrt2, $sqrt3), 1)"))
        assertEquals("√2 - 1/2", display("subtract($sqrt2, 0.5)"))
        assertEquals("√2 / 2 + 1/2", display("add(divide($sqrt2, 2), 0.5)"))
        assertEquals("1 - √2 / 2", display("subtract(1, divide($sqrt2, 2))"))
    }

    @Test
    fun `numbers`() {
        assertEquals("13", display("13"))
        assertEquals("-4", display("-4"))
        assertEquals("1/2", display("0.5"))
        assertEquals("-3/4", display("divide(-3, 4)"))
        assertEquals("0", display("subtract(1, 1)"))
    }

    @Test
    fun `an operation still being performed keeps its dots and shows its operands whole`() {
        // The combination: what ABSORB displays before any rule has run (§8).
        assertEquals("3 + (-4)", bench.run("add(3, -4)").combination)
        assertEquals("3 - (-4)", bench.run("subtract(3, -4)").combination)
        assertEquals("2 · √2", bench.run("multiply(2, $sqrt2)").combination)
        assertEquals("(1/2) · √2", bench.run("multiply(0.5, $sqrt2)").combination)
        assertEquals("-(-4)", bench.run("negate(-4)").combination)
        assertEquals("|-4|", bench.run("abs(-4)").combination)
        assertEquals("√2 / (√2 + 1)", bench.run("divide($sqrt2, add(1, $sqrt2))").combination)
        assertEquals("1 - (√2 + 1)", bench.run("subtract(1, add(1, $sqrt2))").combination)
        assertEquals("(1/2)²", bench.run("pow(0.5, 2)").combination)
        assertEquals("(-2)³", bench.run("pow(-2, 3)").combination)
        assertEquals("³√(-8)", bench.run("root(value=-8, index=3)").combination)

        // An undefined operand is shown for what it is.
        assertEquals("1 + undefined", bench.run("add(1, divide(1, 0))").combination)
        // And an exponent that is not rational cannot be drawn as a power, so it is spelled out.
        assertEquals("(2)^(√2)", bench.run("pow(2, $sqrt2)").combination)
    }

    @Test
    fun `the renderer, piece by piece`() {
        val two = whole(2)
        val three = whole(3)
        val sum = Notation.Sum(whole(1), listOf(Notation.Addend(subtracted = false, term = two)))

        // Powers: whole exponents go up, others are written out.
        assertEquals("3⁻¹", Notation.Power(three, Rational.of(-1)).render())
        assertEquals("2¹", Notation.Power(two, Rational.ONE).render())
        assertEquals("2⁰", Notation.Power(two, Rational.ZERO).render())
        assertEquals("2¹²³⁴⁵⁶⁷⁸⁹⁰", Notation.Power(two, Rational.of(1234567890)).render())
        assertEquals("2^(1/2)", Notation.Power(two, Rational.of(1, 2)).render())
        assertEquals("(-2)³", Notation.Power(numeral(Rational.of(-2)), Rational.of(3)).render())
        assertEquals("(3/4)²", Notation.Power(numeral(Rational.of(3, 4)), Rational.of(2)).render())
        assertEquals("(1 + 2)²", Notation.Power(sum, Rational.of(2)).render())

        // Roots.
        assertEquals("√2", Notation.Root(Natural.TWO, two).render())
        assertEquals("³√(-8)", Notation.Root(Natural.of(3), numeral(Rational.of(-8))).render())
        assertEquals("√(1 + 2)", Notation.Root(Natural.TWO, sum).render())

        // Products, loose and tight.
        val radical = Notation.Root(Natural.TWO, two)
        assertEquals("2 · √2", Notation.Product(listOf(two, radical), tight = false).render())
        assertEquals("2√2", Notation.Product(listOf(two, radical), tight = true).render())
        assertEquals("2 · 3¹", Notation.Product(listOf(two, Notation.Power(three, Rational.ONE)), tight = true).render())
        assertEquals("(1 + 2) · √2", Notation.Product(listOf(sum, radical), tight = true).render())

        // Quotients, negations, absolute values, groups.
        assertEquals("(1 + 2) / (1 + 2)", Notation.Quotient(sum, sum).render())
        assertEquals("-(1 + 2)", Notation.Negation(sum).render())
        assertEquals("-(-2)", Notation.Negation(Notation.Negation(two)).render())
        assertEquals("|1 + 2|", Notation.Absolute(sum).render())
        assertEquals("|1 + 2|²", Notation.Power(Notation.Absolute(sum), Rational.of(2)).render())
        assertEquals("(2)", Notation.Group(two).render())
    }
}
