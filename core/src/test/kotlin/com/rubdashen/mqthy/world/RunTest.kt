package com.rubdashen.mqthy.world

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §9.4 — one press of Run, and the re-run policy. */
class RunTest {

    private val sample = "val f = add(1, multiply(3, 4));"

    private fun arena(run: Run) = run.world.arena.map { it.display }

    @Test
    fun `a program runs, and is ready to play from the top`() {
        val run = Run(sample)
        assertNull(run.error)
        assertEquals(6, run.timeline.beats.size)
        assertTrue(run.timeline.isPlaying)
        assertEquals(0, run.timeline.shown?.index)
        assertEquals(listOf(sample), run.layout.lines)
    }

    @Test
    fun `text that is not a program is an error and nothing plays`() {
        // §5: a textual failure fails the compile. There is no value to animate.
        for (broken in listOf("val f = add(1, ;", "val f = g;", "val f = sqroot(2);", "val f = 3")) {
            val run = Run(broken)
            val error = checkNotNull(run.error) { "expected '$broken' not to compile" }
            assertTrue(error.message.isNotBlank())
            assertTrue(run.timeline.beats.isEmpty(), broken)
            assertFalse(run.timeline.isPlaying, broken)
            assertNull(run.timeline.shown)
            assertTrue(run.world.arena.isEmpty() && run.world.citizens.isEmpty())
            // The source is still there to be shown, with the error's place in it.
            assertEquals(broken, run.layout.lines.single())
        }
    }

    @Test
    fun `a mathematical failure is not an error, and plays like anything else`() {
        // §5, the other half: division by zero is a value.
        val run = Run("val i = divide(1, 0);")
        assertNull(run.error)
        val verbs = run.timeline.beats.map { narrate(it.event).verb }
        assertEquals(listOf("spawn", "spawn", "absorb", "undefined", "bind"), verbs)
    }

    @Test
    fun `the world follows the playhead, in both directions`() {
        val run = Run(sample)
        fun step() {
            run.timeline.stepForward()
            run.timeline.update(0.5f)
        }

        // While a beat is playing, the world is the one it is on its way to.
        assertEquals(listOf("1"), arena(run))
        run.timeline.update(1.0f) // two beats on, into the third
        assertEquals(listOf("1", "3", "4"), arena(run))

        // At rest before the first beat, nothing has happened.
        run.timeline.seek(0)
        run.timeline.pause()
        assertTrue(arena(run).isEmpty())

        step()
        assertEquals(listOf("1"), arena(run))
        repeat(3) { step() }
        assertEquals(listOf("1", "12"), arena(run))

        run.timeline.stepBack()
        run.timeline.stepBack()
        assertEquals(listOf("1", "3"), arena(run))

        run.timeline.seek(6)
        assertTrue(arena(run).isEmpty())
        assertEquals(listOf("f"), run.world.citizens.map { it.name })

        run.timeline.seek(0)
        assertTrue(arena(run).isEmpty())
        assertTrue(run.world.citizens.isEmpty())
    }

    @Test
    fun `the world after any number of beats can be asked for`() {
        val run = Run(sample)
        assertTrue(run.worldAfter(0).arena.isEmpty())
        assertEquals(listOf("1", "3"), run.worldAfter(2).arena.map { it.display })
        assertEquals(listOf("13"), run.worldAfter(5).arena.map { it.display })
        assertEquals(listOf("f"), run.worldAfter(6).citizens.map { it.name })
        // Past the end there is nothing more to happen.
        assertEquals(listOf("f"), run.worldAfter(99).citizens.map { it.name })
    }

    @Test
    fun `the world is only rebuilt when the beat changes`() {
        val run = Run(sample)
        val first = run.world
        run.timeline.update(0.2f) // still inside the first beat
        assertSame(first, run.world)
        run.timeline.update(0.4f)
        assertNotSame(first, run.world)

        // A beat is drawn from the world before it and the world after: both stay to hand.
        val before = run.worldAfter(1)
        val after = run.worldAfter(2)
        repeat(20) {
            assertSame(before, run.worldAfter(1))
            assertSame(after, run.worldAfter(2))
        }

        // Only a few are kept. One asked for long ago is built again, and comes out the same.
        val early = run.worldAfter(3)
        for (beats in listOf(0, 1, 2, 4, 5, 6)) run.worldAfter(beats)
        assertNotSame(early, run.worldAfter(3))
        assertEquals(early.arena.map { it.toString() }, run.worldAfter(3).arena.map { it.toString() })
    }

    @Test
    fun `when every beat has played, the last stays on show and the world is as it was left`() {
        val run = Run(sample)
        run.timeline.update(100f)
        assertEquals(5, run.timeline.shown?.index)
        assertEquals(1f, run.timeline.shownProgress)
        assertEquals(listOf("f = 13 : natural"), run.world.citizens.map { it.toString() })

        // One step back, and it is before the name was given.
        run.timeline.stepBack()
        assertEquals(4, run.timeline.shown?.index)
        assertEquals(listOf("13"), arena(run))
        assertTrue(run.world.citizens.isEmpty())
    }

    @Test
    fun `running again replays from zero and keeps the speed`() {
        val run = Run(sample)
        run.timeline.speed = 8
        run.timeline.update(0.2f)
        run.timeline.pause()

        val again = run.again("val g = 2;")
        assertEquals(0.0, again.timeline.position)
        assertTrue(again.timeline.isPlaying)
        assertEquals(8, again.timeline.speed)
        assertEquals(2, again.timeline.beats.size)
        assertEquals(listOf("2"), arena(again))

        // The run it came from is untouched: still where it was, still the old program.
        assertEquals(6, run.timeline.beats.size)
        assertFalse(run.timeline.isPlaying)
    }

    @Test
    fun `running again after an error, and into one`() {
        val broken = Run("val f = ;")
        val fixed = broken.again(sample)
        assertNull(fixed.error)
        assertEquals(6, fixed.timeline.beats.size)

        val brokenAgain = fixed.again("val f = ;")
        assertTrue(brokenAgain.error != null)
        assertTrue(brokenAgain.timeline.beats.isEmpty())
    }

    @Test
    fun `a custom beat length carries through a re-run`() {
        val run = Run(sample, PlaybackConfig(secondsPerBeat = 2f, speeds = listOf(1, 4)))
        run.timeline.speed = 4
        val again = run.again(sample)
        assertEquals(2f, again.timeline.config.secondsPerBeat)
        assertEquals(4, again.timeline.speed)
    }

    @Test
    fun `playback can be put into words`() {
        val run = Run(sample)
        run.timeline.update(1.75f)
        run.timeline.pause()

        val lines = run.describe().lines()
        assertEquals("beat: 4 of 6 | position: 3.500 | paused | speed: 1", lines[0])
        assertEquals("arena: 1 : natural | 12 : natural", lines[1])
        assertEquals("citizens: ", lines[2])
        assertEquals("saying: absorb: multiply → 12", lines[3])
        assertTrue("in: declaration > add > multiply" in lines)
        assertTrue("span: multiply(3, 4)" in lines)

        run.timeline.update(0f)
        run.timeline.seek(6)
        assertEquals("beat: 6 of 6 | position: 6.000 | done | speed: 1", run.describe().lines()[0])
        assertEquals("citizens: f = 13 : natural", run.describe().lines()[2])

        // At rest before the first beat there is no beat to speak of, and nobody about.
        run.timeline.seek(0)
        assertEquals(
            listOf("beat: 0 of 6 | position: 0.000 | paused | speed: 1", "arena: ", "citizens: ", ""),
            run.describe().lines(),
        )

        val broken = Run("val f = ;")
        assertTrue(broken.describe().lines()[0].startsWith("beat: none | position: 0.000 | done"))
        assertTrue(broken.describe().contains("error: 1:8: "))
    }
}
