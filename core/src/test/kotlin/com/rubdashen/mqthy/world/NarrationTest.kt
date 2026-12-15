package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.evaluate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §8.1 — each kind of beat, in words. */
class NarrationTest {

    private fun beats(source: String) = Timeline(evaluate(source).events).beats

    private fun lines(source: String) = beats(source).map {
        val said = narrate(it.event)
        "${said.verb}: ${said.headline}"
    }

    private fun notes(source: String, beat: Int) = narrate(beats(source)[beat].event).notes

    @Test
    fun `each kind of beat is said plainly`() {
        assertEquals(
            listOf("spawn: 3", "bind: m : integer"),
            lines("val m: integer = 3;"),
        )
        assertEquals(
            listOf("spawn: 10", "spawn: 4", "absorb: subtract → 6", "bind: z : natural"),
            lines("val z = subtract(10, 4);"),
        )
        assertEquals(
            listOf("spawn: 4", "spawn: 2", "absorb: root → √4", "simplify: √4 → 2", "bind: n : natural"),
            lines("val n = root(value=4, index=2);"),
        )
        assertEquals(
            listOf(
                "spawn: 3", "spawn: 5", "absorb: subtract → -2",
                "undefined: narrowing", "bind: k : undefined(narrowing)",
            ),
            lines("val k: natural = subtract(3, 5);"),
        )
    }

    @Test
    fun `the notes carry what the headline has no room for`() {
        val program = "val z = subtract(10, 4);\nval m: integer = z;"
        // §8: the arithmetic in prose, and the lowered form as a muted subtitle.
        assertEquals(listOf("10 - 4 = 6", "lowered: 10 + (-1 · 4)", "a natural"), notes(program, 2))
        assertEquals(listOf("no annotation, so its type is its computed type"), notes(program, 3))
        // §9.1: a reference is a copy stepping in.
        assertEquals(listOf("a copy of z steps in; z stays where it is", "a natural"), notes(program, 4))
        // §3: the name goes by its annotation, the value by what it is.
        assertEquals(listOf("declared integer; the value itself is a natural"), notes(program, 5))
        assertEquals(listOf("declared natural, and it is one"), notes("val a: natural = 3;", 1))
    }

    @Test
    fun `a rewrite names its rule and the type it leaves behind`() {
        val program = "val e = multiply(root(value=2,index=2), root(value=2,index=2));"
        assertEquals(listOf("rule 4: same base, add exponents", "now a real"), notes(program, 7))
        assertEquals(listOf("rule 1: a power of one changes nothing", "now a natural"), notes(program, 8))
    }

    @Test
    fun `types are said with the right article`() {
        // `-4` is `negate(4)`: a natural steps in, and what emerges is an integer.
        assertEquals("a natural", notes("val b = -4;", 0).last())
        assertEquals("an integer", notes("val b = -4;", 1).last())
        assertEquals("a rational", notes("val c = 0.5;", 0).last())
        assertEquals("a real", notes("val d = root(value=2, index=2);", 2).last())
        assertEquals("declared rational; the value itself is an integer", notes("val q: rational = -4;", 2).single())
    }

    @Test
    fun `a ghost is described as one, wherever it turns up`() {
        val program = "val i = divide(1, 0);\nval j: integer = add(i, 1);"
        assertEquals(
            listOf(
                "spawn: 1", "spawn: 0", "absorb: divide → 1 / 0",
                "undefined: division_by_zero", "bind: i : undefined(division_by_zero)",
                "spawn: undefined", "spawn: 1", "absorb: add → undefined", "bind: j : undefined(division_by_zero)",
            ),
            lines(program),
        )
        // A copy of a ghost is a ghost, and says why.
        assertEquals(
            listOf("a copy of i steps in; i stays where it is", "undefined (division_by_zero)"),
            notes(program, 5),
        )
        // The annotation it was bound under is still worth saying.
        assertEquals(listOf("declared integer"), notes(program, 8))
        assertTrue(notes(program, 4).isEmpty())
        assertEquals(listOf("the value becomes a ghost, and ghosts whatever it touches"), notes(program, 3))
    }
}
