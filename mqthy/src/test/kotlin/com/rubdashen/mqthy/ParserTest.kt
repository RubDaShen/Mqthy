package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ParserTest {

    /**
     * §4.2 — `1 + 3` and `add(1, 3)` must be *the same AST node* after parsing. Their
     * spans differ, of course, so comparing shapes means normalising spans away first.
     */
    private fun shape(expr: Expr): Expr {
        val zero = Span(1, 0, 0, 0)
        return when (expr) {
            is NumberLit -> expr.copy(span = zero)
            is VarRef -> expr.copy(span = zero)
            is Call -> expr.copy(
                span = zero,
                arguments = expr.arguments.map {
                    Argument(name = null, nameSpan = null, value = shape(it.value), span = zero)
                },
            )
        }
    }

    private fun initializerOf(source: String): Expr =
        parse(source).declarations.single().initializer

    private fun shapeOf(source: String): Expr = shape(initializerOf(source))

    @Test
    fun `operators desugar into calls at parse time`() {
        // Golden test 7 vs 6 — desugar equivalence.
        assertEquals(
            shapeOf("val f = add(1, multiply(3, 4));"),
            shapeOf("val g = 1 + 3 * 4;"),
        )
    }

    @Test
    fun `each operator maps to its function`() {
        assertEquals(shapeOf("val a = add(1, 2);"), shapeOf("val a = 1 + 2;"))
        assertEquals(shapeOf("val a = subtract(1, 2);"), shapeOf("val a = 1 - 2;"))
        assertEquals(shapeOf("val a = multiply(1, 2);"), shapeOf("val a = 1 * 2;"))
        assertEquals(shapeOf("val a = divide(1, 2);"), shapeOf("val a = 1 / 2;"))
    }

    @Test
    fun `unary minus desugars to negate`() {
        // §4.5 — `-4` is `negate(4)`. There is no negative literal.
        assertEquals(shapeOf("val b = negate(4);"), shapeOf("val b = -4;"))

        val call = initializerOf("val b = -4;") as Call
        assertEquals(Func.NEGATE, call.function)
        assertEquals("4", (call.arguments.single().value as NumberLit).text)
    }

    @Test
    fun `multiplication binds tighter than addition`() {
        val outer = initializerOf("val a = 1 + 3 * 4;") as Call
        assertEquals(Func.ADD, outer.function)
        assertEquals(Func.MULTIPLY, (outer.arguments[1].value as Call).function)
    }

    @Test
    fun `infix operators are left associative`() {
        // `1 - 2 - 3` is `(1 - 2) - 3`, not `1 - (2 - 3)`.
        val outer = initializerOf("val a = 1 - 2 - 3;") as Call
        assertEquals(Func.SUBTRACT, outer.function)
        val left = outer.arguments[0].value as Call
        assertEquals(Func.SUBTRACT, left.function)
        assertEquals("1", (left.arguments[0].value as NumberLit).text)
        assertEquals("3", (outer.arguments[1].value as NumberLit).text)
    }

    @Test
    fun `parentheses override precedence`() {
        val outer = initializerOf("val a = (1 + 3) * 4;") as Call
        assertEquals(Func.MULTIPLY, outer.function)
        assertEquals(Func.ADD, (outer.arguments[0].value as Call).function)
    }

    @Test
    fun `named arguments are reordered into canonical parameter order`() {
        // §4.3 — `root` is the one function with named arguments.
        assertEquals(
            shapeOf("val d = root(value=2, index=3);"),
            shapeOf("val d = root(index=3, value=2);"),
        )
        val call = initializerOf("val d = root(index=3, value=2);") as Call
        assertEquals("2", (call.arguments[0].value as NumberLit).text)
        assertEquals("3", (call.arguments[1].value as NumberLit).text)
    }

    @Test
    fun `root chains, because index is itself an expression`() {
        // §4.4 — `root(value=2, index=divide(1, 3))`, golden test 16.
        val call = initializerOf("val p = root(value=2, index=divide(1, 3));") as Call
        assertEquals(Func.ROOT, call.function)
        assertEquals(Func.DIVIDE, (call.arguments[1].value as Call).function)
    }

    @Test
    fun `declarations record binding, name and optional type`() {
        val declaration = parse("val a: natural = 3;").declarations.single()
        assertEquals(Binding.VAL, declaration.binding)
        assertEquals("a", declaration.name)
        assertEquals(TypeName.NATURAL, declaration.declaredType)

        // §4.1 — `var` parses and is semantically identical in v0.1.
        assertEquals(Binding.VAR, parse("var a = 3;").declarations.single().binding)

        // §3 — the annotation is optional.
        assertNull(parse("val a = 3;").declarations.single().declaredType)
    }

    @Test
    fun `decimal literals keep their digits and never become a Double`() {
        // §4.5 — `0.5` is exactly the rational 1/2, so the digits survive parsing intact.
        val literal = initializerOf("val c: rational = 0.5;") as NumberLit
        assertEquals("0", literal.integerPart)
        assertEquals("5", literal.fractionPart)
        assertEquals("0.5", literal.text)
    }

    @Test
    fun `the acceptance test program parses`() {
        // §12 — the four lines that define "done" for v0.1.
        val program = parse(
            """
            val a: natural = 3;
            val b: integer = -4;
            val c: rational = 0.5;
            val e = multiply(root(value=2, index=2), root(value=2, index=2));
            """.trimIndent(),
        )
        assertEquals(4, program.declarations.size)
        assertEquals(listOf("a", "b", "c", "e"), program.declarations.map { it.name })
        assertEquals(4, program.declarations.last().span.line)
    }

    @Test
    fun `a syntax error is a compile error, not undefined`() {
        // Golden test 22 — §5's rule: textual failures are errors.
        val error = assertThrows<MqthyCompileError> { parse("val v: natural = add(1,;") }
        assertTrue(error.message.contains("expected an expression"), error.message)
    }

    @Test
    fun `wrong arity is a compile error`() {
        val error = assertThrows<MqthyCompileError> { parse("val a = add(1);") }
        assertTrue(error.message.contains("exactly 2 arguments"), error.message)
    }

    @Test
    fun `named arguments are rejected where the function has none`() {
        val error = assertThrows<MqthyCompileError> { parse("val a = add(x=1, y=2);") }
        assertTrue(error.message.contains("no named parameters"), error.message)
    }

    @Test
    fun `an unknown parameter name is a compile error listing the real ones`() {
        val error = assertThrows<MqthyCompileError> { parse("val a = root(base=2, index=2);") }
        assertTrue(error.message.contains("no parameter 'base'"), error.message)
        assertTrue(error.message.contains("value, index"), error.message)
    }

    @Test
    fun `mixing named and positional arguments is a compile error`() {
        val error = assertThrows<MqthyCompileError> { parse("val a = root(2, index=2);") }
        assertTrue(error.message.contains("mixes named and positional"), error.message)
    }

    @Test
    fun `a repeated parameter name is a compile error`() {
        val error = assertThrows<MqthyCompileError> { parse("val a = root(value=2, value=3);") }
        assertTrue(error.message.contains("given twice"), error.message)
    }

    @Test
    fun `an unknown type annotation is a compile error`() {
        val error = assertThrows<MqthyCompileError> { parse("val a: complex = 3;") }
        assertTrue(error.message.contains("is not a type"), error.message)
        // §11 defers `complex` to v0.2, so the parser should not pretend to know it.
        assertTrue(error.message.contains("natural, integer, rational, real"), error.message)
    }

    @Test
    fun `an unknown function is a compile error naming the real ones`() {
        val error = assertThrows<MqthyCompileError> { parse("val a = 3;\nval b = sqroot(a);") }
        assertTrue(error.message.contains("'sqroot' is not a function"), error.message)
        assertTrue(error.message.contains("add, subtract, multiply, divide, negate, abs, pow, root"), error.message)
        // It points at the name, not at the bracket after it.
        assertEquals(Span(line = 2, column = 8, length = 6, offset = 19), error.span)

        // The same name with nothing called on it is still just a name.
        assertEquals(VarRef::class, initializerOf("val b = sqroot;")::class)
        // And a name beside a group is not a call: `a (2)` fails as it did before.
        assertThrows<MqthyCompileError> { parse("val b = (a) (2);") }
    }

    @Test
    fun `a missing semicolon is a compile error`() {
        val error = assertThrows<MqthyCompileError> { parse("val a = 3") }
        assertTrue(error.message.contains("';'"), error.message)
    }
}
