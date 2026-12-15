package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.Event
import com.rubdashen.mqthy.Span
import com.rubdashen.mqthy.evaluate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** README §9.4 — the beat clock and the speed control. No window, no GL. */
class TimelineTest {

    private val sample = "val f = add(1, multiply(3, 4));"

    private fun timeline(source: String = sample, config: PlaybackConfig = PlaybackConfig()) =
        Timeline(evaluate(source).events, config)

    private fun verbs(timeline: Timeline) = timeline.beats.map { narrate(it.event).verb }

    @Test
    fun `a beat is one event, not one node`() {
        // §9.4's own example: spawn 1 · spawn 3 · spawn 4 · absorb · absorb · bind. Six.
        val timeline = timeline()
        assertEquals(listOf("spawn", "spawn", "spawn", "absorb", "absorb", "bind"), verbs(timeline))
        assertEquals((0..5).toList(), timeline.beats.map { it.index })
    }

    @Test
    fun `the defaults are half a second a beat, at one two and eight times`() {
        val config = PlaybackConfig()
        assertEquals(0.5f, config.secondsPerBeat)
        assertEquals(listOf(1, 2, 8), config.speeds)
        assertEquals(1, timeline().speed)
    }

    @Test
    fun `playback starts on the first beat, playing`() {
        val timeline = timeline()
        assertTrue(timeline.isPlaying)
        assertEquals(0, timeline.index)
        assertEquals(0f, timeline.progress)
        assertFalse(timeline.isFinished)
    }

    @Test
    fun `half a second moves on one beat`() {
        val timeline = timeline()
        timeline.update(0.25f)
        assertEquals(0, timeline.index)
        assertEquals(0.5f, timeline.progress, 1e-6f)

        timeline.update(0.25f)
        assertEquals(1, timeline.index)
        assertEquals(0f, timeline.progress, 1e-6f)

        timeline.update(1.0f)
        assertEquals(3, timeline.index)
    }

    @Test
    fun `speed multiplies the clock and nothing else`() {
        for ((speed, expected) in listOf(1 to 1, 2 to 2, 8 to 5)) {
            val timeline = timeline()
            timeline.speed = speed
            timeline.update(0.5f)
            // One beat's worth of time at 1×; at 8× that is past the end of six beats.
            assertEquals(expected, timeline.index, "at $speed×")
        }
        assertThrows<IllegalArgumentException> { timeline().speed = 3 }
    }

    @Test
    fun `the speed control cycles`() {
        val timeline = timeline()
        val seen = (1..4).map { timeline.cycleSpeed(); timeline.speed }
        assertEquals(listOf(2, 8, 1, 2), seen)
    }

    @Test
    fun `one long frame can cross several beats`() {
        val timeline = timeline()
        timeline.update(1.3f)
        assertEquals(2, timeline.index)
        assertEquals(0.6f, timeline.progress, 1e-5f)
    }

    @Test
    fun `playback stops at the end and stays on the last beat`() {
        val timeline = timeline()
        timeline.update(100f)
        assertTrue(timeline.isFinished)
        assertFalse(timeline.isPlaying)
        assertEquals(5, timeline.index)
        assertEquals(1f, timeline.progress)

        // More time changes nothing.
        timeline.update(100f)
        assertEquals(6.0, timeline.position)
    }

    @Test
    fun `pausing freezes the clock`() {
        val timeline = timeline()
        timeline.update(0.6f)
        timeline.pause()
        val frozen = timeline.position
        timeline.update(5f)
        assertEquals(frozen, timeline.position)

        timeline.toggle()
        assertTrue(timeline.isPlaying)
        timeline.update(0.5f)
        assertEquals(frozen + 1.0, timeline.position, 1e-9)
    }

    @Test
    fun `a step forward plays one beat out and stops`() {
        val timeline = timeline()
        timeline.pause()

        // A step is watched: it takes the beat its half second, and no longer.
        timeline.stepForward()
        assertTrue(timeline.isPlaying)
        assertEquals(0.0, timeline.position)
        timeline.update(0.3f)
        assertEquals(0.6, timeline.position, 1e-6)
        assertTrue(timeline.isPlaying)
        timeline.update(0.3f)
        assertEquals(1.0, timeline.position)
        assertFalse(timeline.isPlaying)

        // More time does not carry it past the beat it stepped to.
        timeline.update(5f)
        assertEquals(1.0, timeline.position)
    }

    @Test
    fun `a step forward from the middle of a beat finishes that beat`() {
        val timeline = timeline()
        timeline.update(0.7f) // 1.4 beats in, playing

        timeline.stepForward()
        timeline.update(10f)
        assertEquals(2.0, timeline.position)
        assertFalse(timeline.isPlaying)
    }

    @Test
    fun `stepping again before a step is over lands on beats all the same`() {
        val timeline = timeline()
        timeline.pause()

        // Three quick taps: three beats, the first two finished on the spot.
        repeat(3) { timeline.stepForward() }
        assertEquals(2.0, timeline.position)
        timeline.update(10f)
        assertEquals(3.0, timeline.position)

        repeat(10) { timeline.stepForward() }
        timeline.update(10f)
        assertEquals(6.0, timeline.position)
        assertTrue(timeline.isFinished)
        assertFalse(timeline.isPlaying)

        // At the end there is nowhere to step to.
        timeline.stepForward()
        assertFalse(timeline.isPlaying)
        assertEquals(6.0, timeline.position)
    }

    @Test
    fun `a step back is taken at once`() {
        val timeline = timeline()
        timeline.seek(3)
        timeline.pause()

        // From rest it goes back one beat...
        timeline.stepBack()
        assertEquals(2.0, timeline.position)
        assertFalse(timeline.isPlaying)

        // ...and from the middle of a beat, to before that beat began.
        timeline.play()
        timeline.update(0.2f)
        timeline.stepBack()
        assertEquals(2.0, timeline.position)
        assertFalse(timeline.isPlaying)

        repeat(10) { timeline.stepBack() }
        assertEquals(0.0, timeline.position)
    }

    @Test
    fun `playing, pausing or stepping back calls off a step under way`() {
        // A step to the end of the first beat, a fifth of the way there.
        fun stepping(): Timeline = timeline().also {
            it.pause()
            it.stepForward()
            it.update(0.1f)
        }

        // Played instead: nothing is left over to stop it short of the end.
        stepping().let {
            it.play()
            it.update(100f)
            assertTrue(it.isFinished)
        }
        // Paused part-way, and stepped again: the new step starts from where it was paused.
        stepping().let {
            it.pause()
            assertEquals(0.2, it.position, 1e-6)
            it.stepForward()
            assertEquals(0.2, it.position, 1e-6)
            it.update(100f)
            assertEquals(1.0, it.position)
        }
        // Stepped back: it is before the beat again, and a new step does not jump ahead.
        stepping().let {
            it.stepBack()
            it.stepForward()
            assertEquals(0.0, it.position)
        }
        // Scrubbed elsewhere: it rests there, and steps on from there when asked.
        stepping().let {
            it.seek(4)
            assertTrue(it.isAtRest)
            it.update(100f)
            assertEquals(4.0, it.position)
            it.stepForward()
            assertEquals(4.0, it.position)
            it.update(100f)
            assertEquals(5.0, it.position)
        }
        // Restarted: it plays from the top, all the way.
        stepping().let {
            it.restart()
            it.update(100f)
            assertTrue(it.isFinished)
        }

        // Scrubbing while simply playing does not stop playback.
        val playing = timeline()
        playing.seek(2)
        assertTrue(playing.isPlaying)
        playing.update(0.5f)
        assertEquals(3.0, playing.position, 1e-6)
    }

    @Test
    fun `at rest, the beat on show is the one that has just finished`() {
        val timeline = timeline()

        // Playing: the beat on show is the one in progress.
        assertFalse(timeline.isAtRest)
        assertEquals(0, timeline.shown?.index)
        assertEquals(0f, timeline.shownProgress)
        timeline.update(0.7f)
        assertEquals(1, timeline.shown?.index)
        assertEquals(0.4f, timeline.shownProgress, 1e-5f)

        // Frozen part-way: still that one, where it was stopped.
        timeline.pause()
        assertFalse(timeline.isAtRest)
        assertEquals(1, timeline.shown?.index)
        assertEquals(0.4f, timeline.shownProgress, 1e-5f)

        // Stepped to its end: at rest, and it is the finished beat that is on show, complete.
        timeline.stepForward()
        timeline.update(1f)
        assertTrue(timeline.isAtRest)
        assertEquals(2.0, timeline.position)
        assertEquals(1, timeline.shown?.index)
        assertEquals(1f, timeline.shownProgress)
        // The playhead itself is already at the next beat.
        assertEquals(2, timeline.index)

        // Before anything has happened there is nothing to show.
        timeline.seek(0)
        assertTrue(timeline.isAtRest)
        assertNull(timeline.shown)

        // After everything has, it is the last beat.
        timeline.seek(6)
        assertTrue(timeline.isAtRest)
        assertEquals(5, timeline.shown?.index)
        assertEquals(1f, timeline.shownProgress)
    }

    @Test
    fun `stepping through shows every beat once, complete`() {
        val timeline = timeline()
        timeline.pause()
        val seen = ArrayList<Int?>()
        repeat(6) {
            timeline.stepForward()
            timeline.update(0.5f)
            assertTrue(timeline.isAtRest)
            seen += timeline.shown?.index
        }
        assertEquals(listOf<Int?>(0, 1, 2, 3, 4, 5), seen)

        // And back again, one beat at a time, down to nothing.
        seen.clear()
        repeat(6) {
            timeline.stepBack()
            seen += timeline.shown?.index
        }
        assertEquals(listOf(4, 3, 2, 1, 0, null), seen)
    }

    @Test
    fun `scrubbing goes straight to a beat`() {
        val timeline = timeline()
        timeline.seek(4)
        assertEquals(4, timeline.index)
        assertEquals(0f, timeline.progress)

        timeline.seek(-3)
        assertEquals(0.0, timeline.position)
        timeline.seek(99)
        assertTrue(timeline.isFinished)
    }

    @Test
    fun `playing from the end starts again from the top`() {
        // §9.4's re-run policy, in miniature: replay from zero.
        val timeline = timeline()
        timeline.update(100f)
        timeline.toggle()
        assertTrue(timeline.isPlaying)
        assertEquals(0.0, timeline.position)

        timeline.update(0.9f)
        timeline.restart()
        assertEquals(0.0, timeline.position)
        assertTrue(timeline.isPlaying)
    }

    @Test
    fun `a custom beat length is honoured`() {
        val timeline = timeline(config = PlaybackConfig(secondsPerBeat = 2f, speeds = listOf(1, 4)))
        timeline.update(3f)
        assertEquals(1, timeline.index)
        assertEquals(0.5f, timeline.progress, 1e-6f)

        timeline.cycleSpeed()
        assertEquals(4, timeline.speed)
        assertThrows<IllegalArgumentException> { PlaybackConfig(secondsPerBeat = 0f) }
        assertThrows<IllegalArgumentException> { PlaybackConfig(speeds = emptyList()) }
    }

    @Test
    fun `an empty program is an empty timeline that never plays`() {
        val timeline = timeline("")
        assertTrue(timeline.beats.isEmpty())
        assertFalse(timeline.isPlaying)
        assertEquals(-1, timeline.index)
        assertNull(timeline.current)

        timeline.update(1f)
        timeline.toggle()
        timeline.stepForward()
        timeline.stepBack()
        assertEquals(0.0, timeline.position)
        assertFalse(timeline.isPlaying)
    }

    @Test
    fun `each beat knows the frame it happens in`() {
        // §9.4: the camera focus follows the active BEGIN/END span.
        val timeline = timeline()
        assertEquals(
            listOf("add", "multiply", "multiply", "multiply", "add", "declaration"),
            timeline.beats.map { it.frame.nodeKind },
        )
        assertTrue(timeline.beats.all { it.declaration.nodeKind == "declaration" })

        fun text(span: Span) = sample.substring(span.offset, span.offset + span.length)

        // What the editor highlights is the beat's own span; what the camera frames is wider.
        val absorb = timeline.beats[3]
        assertEquals("multiply(3, 4)", text(absorb.span))
        val spawn = timeline.beats[1]
        assertEquals("3", text(spawn.span))
        assertEquals("multiply(3, 4)", text(spawn.frame.span))
        assertEquals(sample, text(spawn.declaration.span))
    }

    @Test
    fun `each beat knows every frame that is open around it`() {
        // §8: events are nested, not flat. The nesting is what a beat is *in*.
        val timeline = timeline()
        assertEquals(
            listOf(
                "declaration > add",
                "declaration > add > multiply",
                "declaration > add > multiply",
                "declaration > add > multiply",
                "declaration > add",
                "declaration",
            ),
            timeline.beats.map { beat -> beat.path.joinToString(" > ") { it.nodeKind } },
        )
        for (beat in timeline.beats) {
            assertEquals(beat.path.first(), beat.declaration)
            assertEquals(beat.path.last(), beat.frame)
            // Each frame is the child of the one before it.
            assertNull(beat.path.first().parentId)
            beat.path.zipWithNext { outer, inner -> assertEquals(outer.id, inner.parentId) }
        }
    }

    @Test
    fun `a frame lasts as long as the beats inside it`() {
        val timeline = timeline()
        val frames = timeline.beats.flatMap { it.path }.distinct().associateBy { it.nodeKind }

        assertEquals(0..5, timeline.extent(frames.getValue("declaration")))
        assertEquals(0..4, timeline.extent(frames.getValue("add")))
        assertEquals(1..3, timeline.extent(frames.getValue("multiply")))

        // Every beat lies inside the extent of every frame on its path, and of no other.
        for (beat in timeline.beats) {
            for (frame in frames.values) {
                val inside = beat.index in timeline.extent(frame)
                assertEquals(frame in beat.path, inside, "beat ${beat.index} in ${frame.nodeKind}")
            }
        }

        // A frame from some other run has no beats here.
        val stranger = Timeline(evaluate("val a = 1;\nval b = 2;").events).beats.last().declaration
        assertTrue(timeline.extent(stranger).isEmpty())
    }

    @Test
    fun `each beat knows the value it happens to`() {
        // spawn 1 · spawn 3 · spawn 4 · absorb → 12 · absorb → 13 · bind f
        val timeline = timeline()
        assertEquals(listOf("v1", "v2", "v3", "v4", "v5", "v5"), timeline.beats.map { it.subject })

        // A rewrite chain is one value throughout, from the absorb to the bind.
        val chain = timeline("val e = multiply(root(value=2,index=2), root(value=2,index=2));")
        assertEquals(1, chain.beats.drop(6).map { it.subject }.distinct().size)
        assertEquals(listOf("absorb", "simplify", "simplify", "bind"), verbs(chain).drop(6))
    }

    @Test
    fun `each declaration is its own top-level frame`() {
        val timeline = timeline("val a = 1;\nval b = add(a, 2);")
        assertEquals(listOf(1, 1, 2, 2, 2, 2), timeline.beats.map { it.declaration.span.line })
        assertEquals(2, timeline.beats.map { it.declaration.id }.distinct().size)
    }

    @Test
    fun `the acceptance program is seventeen beats`() {
        val timeline = timeline(
            "val a: natural = 3;\nval b: integer = -4;\nval c: rational = 0.5;\n" +
                "val e = multiply(root(value=2, index=2), root(value=2, index=2));",
        )
        assertEquals(17, timeline.beats.size)
        // At the default half second a beat, that is eight and a half seconds.
        timeline.update(8.4f)
        assertFalse(timeline.isFinished)
        timeline.update(0.2f)
        assertTrue(timeline.isFinished)
        assertTrue(timeline.beats.last().event is Event.Bind)
    }
}
