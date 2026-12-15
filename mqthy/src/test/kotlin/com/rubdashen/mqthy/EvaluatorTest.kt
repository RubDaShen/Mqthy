package com.rubdashen.mqthy

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** README §8 — the evaluator and the stream it emits. */
class EvaluatorTest {

    private val natural = ComputedType.Numeric(TypeName.NATURAL)
    private val real = ComputedType.Numeric(TypeName.REAL)

    private val sqrt2 = "root(value=2,index=2)"

    /** A beat in a few words, so a whole stream can be read at a glance. */
    private fun brief(event: Event): String = when (event) {
        is Event.Begin -> "BEGIN ${event.nodeKind}"
        is Event.End -> "END"
        is Event.Spawn -> "SPAWN ${event.display}" + (event.name?.let { " <$it>" } ?: "")
        is Event.Absorb -> "ABSORB ${event.op.surfaceName} → ${event.display} : ${event.type.sourceName}"
        is Event.Simplify -> "SIMPLIFY ${event.rule.id} → ${event.displayAfter} : ${event.type.sourceName}"
        is Event.Bind -> "BIND ${event.name} : ${event.computedType.sourceName}"
        is Event.Undefined -> "UNDEFINED ${event.reason.sourceName}"
    }

    private fun beats(source: String): List<String> =
        evaluate(source).also { assertWellFormed(it) }.beats.map(::brief)

    private inline fun <reified T : Event> Evaluation.all(): List<T> = events.filterIsInstance<T>()

    // --------------------------------------------------------- the README's own trace

    @Test
    fun `the sample trace of section 8_2`() {
        // The README's trace, event for event. Its spans were illustrative and a little
        // off; these are the ones a real parse gives, which SpanTest pins separately.
        val whole = Span(1, 0, 31, 0)
        val add = Span(1, 8, 22, 8)
        val multiply = Span(1, 15, 14, 15)

        assertEquals(
            listOf(
                Event.Begin(1, null, "declaration", whole),
                Event.Begin(2, 1, "add", add),
                Event.Spawn(3, 2, "v1", "1", natural, Span(1, 12, 1, 12)),
                Event.Begin(4, 2, "multiply", multiply),
                Event.Spawn(5, 4, "v2", "3", natural, Span(1, 24, 1, 24)),
                Event.Spawn(6, 4, "v3", "4", natural, Span(1, 27, 1, 27)),
                Event.Absorb(7, 4, listOf("v2", "v3"), "v4", Func.MULTIPLY, "12", natural, "3 · 4 = 12", null, multiply),
                Event.End(4),
                Event.Absorb(8, 2, listOf("v1", "v4"), "v5", Func.ADD, "13", natural, "1 + 12 = 13", null, add),
                Event.End(2),
                Event.Bind(9, 1, "v5", "f", null, natural, whole),
                Event.End(1),
            ),
            evaluate("val f = add(1, multiply(3, 4));").events,
        )
    }

    @Test
    fun `the sample trace as JSON`() {
        // §8.2's JSON, line for line, with the spans corrected.
        val expected = """
            [
              {"kind":"BEGIN","id":1,"parentId":null,"nodeKind":"declaration","span":[1,0,31]},
              {"kind":"BEGIN","id":2,"parentId":1,"nodeKind":"add","span":[1,8,22]},
              {"kind":"SPAWN","id":3,"parentId":2,"valueId":"v1","display":"1","type":"natural","span":[1,12,1]},
              {"kind":"BEGIN","id":4,"parentId":2,"nodeKind":"multiply","span":[1,15,14]},
              {"kind":"SPAWN","id":5,"parentId":4,"valueId":"v2","display":"3","type":"natural","span":[1,24,1]},
              {"kind":"SPAWN","id":6,"parentId":4,"valueId":"v3","display":"4","type":"natural","span":[1,27,1]},
              {"kind":"ABSORB","id":7,"parentId":4,"operandIds":["v2","v3"],"resultId":"v4","op":"multiply","display":"12","type":"natural","caption":"3 · 4 = 12","span":[1,15,14]},
              {"kind":"END","id":4},
              {"kind":"ABSORB","id":8,"parentId":2,"operandIds":["v1","v4"],"resultId":"v5","op":"add","display":"13","type":"natural","caption":"1 + 12 = 13","span":[1,8,22]},
              {"kind":"END","id":2},
              {"kind":"BIND","id":9,"parentId":1,"valueId":"v5","name":"f","declaredType":null,"computedType":"natural","span":[1,0,31]},
              {"kind":"END","id":1}
            ]
        """.trimIndent()
        assertEquals(expected, evaluate("val f = add(1, multiply(3, 4));").events.toJson())
    }

    @Test
    fun `a beat is one event, not one node`() {
        // §9.4: spawn 1 · spawn 3 · spawn 4 · absorb → 12 · absorb → 13 · bind → f.
        assertEquals(
            listOf(
                "SPAWN 1", "SPAWN 3", "SPAWN 4",
                "ABSORB multiply → 12 : natural", "ABSORB add → 13 : natural", "BIND f : natural",
            ),
            beats("val f = add(1, multiply(3, 4));"),
        )
    }

    // ------------------------------------------------------------- the golden streams

    @Test
    fun `golden row 31 - the acceptance sequence`() {
        val evaluation = evaluate("val e = multiply($sqrt2, $sqrt2);")
        assertWellFormed(evaluation)

        // Walked as §8 says to walk it, each root is a call like any other: two literals
        // step in and are absorbed into √2. Then the part the README writes out —
        assertEquals(
            listOf(
                "SPAWN 2", "SPAWN 2", "ABSORB root → √2 : real",
                "SPAWN 2", "SPAWN 2", "ABSORB root → √2 : real",
                "ABSORB multiply → √2 · √2 : real",
                "SIMPLIFY pow_same_base → 2¹ : real",
                "SIMPLIFY pow_one → 2 : natural",
                "BIND e : natural",
            ),
            evaluation.beats.map(::brief),
        )

        // — the absorb that does not spoil the answer, the two rules, and the bind.
        val absorb = evaluation.all<Event.Absorb>().last()
        val (first, second) = evaluation.all<Event.Simplify>()
        val bind = evaluation.all<Event.Bind>().single()

        assertEquals("√2 · √2", absorb.display)
        assertEquals(real, absorb.type)
        assertNull(absorb.caption)

        assertEquals(listOf("pow_same_base", "pow_one"), listOf(first.rule.id, second.rule.id))
        assertEquals(listOf("√2 · √2", "2¹"), listOf(first.displayBefore, first.displayAfter))
        assertEquals(listOf("2¹", "2"), listOf(second.displayBefore, second.displayAfter))
        assertEquals(real, first.type)
        assertEquals(natural, second.type)

        // One character, re-lettered: the same id from the absorb to the bind.
        assertEquals(setOf(absorb.resultId), setOf(first.valueId, first.resultId, second.valueId, second.resultId, bind.valueId))
    }

    @Test
    fun `golden row 32 - a subtraction is one absorb and no rewrite`() {
        val evaluation = evaluate("val z = subtract(10, 4);")
        assertEquals(
            listOf("SPAWN 10", "SPAWN 4", "ABSORB subtract → 6 : natural", "BIND z : natural"),
            evaluation.beats.map(::brief),
        )

        val absorb = evaluation.all<Event.Absorb>().single()
        assertEquals(Func.SUBTRACT, absorb.op)
        assertEquals("10 + (-1 · 4)", absorb.loweredForm)
        assertEquals("10 - 4 = 6", absorb.caption)
        // Folding is not a rewrite, and the lowered -1 never spawns.
        assertTrue(evaluation.all<Event.Simplify>().isEmpty())
        assertEquals(listOf("10", "4"), evaluation.all<Event.Spawn>().map { it.display })
    }

    @Test
    fun `golden row 14 - an exact root is a rewrite, and narrows on its last step`() {
        assertEquals(
            listOf("SPAWN 4", "SPAWN 2", "ABSORB root → √4 : real", "SIMPLIFY root_exact → 2 : natural", "BIND n : natural"),
            beats("val n = root(value=4, index=2);"),
        )
    }

    @Test
    fun `golden row 18 - narrowing with no rule firing has no event of its own`() {
        // §3: the narrowing is carried entirely by the type field.
        assertEquals(
            listOf(
                "SPAWN 1", "SPAWN 2", "ABSORB divide → 1/2 : rational",
                "SPAWN 1", "SPAWN 2", "ABSORB divide → 1/2 : rational",
                "ABSORB add → 1 : natural",
                "BIND r : natural",
            ),
            beats("val r = add(divide(1,2), divide(1,2));"),
        )
    }

    @Test
    fun `golden row 7 - an operator plays exactly as its function does`() {
        val written = evaluate("val g = 1 + 3 * 4;")
        val called = evaluate("val g = add(1, multiply(3, 4));")
        assertEquals(called.beats.map(::brief), written.beats.map(::brief))
        assertEquals(listOf("declaration", "add", "multiply"), written.all<Event.Begin>().map { it.nodeKind })
    }

    @Test
    fun `the acceptance program of section 12`() {
        val evaluation = evaluate(
            """
            val a: natural = 3;
            val b: integer = -4;
            val c: rational = 0.5;
            val e = multiply(root(value=2, index=2), root(value=2, index=2));
            """.trimIndent(),
        )
        assertWellFormed(evaluation)

        assertEquals(
            listOf(
                "SPAWN 3", "BIND a : natural",
                "SPAWN 4", "ABSORB negate → -4 : integer", "BIND b : integer",
                "SPAWN 1/2", "BIND c : rational",
                "SPAWN 2", "SPAWN 2", "ABSORB root → √2 : real",
                "SPAWN 2", "SPAWN 2", "ABSORB root → √2 : real",
                "ABSORB multiply → √2 · √2 : real",
                "SIMPLIFY pow_same_base → 2¹ : real",
                "SIMPLIFY pow_one → 2 : natural",
                "BIND e : natural",
            ),
            evaluation.beats.map(::brief),
        )
        assertEquals(
            listOf(TypeName.NATURAL, TypeName.INTEGER, TypeName.RATIONAL, null),
            evaluation.all<Event.Bind>().map { it.declaredType },
        )
        // `e` is natural = 2, exactly.
        assertEquals("e: natural = 2", evaluation["e"].toString())
    }

    // -------------------------------------------------------------------- references

    @Test
    fun `a reference spawns a copy and leaves the citizen where it is`() {
        val source = "val a = 3;\nval b = add(a, 1);"
        val evaluation = evaluate(source)
        assertWellFormed(evaluation)

        assertEquals(
            listOf("SPAWN 3", "BIND a : natural", "SPAWN 3 <a>", "SPAWN 1", "ABSORB add → 4 : natural", "BIND b : natural"),
            evaluation.beats.map(::brief),
        )

        val citizen = evaluation.all<Event.Bind>().first().valueId
        val copy = evaluation.all<Event.Spawn>().single { it.name == "a" }
        val absorb = evaluation.all<Event.Absorb>().single()

        // The copy has an id of its own, and it is the copy that gets absorbed.
        assertFalse(copy.valueId == citizen)
        assertEquals(copy.valueId, absorb.operandIds[0])
        assertFalse(citizen in absorb.operandIds)
        // It steps in where the name was written.
        assertEquals("a", source.substring(copy.span.offset, copy.span.endOffset))
        assertEquals(2, copy.span.line)
    }

    @Test
    fun `a name bound straight to another name is a copy that becomes a citizen`() {
        val evaluation = evaluate("val a = 3;\nval b = a;")
        assertEquals(listOf("SPAWN 3", "BIND a : natural", "SPAWN 3 <a>", "BIND b : natural"), evaluation.beats.map(::brief))

        val (a, b) = evaluation.all<Event.Bind>()
        assertFalse(a.valueId == b.valueId)
    }

    @Test
    fun `a name can be used any number of times`() {
        assertEquals(
            listOf(
                "SPAWN 2", "SPAWN 2", "ABSORB root → √2 : real", "BIND r : real",
                "SPAWN √2 <r>", "SPAWN √2 <r>",
                "ABSORB multiply → √2 · √2 : real",
                "SIMPLIFY pow_same_base → 2¹ : real", "SIMPLIFY pow_one → 2 : natural",
                "BIND e : natural",
            ),
            beats("val r = $sqrt2;\nval e = multiply(r, r);"),
        )
    }

    // --------------------------------------------------------------------- undefined

    @Test
    fun `a call with no value is absorbed, and then goes dark`() {
        val evaluation = evaluate("val h = divide(1, 0);")
        assertWellFormed(evaluation)
        assertEquals(
            listOf(
                "SPAWN 1", "SPAWN 0", "ABSORB divide → 1 / 0 : real",
                "UNDEFINED division_by_zero", "BIND h : undefined(division_by_zero)",
            ),
            evaluation.beats.map(::brief),
        )

        val absorb = evaluation.all<Event.Absorb>().single()
        val undefined = evaluation.all<Event.Undefined>().single()
        assertEquals(absorb.resultId, undefined.valueId)
        assertEquals(absorb.resultId, evaluation.all<Event.Bind>().single().valueId)
        assertEquals("1 · 0⁻¹", absorb.loweredForm)
        assertNull(absorb.caption)
    }

    @Test
    fun `a ghost takes in whatever it touches and remains itself`() {
        // Golden rows 9 and 10.
        for (source in listOf("val i = add(1, divide(1, 0));", "val j = multiply(0, divide(1, 0));")) {
            val evaluation = evaluate(source)
            assertWellFormed(evaluation)

            val (inner, outer) = evaluation.all<Event.Absorb>()
            val ghost = inner.resultId

            // The outer call's result *is* the ghost: one of its operands, and the same id.
            assertTrue(ghost in outer.operandIds, source)
            assertEquals(ghost, outer.resultId, source)
            assertEquals("undefined", outer.display, source)
            assertEquals("undefined(division_by_zero)", outer.type.sourceName, source)

            // It became undefined once, so it is announced once.
            assertEquals(1, evaluation.all<Event.Undefined>().size, source)
            assertEquals(ghost, evaluation.all<Event.Bind>().single().valueId, source)
        }
    }

    @Test
    fun `of two ghosts, the first is the one that remains`() {
        val evaluation = evaluate("val x = add(divide(1, 0), pow(0, 0));")
        assertWellFormed(evaluation)
        assertEquals("BIND x : undefined(division_by_zero)", brief(evaluation.beats.last()))
        // Each became undefined in its own call.
        assertEquals(listOf("division_by_zero", "not_in_domain"), evaluation.all<Event.Undefined>().map { it.reason.sourceName })
    }

    @Test
    fun `a copy of a ghost is a ghost, and is not announced again`() {
        val evaluation = evaluate("val h = divide(1, 0);\nval j = add(h, 1);")
        assertWellFormed(evaluation)
        assertEquals(
            listOf(
                "SPAWN 1", "SPAWN 0", "ABSORB divide → 1 / 0 : real",
                "UNDEFINED division_by_zero", "BIND h : undefined(division_by_zero)",
                "SPAWN undefined <h>", "SPAWN 1",
                "ABSORB add → undefined : undefined(division_by_zero)",
                "BIND j : undefined(division_by_zero)",
            ),
            evaluation.beats.map(::brief),
        )
        val copy = evaluation.all<Event.Spawn>().single { it.name == "h" }
        assertEquals("undefined(division_by_zero)", copy.type.sourceName)
        assertEquals(copy.valueId, evaluation.all<Event.Absorb>().last().resultId)
    }

    // ------------------------------------------------------------------ the annotation

    @Test
    fun `a narrowing is announced where the value stands, and then bound`() {
        // Golden row 11.
        val source = "val k: natural = subtract(3, 5);"
        val evaluation = evaluate(source)
        assertWellFormed(evaluation)
        assertEquals(
            listOf("SPAWN 3", "SPAWN 5", "ABSORB subtract → -2 : integer", "UNDEFINED narrowing", "BIND k : undefined(narrowing)"),
            evaluation.beats.map(::brief),
        )

        val absorb = evaluation.all<Event.Absorb>().single()
        val undefined = evaluation.all<Event.Undefined>().single()
        val bind = evaluation.all<Event.Bind>().single()

        // The same character: it was -2, it is a ghost, and it is the one named k.
        assertEquals(absorb.resultId, undefined.valueId)
        assertEquals(absorb.resultId, bind.valueId)
        assertEquals(TypeName.NATURAL, bind.declaredType)
        // It went wrong at the annotation, in the declaration's own frame.
        assertEquals("natural", source.substring(undefined.span.offset, undefined.span.endOffset))
        assertEquals(bind.parentId, undefined.parentId)
    }

    @Test
    fun `what cannot be told is announced the same way`() {
        val hiddenOne = "root(value=3+2*$sqrt2, index=2) - $sqrt2"
        val beats = beats("val x: natural = $hiddenOne;")
        assertEquals(listOf("UNDEFINED type_unknown", "BIND x : undefined(type_unknown)"), beats.takeLast(2))
    }

    @Test
    fun `widening is carried by the bind and by nothing else`() {
        // Golden row 13.
        val evaluation = evaluate("val m: integer = 3;")
        assertEquals(listOf("SPAWN 3", "BIND m : natural"), evaluation.beats.map(::brief))

        val bind = evaluation.all<Event.Bind>().single()
        assertEquals(TypeName.INTEGER, bind.declaredType)
        assertEquals(natural, bind.computedType)
        assertEquals("integer", evaluation["m"].type.sourceName)
    }

    @Test
    fun `an annotation leaves a ghost alone`() {
        val evaluation = evaluate("val h: natural = divide(1, 0);")
        // One undefined, from the division. The annotation adds nothing.
        assertEquals(listOf("division_by_zero"), evaluation.all<Event.Undefined>().map { it.reason.sourceName })
        assertEquals("BIND h : undefined(division_by_zero)", brief(evaluation.beats.last()))
    }

    // --------------------------------------------------------------- shape and order

    @Test
    fun `every event carries the span of what produced it`() {
        val source = "val f = add(1, multiply(3, 4));"
        val texts = evaluate(source).events.mapNotNull { event ->
            val span = when (event) {
                is Event.Begin -> event.span
                is Event.Spawn -> event.span
                is Event.Absorb -> event.span
                is Event.Simplify -> event.span
                is Event.Bind -> event.span
                is Event.Undefined -> event.span
                is Event.End -> null
            }
            span?.let { source.substring(it.offset, it.endOffset) }
        }
        assertEquals(
            listOf(
                source, "add(1, multiply(3, 4))", "1", "multiply(3, 4)", "3", "4",
                "multiply(3, 4)", "add(1, multiply(3, 4))", source,
            ),
            texts,
        )
    }

    @Test
    fun `brackets leave no frame behind`() {
        val evaluation = evaluate("val p = (1 + 2) * 3;")
        assertEquals(listOf("declaration", "multiply", "add"), evaluation.all<Event.Begin>().map { it.nodeKind })
        assertEquals(
            listOf("SPAWN 1", "SPAWN 2", "ABSORB add → 3 : natural", "SPAWN 3", "ABSORB multiply → 9 : natural", "BIND p : natural"),
            evaluation.beats.map(::brief),
        )
    }

    @Test
    fun `arguments are evaluated in the order they were written`() {
        // §4.2: a call makes its evaluation order visible in the source. The index was
        // written first, so it steps in first — and is still handed over as the index.
        val evaluation = evaluate("val n = root(index=2, value=4);")
        assertWellFormed(evaluation)
        assertEquals(
            listOf("SPAWN 2", "SPAWN 4", "ABSORB root → √4 : real", "SIMPLIFY root_exact → 2 : natural", "BIND n : natural"),
            evaluation.beats.map(::brief),
        )
        val (index, value) = evaluation.all<Event.Spawn>()
        assertEquals(listOf(value.valueId, index.valueId), evaluation.all<Event.Absorb>().single().operandIds)
    }

    @Test
    fun `an empty program is an empty stream`() {
        val evaluation = evaluate("")
        assertTrue(evaluation.events.isEmpty())
        assertTrue(evaluation.names.isEmpty())
        assertEquals("[]", evaluation.events.toJson())
    }

    // -------------------------------------------------------------- errors and budget

    @Test
    fun `a textual failure produces no stream at all`() {
        // Golden row 22: a compile error, not undefined.
        assertThrows<MqthyCompileError> { evaluate("val v: natural = add(1,;") }
        // And a name problem on the last line stops the first line running too.
        assertThrows<MqthyCompileError> { evaluate("val a = 1;\nval b = add(a, missing);") }
    }

    @Test
    fun `past the step budget, calls are declined one by one`() {
        val source = "val a = add(1, 2);\nval b = add(a, 3);\nval c = add(b, 4);\nval d = add(c, 5);"
        val evaluation = evaluate(source, Limits(maxSteps = 2))
        assertWellFormed(evaluation)

        assertEquals(
            listOf("natural", "natural", "undefined(budget_exhausted)", "undefined(budget_exhausted)"),
            evaluation.names.map { it.type.sourceName },
        )
        // The third call is shown as it was written, and then goes dark...
        val declined = evaluation.all<Event.Absorb>()[2]
        assertEquals("6 + 4", declined.display)
        assertEquals(real, declined.type)
        // ...and the fourth is not a new failure: it is the same ghost, passing through.
        assertEquals(listOf("budget_exhausted"), evaluation.all<Event.Undefined>().map { it.reason.sourceName })

        // With the default budget the same program simply runs.
        assertEquals("d: natural = 15", evaluate(source)["d"].toString())

        // Absorbing comes before the budget. A ghost is the answer whether or not there
        // were steps left, and it keeps its own reason.
        val ghostly = evaluate("val h = divide(1, 0);\nval j = add(h, 1);", Limits(maxSteps = 1))
        assertEquals("undefined(division_by_zero)", ghostly["j"].type.sourceName)

        // A budget of nothing declines everything, and still produces a whole stream.
        val nothing = evaluate("val a = add(1, 2);", Limits(maxSteps = 0))
        assertWellFormed(nothing)
        assertEquals("undefined(budget_exhausted)", nothing["a"].type.sourceName)
    }

    // -------------------------------------------------------------------------- JSON

    @Test
    fun `every kind of event has its JSON`() {
        val json = evaluate(
            "val a: integer = 3;\nval e = multiply($sqrt2, $sqrt2);\nval h = add(a, divide(1, 0));",
        ).events.map { it.toJson() }

        val bindA = json.single { """"kind":"BIND"""" in it && """"name":"a"""" in it }
        assertTrue(""""declaredType":"integer","computedType":"natural"""" in bindA, bindA)
        assertTrue(json.any { """"kind":"SPAWN"""" in it && """"type":"natural","name":"a","span":[3,12,1]""" in it })
        assertTrue(json.any { """"op":"root","display":"√2","type":"real","loweredForm":"2^(1/2)"""" in it })
        assertTrue(
            json.any {
                """"ruleId":"pow_same_base","caption":"√2 · √2 → 2¹  (same base, add exponents)",""" +
                    """"displayBefore":"√2 · √2","displayAfter":"2¹","type":"real"""" in it
            },
        )
        assertTrue(json.any { """"kind":"UNDEFINED"""" in it && """"reason":"division_by_zero"""" in it })
        assertTrue(json.any { """"display":"undefined","type":"undefined(division_by_zero)"""" in it })
    }

    @Test
    fun `JSON strings are escaped`() {
        val quote = Char(34)
        val backslash = Char(92)
        val awkward = "a" + quote + "b" + backslash + "c" + Char(9)
        val json = Event.Spawn(1, 0, "v1", awkward, natural, Span(1, 0, 1, 0)).toJson()

        val escaped = "a" + backslash + quote + "b" + backslash + backslash + "c" + backslash + "u0009"
        val field = quote + "display" + quote + ":" + quote + escaped + quote
        assertTrue(field in json, json)
    }

    // ------------------------------------------------- what the world may rely on

    @Test
    fun `random programs produce well-formed streams that agree with their values`() {
        val random = java.util.Random(577_215_664L)
        val types = listOf("", "", ": natural", ": integer", ": rational", ": real")

        fun expression(depth: Int, names: List<String>): String {
            if (depth == 0 || random.nextInt(5) == 0) {
                return when {
                    names.isNotEmpty() && random.nextInt(3) == 0 -> names[random.nextInt(names.size)]
                    random.nextInt(8) == 0 -> "0.5"
                    else -> (random.nextInt(11) - 2).toString()
                }
            }
            fun next() = expression(depth - 1, names)
            return when (random.nextInt(9)) {
                0 -> "add(${next()}, ${next()})"
                1 -> "subtract(${next()}, ${next()})"
                2 -> "multiply(${next()}, ${next()})"
                3 -> "divide(${next()}, ${next()})"
                4 -> "negate(${next()})"
                5 -> "abs(${next()})"
                6 -> "root(value=${next()}, index=${2 + random.nextInt(2)})"
                7 -> "root(index=${2 + random.nextInt(2)}, value=${next()})"
                else -> "pow(${next()}, ${random.nextInt(5) - 1})"
            }
        }

        repeat(1_500) { round ->
            val names = ArrayList<String>()
            val source = buildString {
                repeat(1 + random.nextInt(5)) { index ->
                    val name = "x$index"
                    append("val $name${types[random.nextInt(types.size)]} = ${expression(3, names)};\n")
                    names += name
                }
            }
            val evaluation = try {
                evaluate(source)
            } catch (failure: Exception) {
                throw AssertionError("round $round threw on:\n$source", failure)
            }
            assertWellFormed(evaluation, "round $round:\n$source")
        }
    }

    /**
     * Everything the world is entitled to assume about a stream, checked in one pass:
     * ids in order, brackets balanced, every event in the frame it claims, values born
     * once and consumed at most once, citizens never consumed, rewrite chains unbroken —
     * and what the stream last showed for each citizen being what that value really is.
     */
    private fun assertWellFormed(evaluation: Evaluation, context: String = "") {
        val frames = ArrayDeque<Int>()
        val showing = HashMap<String, String>() // every live value, and what it reads as
        val citizens = HashSet<String>()
        var expectedId = 1
        var expectedValue = 1
        var chain: Pair<String, String>? = null // the value being rewritten, and its current lettering

        fun born(id: String, display: String) {
            assertEquals("v$expectedValue", id, "value ids count up. $context")
            expectedValue++
            showing[id] = display
        }

        for (event in evaluation.events) {
            if (event !is Event.End) {
                assertEquals(expectedId, event.id, "event ids count up. $context")
                expectedId++
            }
            if (event !is Event.Simplify) chain = null

            when (event) {
                is Event.Begin -> {
                    assertEquals(frames.lastOrNull(), event.parentId, "$event $context")
                    if (frames.isEmpty()) assertEquals("declaration", event.nodeKind, context)
                    frames.addLast(event.id)
                }

                is Event.End -> assertEquals(frames.removeLast(), event.id, "an END closes the innermost BEGIN. $context")

                is Event.Spawn -> {
                    assertEquals(frames.last(), event.parentId, "$event $context")
                    born(event.valueId, event.display)
                }

                is Event.Absorb -> {
                    assertEquals(frames.last(), event.parentId, "$event $context")
                    for (operand in event.operandIds) {
                        assertTrue(operand in showing, "operand $operand is live. $event $context")
                        assertFalse(operand in citizens, "a citizen is never consumed. $event $context")
                    }
                    assertEquals(event.operandIds.size, event.operandIds.toSet().size, "$event $context")

                    if (event.resultId in event.operandIds) {
                        // A ghost, remaining.
                        assertEquals("undefined", showing[event.resultId], "$event $context")
                        assertEquals("undefined", event.display, "$event $context")
                        event.operandIds.filter { it != event.resultId }.forEach { showing.remove(it) }
                    } else {
                        event.operandIds.forEach { showing.remove(it) }
                        born(event.resultId, event.display)
                    }
                    chain = event.resultId to event.display
                }

                is Event.Simplify -> {
                    assertEquals(frames.last(), event.parentId, "$event $context")
                    val (value, lettering) = checkNotNull(chain) { "a SIMPLIFY follows an ABSORB or another SIMPLIFY. $context" }
                    assertEquals(value, event.valueId, "$event $context")
                    assertEquals(value, event.resultId, "$event $context")
                    assertEquals(lettering, event.displayBefore, "each step starts where the last ended. $context")
                    showing[value] = event.displayAfter
                    chain = value to event.displayAfter
                }

                is Event.Undefined -> {
                    assertEquals(frames.last(), event.parentId, "$event $context")
                    assertTrue(event.valueId in showing, "$event $context")
                    showing[event.valueId] = "undefined"
                }

                is Event.Bind -> {
                    assertEquals(frames.last(), event.parentId, "$event $context")
                    assertTrue(event.valueId in showing, "$event $context")
                    assertTrue(citizens.add(event.valueId), "a value is named once. $event $context")

                    // What the world was last shown is what the value is.
                    val named = evaluation[event.name]
                    assertEquals(named.value.display(), showing[event.valueId], "$event $context")
                    assertEquals(named.computedType, event.computedType, "$event $context")
                    assertEquals(named.declaredType, event.declaredType, "$event $context")
                }
            }
        }

        assertTrue(frames.isEmpty(), "every BEGIN is closed. $context")
        // Nothing is left standing in the arena but the citizens.
        assertEquals(citizens, showing.keys, "every unnamed value was absorbed. $context")
        assertEquals(evaluation.names.map { it.name }, evaluation.events.filterIsInstance<Event.Bind>().map { it.name }, context)
    }
}
