package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.ComputedType
import com.rubdashen.mqthy.Event
import com.rubdashen.mqthy.Func
import com.rubdashen.mqthy.Rule
import com.rubdashen.mqthy.Span
import com.rubdashen.mqthy.TypeName
import com.rubdashen.mqthy.UndefinedReason
import com.rubdashen.mqthy.evaluate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §8, §9 — the cast, as the event stream leaves it. */
class WorldStateTest {

    private val acceptance =
        "val a: natural = 3;\nval b: integer = -4;\nval c: rational = 0.5;\n" +
            "val e = multiply(root(value=2, index=2), root(value=2, index=2));"

    private fun beats(source: String) = Timeline(evaluate(source).events).beats

    /** The world after each beat in turn: `arena | citizens`. */
    private fun story(source: String): List<String> {
        val beats = beats(source)
        return beats.indices.map { index ->
            val state = WorldState.after(beats, index)
            state.arena.joinToString(" ") { "[${it.display}]" } + " | " +
                state.citizens.joinToString(" ") { "${it.name}=${it.display}" }
        }
    }

    @Test
    fun `before anything has happened the world is empty`() {
        val state = WorldState.after(beats(acceptance), -1)
        assertTrue(state.arena.isEmpty())
        assertTrue(state.citizens.isEmpty())
    }

    @Test
    fun `the sample program, beat by beat`() {
        assertEquals(
            listOf(
                "[1] | ",
                "[1] [3] | ",
                "[1] [3] [4] | ",
                "[1] [12] | ",
                "[13] | ",
                " | f=13",
            ),
            story("val f = add(1, multiply(3, 4));"),
        )
    }

    @Test
    fun `the acceptance program ends with four citizens and an empty arena`() {
        val beats = beats(acceptance)
        val end = WorldState.after(beats, beats.lastIndex)

        assertTrue(end.arena.isEmpty())
        assertEquals(
            listOf("a = 3 : natural", "b = -4 : integer", "c = 1/2 : rational", "e = 2 : natural"),
            end.citizens.map { it.toString() },
        )
    }

    @Test
    fun `a rewrite re-letters one figure and does not replace it`() {
        // √2 · √2 → 2¹ → 2: the same figure throughout, from the absorb to the bind.
        val beats = beats("val e = multiply(root(value=2,index=2), root(value=2,index=2));")
        val displays = (6..9).map { index -> WorldState.after(beats, index) }
        val figure = displays.map { state -> (state.arena + state.citizens).single() }

        assertEquals(listOf("√2 · √2", "2¹", "2", "2"), figure.map { it.display })
        assertEquals(listOf("real", "real", "natural", "natural"), figure.map { it.type.sourceName })
        assertEquals(1, figure.map { it.id }.distinct().size)
        assertEquals("e", figure.last().name)
    }

    @Test
    fun `a reference adds a copy and leaves the citizen standing`() {
        val beats = beats("val a = 3;\nval b = add(a, 1);")
        // After the copy steps in: the citizen at the edge, its copy in the arena.
        val state = WorldState.after(beats, 2)
        assertEquals(listOf("a"), state.citizens.map { it.name })
        assertEquals("a", state.arena.single().copyOf)
        assertEquals("3", state.arena.single().display)
        assertFalse(state.arena.single().id == state.citizens.single().id)

        val end = WorldState.after(beats, beats.lastIndex)
        assertEquals(listOf("a = 3 : natural", "b = 4 : natural"), end.citizens.map { it.toString() })
        assertTrue(end.arena.isEmpty())
    }

    @Test
    fun `a ghost takes in what it touches and is still the same figure`() {
        assertEquals(
            listOf(
                "[1] | ",
                "[1] [1] | ",
                "[1] [1] [0] | ",
                "[1] [1 / 0] | ",
                "[1] [undefined] | ",
                "[undefined] | ",
                " | i=undefined",
            ),
            story("val i = add(1, divide(1, 0));"),
        )

        val beats = beats("val i = add(1, divide(1, 0));")
        val ghost = WorldState.after(beats, 4).arena.last()
        assertTrue(ghost.isGhost)
        assertEquals("undefined(division_by_zero)", ghost.type.sourceName)
        // The id it had as `1 / 0` is the id it is named under.
        assertEquals(ghost.id, WorldState.after(beats, beats.lastIndex).citizens.single().id)
    }

    @Test
    fun `a ghost that takes in an operand is the very figure it already was`() {
        // Not a new figure with the old id: the same one, still a copy of what it was a copy of.
        val beats = beats("val i = divide(1, 0);\nval j = add(i, 1);")
        val world = WorldState()
        beats.take(7).forEach { world.apply(it.event) } // the copy of `i` and the `1` are standing in the arena
        val ghost = world.arena.first()
        assertEquals("i", ghost.copyOf)
        assertEquals(2, world.arena.size)

        world.apply(beats[7].event)
        assertSame(ghost, world.arena.single())
        assertEquals("i", ghost.copyOf)
        assertSame(ghost, world[ghost.id])
    }

    @Test
    fun `the world does what each event says and nothing it has to work out`() {
        // Events are plain data, so the world can be handed ones no evaluator would emit —
        // which is how to be sure it takes its lettering from the event and not from habit.
        val span = Span(1, 0, 1, 0)
        val natural = ComputedType.Numeric(TypeName.NATURAL)
        val real = ComputedType.Numeric(TypeName.REAL)

        val world = WorldState()
        world.apply(Event.Spawn(1, 0, "v1", "p", natural, span))
        world.apply(Event.Spawn(2, 0, "v2", "q", natural, span))

        // A result that is one of its own operands stays, re-lettered as the absorb says.
        world.apply(Event.Absorb(3, 0, listOf("v1", "v2"), "v1", Func.ADD, "p and q", real, null, null, span))
        assertEquals(listOf("p and q : real"), world.arena.map { it.toString() })

        // Events about a value that is not there change nothing, and are not an error.
        world.apply(Event.Simplify(4, 0, "v9", "v9", Rule.POW_ONE, "", "x", "y", natural, span))
        world.apply(Event.Undefined(5, 0, "v9", UndefinedReason.NARROWING, span))
        world.apply(Event.Bind(6, 0, "v9", "nobody", null, natural, span))
        assertEquals(listOf("p and q : real"), world.arena.map { it.toString() })
        assertTrue(world.citizens.isEmpty())

        // The brackets move the camera, not the cast.
        world.apply(Event.Begin(7, null, "declaration", span))
        world.apply(Event.End(7))
        assertEquals(1, world.arena.size)
    }

    @Test
    fun `a narrowing turns the value into a ghost where it stands`() {
        assertEquals(
            listOf("[3] | ", "[3] [5] | ", "[-2] | ", "[undefined] | ", " | k=undefined"),
            story("val k: natural = subtract(3, 5);"),
        )
    }

    @Test
    fun `the world is a function of the beat, so it can be scrubbed`() {
        // Rebuilt from zero each time, it comes out the same whichever way it is reached.
        val beats = beats(acceptance)
        for (index in beats.indices.reversed()) {
            val once = WorldState.after(beats, index)
            val again = WorldState.after(beats, index)
            assertEquals(once.arena.map { it.toString() }, again.arena.map { it.toString() })
            assertEquals(once.citizens.map { it.toString() }, again.citizens.map { it.toString() })
        }
        // And it matches applying the beats one after another.
        val running = WorldState()
        for (beat in beats) {
            running.apply(beat.event)
            assertEquals(
                WorldState.after(beats, beat.index).citizens.map { it.toString() },
                running.citizens.map { it.toString() },
            )
        }
    }

    @Test
    fun `the cast agrees with what the evaluator says the values are`() {
        // Nothing here but the event stream — and it is enough to end up knowing
        // everything the evaluator knows about each name.
        val programs = listOf(
            acceptance,
            "val m: integer = 3;\nval q: rational = m;\nval r: real = q;\nval n: natural = m;",
            "val i = add(1, divide(1, 0));\nval k: natural = subtract(3, 5);\nval j: integer = add(i, 1);",
            "val x = root(value=2, index=2);\nval y: rational = x;\nval z: real = multiply(x, x);",
        )
        for (program in programs) {
            val evaluation = evaluate(program)
            val beats = Timeline(evaluation.events).beats
            val end = WorldState.after(beats, beats.lastIndex)
            assertTrue(end.arena.isEmpty(), program)
            assertEquals(evaluation.names.map { it.name }, end.citizens.map { it.name }, program)
            assertEquals(evaluation.names.map { it.computedType }, end.citizens.map { it.type }, program)
            assertEquals(evaluation.names.map { it.declaredType }, end.citizens.map { it.declaredType }, program)
            assertEquals(evaluation.names.map { it.type }, end.citizens.map { it.nameType }, program)
        }
    }

    @Test
    fun `a citizen goes by its annotation and its value stays what it is`() {
        // §3: `val m: integer = 3` is an integer named m, holding a value that is a natural.
        val beats = beats("val m: integer = 3;\nval k: natural = subtract(3, 5);\nval f = 4;")
        val (m, k, f) = WorldState.after(beats, beats.lastIndex).citizens

        assertEquals("integer", m.nameType.sourceName)
        assertEquals("natural", m.type.sourceName)

        // A ghost is a ghost whatever it was declared as.
        assertEquals("undefined(narrowing)", k.nameType.sourceName)
        assertTrue(k.isGhost)

        // With no annotation the name's type is the value's.
        assertNull(f.declaredType)
        assertEquals("natural", f.nameType.sourceName)

        // Before it is named, a value has no annotation to go by.
        val unnamed = WorldState.after(beats, 0).arena.single()
        assertNull(unnamed.name)
        assertEquals(unnamed.type, unnamed.nameType)
    }
}
