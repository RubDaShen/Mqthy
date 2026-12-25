package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.Event
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Random
import kotlin.math.abs

/**
 * README §9.2 — the four animations, as numbers: where every figure is at a given
 * instant of a given beat. No window is needed to ask.
 */
class ChoreographyTest {

    private val staging = Staging(width = 1280f, height = 330f, cell = 28f, captionCell = 9f)

    private val sample = "val f = add(1, multiply(3, 4));"
    private val acceptance =
        "val a: natural = 3;\nval b: integer = -4;\nval c: rational = 0.5;\n" +
            "val e = multiply(root(value=2, index=2), root(value=2, index=2));"
    private val ghosts = "val i = add(1, divide(1, 0));\nval k: natural = subtract(3, 5);\nval j: integer = add(i, 1);"
    private val references = "val a = 3;\nval b = add(a, a);\nval c = multiply(b, negate(a));"
    private val programs = listOf(sample, acceptance, ghosts, references)

    /** The stage [progress] of the way through beat [beat], playing; or at rest before it when [progress] is `null`. */
    private fun scene(run: Run, beat: Int, progress: Float?, ambient: Float = 0f): Scene {
        run.timeline.seek(beat)
        run.timeline.pause()
        if (progress != null) {
            run.timeline.play()
            run.timeline.update(progress * run.timeline.config.secondsPerBeat)
        }
        return Choreographer.scene(run, staging, ambient)
    }

    /** The stage at rest once [beats] beats have happened. */
    private fun rest(run: Run, beats: Int, ambient: Float = 0f): Scene = scene(run, beats, null, ambient)

    private fun verbs(run: Run) = run.timeline.beats.map { narrate(it.event).verb }

    private fun assertSame(expected: Scene, actual: Scene, tolerance: Float, context: String) {
        val cast = expected.poses.map { it.id }.sorted()
        assertEquals(cast, actual.poses.map { it.id }.sorted(), "$context: who is on stage")
        for (want in expected.poses) {
            val got = actual[want.id]!!
            val who = "$context: ${want.id}"
            assertEquals(want.label, got.label, who)
            assertEquals(want.caption, got.caption, who)
            assertEquals(want.x, got.x, tolerance, "$who x")
            assertEquals(want.y, got.y, tolerance, "$who y")
            assertEquals(want.lift, got.lift, tolerance, "$who lift")
            assertEquals(want.scale, got.scale, tolerance / 50f, "$who scale")
            assertEquals(want.squash, got.squash, tolerance / 50f, "$who squash")
            assertEquals(want.flip, got.flip, tolerance / 50f, "$who flip")
            assertEquals(0f, abs(want.turn - got.turn) % 360f, tolerance, "$who turn")
            assertEquals(want.alpha, got.alpha, tolerance / 50f, "$who alpha")
            assertEquals(want.captionAlpha, got.captionAlpha, tolerance / 50f, "$who caption")
            assertEquals(want.named, got.named, tolerance / 50f, "$who named")
            assertEquals(want.ghost, got.ghost, tolerance / 50f, "$who ghost")
            assertEquals(want.lean, got.lean, tolerance / 50f, "$who lean")
        }
    }

    // --------------------------------------------------------------- at rest

    @Test
    fun `before anything has happened the stage is empty`() {
        val run = Run(acceptance)
        val scene = rest(run, 0)
        assertTrue(scene.poses.isEmpty())
        assertTrue(scene.effects.isEmpty())
        assertNull(scene.beat)
        assertEquals(0f, scene.shake)
    }

    @Test
    fun `at rest everyone stands where the staging puts them, and nothing is in the air`() {
        for (program in programs) {
            val run = Run(program)
            for (beats in 0..run.timeline.beats.size) {
                val scene = rest(run, beats)
                val world = run.worldAfter(beats)
                val arrangement = staging.arrange(world)
                assertEquals((world.citizens + world.arena).map { it.id }, scene.poses.map { it.id })
                assertTrue(scene.effects.isEmpty())
                assertEquals(0f, scene.shake)

                for (figure in world.citizens + world.arena) {
                    val pose = scene[figure.id]!!
                    val spot = arrangement[figure.id]!!
                    assertEquals(lettering(figure).label, pose.label)
                    // A ghost drifts a little about its place; everyone else is on theirs.
                    assertEquals(spot.x, pose.x, if (figure.isGhost) 2f else 1e-3f)
                    assertEquals(spot.y, pose.y)
                    assertEquals(spot.scale, pose.scale)
                    assertEquals(1f, pose.alpha)
                    assertEquals(1f, pose.flip)
                    assertEquals(0f, pose.turn)
                    assertEquals(if (figure.isCitizen) 1f else 0f, pose.named)
                    assertEquals(if (figure.isGhost) 1f else 0f, pose.ghost)
                    // Only a ghost is off the floor: it does not stand on anything (§5).
                    if (!figure.isGhost) assertEquals(0f, pose.lift, 1e-4f)
                }
            }
        }
    }

    // ------------------------------------------------------------- continuity

    @Test
    fun `every beat starts exactly where the one before it ended`() {
        // Nothing may pop: the first instant of a beat is the world at rest before it.
        for (program in programs) {
            val run = Run(program)
            for (beat in run.timeline.beats.indices) {
                assertSame(rest(run, beat), scene(run, beat, 0f), 1e-3f, "start of beat $beat of\n$program")
            }
        }
    }

    @Test
    fun `every beat ends on the world at rest after it`() {
        for (program in programs) {
            val run = Run(program)
            for (beat in run.timeline.beats.indices) {
                assertSame(rest(run, beat + 1), scene(run, beat, 0.9999f), 0.6f, "end of beat $beat of\n$program")
            }
        }
    }

    @Test
    fun `within a beat nobody jumps, except on the frame something hits something`() {
        // A sixtieth of a beat at a time: nothing but an impact moves a figure further than that allows.
        for (program in programs) {
            val run = Run(program)
            for (beat in run.timeline.beats.indices) {
                var last = scene(run, beat, 0f)
                for (step in 1..240) {
                    val now = scene(run, beat, step / 240f * 0.9999f)
                    for (pose in now.poses) {
                        val was = last[pose.id] ?: continue
                        val context = "beat $beat step $step of ${pose.id} in\n$program"
                        assertTrue(abs(pose.x - was.x) < 14f, "$context: x jumps from ${was.x} to ${pose.x}")
                        assertTrue(abs(pose.y + pose.lift - was.y - was.lift) < 14f, "$context: height jumps")
                        assertTrue(abs(pose.alpha - was.alpha) < 0.2f, "$context: alpha jumps")
                        assertTrue(abs(pose.scale - was.scale) < 0.12f, "$context: scale jumps")
                    }
                    last = now
                }
            }
        }
    }

    @Test
    fun `a scene depends on nothing but where playback is and what time it is`() {
        val run = Run(acceptance)
        val forwards = (0 until 17).map { scene(run, it, 0.37f, ambient = 2.5f) }
        // Asked for in another order — backwards, as scrubbing would — every one is the same.
        for (beat in 16 downTo 0) {
            assertSame(forwards[beat], scene(run, beat, 0.37f, ambient = 2.5f), 0f, "beat $beat again")
        }
        // A second run of the same program plays the same.
        val again = Run(acceptance)
        for (beat in 0 until 17) {
            assertSame(forwards[beat], scene(again, beat, 0.37f, ambient = 2.5f), 0f, "beat $beat, another run")
        }
    }

    // ------------------------------------------------------------------ spawn

    @Test
    fun `a spawn throws the value in from the open side, and it strides to its place`() {
        val run = Run(sample) // spawn 1 · spawn 3 · spawn 4 · absorb · absorb · bind
        val spot = staging.arrange(run.worldAfter(1))["v1"]!!

        // Not there yet; then above the top of the stage, and falling; then on the floor.
        assertNull(scene(run, 0, 0f)["v1"])
        val falling = listOf(0.05f, 0.12f, 0.19f, 0.26f, 0.32f).map { scene(run, 0, it)["v1"]!! }
        val heights = falling.map { it.lift }
        assertTrue(heights.first() > staging.height - spot.y, "it starts below the top of the stage: $heights")
        assertEquals(heights.sortedDescending(), heights)
        assertEquals(0f, heights.last())
        // Falling, it gathers speed.
        assertTrue(heights[0] - heights[1] < heights[1] - heights[2])
        assertTrue(heights[1] - heights[2] < heights[2] - heights[3])
        // It comes down at a slant, from the right: the one side nobody is standing on...
        assertEquals(falling.map { it.x }.sortedDescending(), falling.map { it.x })
        assertTrue(falling.first().x > spot.x + 2f * Build.BODY)
        // ...and leaves a trail in the air behind it.
        assertTrue(scene(run, 0, 0.25f).trails.count { it.id == "v1" } >= 2)

        // It finds the floor a stride short of its place, tipped back as far as it goes.
        // Going left, that is clockwise: it is the leading edge that comes up.
        val touched = falling.last()
        assertTrue(touched.x > spot.x + 0.5f * Build.BODY, "it comes straight down on its place: ${touched.x}")
        assertTrue(touched.turn < -25f, "it comes down upright: ${touched.turn}")

        // From there it goes to its place in one stride: off the floor, and still tipped back.
        val striding = scene(run, 0, 0.53f)["v1"]!!
        assertTrue(striding.lift > 10f)
        assertTrue(striding.x > spot.x && striding.x < touched.x)
        assertTrue(striding.turn < -15f && striding.turn > touched.turn, "there is no swing in it: ${striding.turn}")

        // It comes down on its place with some of that left, rocks upright, and is still.
        val down = scene(run, 0, 0.73f)["v1"]!!
        assertEquals(spot.x, down.x, 1e-3f)
        assertEquals(0f, down.lift, 1e-3f)
        assertTrue(down.turn < -5f && down.turn > striding.turn, "it lands as tipped as it flew: ${down.turn}")
        val standing = scene(run, 0, 0.95f)
        assertEquals(0f, standing["v1"]!!.turn, 1e-3f)
        assertTrue(standing.trails.isEmpty())

        // It is stiff: nothing in all that squashes it or draws it out.
        for (progress in listOf(0.2f, 0.32f, 0.53f, 0.73f)) {
            assertTrue(abs(scene(run, 0, progress)["v1"]!!.squash) < 0.03f, "it is squashed at $progress")
        }

        // Where it first came down is marked, and the stage feels it.
        val marks = scene(run, 0, 0.4f)
        assertTrue(marks.effects.any { it is Effect.Ring && it.flatten < 1f })
        assertTrue(marks.effects.count { it is Effect.Speck && it.ink == Ink.DUST } >= 4)
        assertTrue(marks.shake > 0f)
        assertEquals(0f, scene(run, 0, 0.2f).shake)
    }

    @Test
    fun `a long word tips less than a single letter does`() {
        // Tipped as far as a digit is, the far end of six of them would be up over everyone's head.
        fun tipped(program: String) = abs(scene(Run(program), 0, 0.32f)["v1"]!!.turn)
        val one = tipped("val f = 3;")
        val six = tipped("val f = 100000;")
        assertTrue(one > 25f)
        assertTrue(six > 5f && six < one / 2f, "six digits tip $six")
    }

    @Test
    fun `those already there look at a newcomer, and hop aside for it`() {
        val run = Run(sample)
        val before = staging.arrange(run.worldAfter(1))["v1"]!!.x
        val after = staging.arrange(run.worldAfter(2))["v1"]!!.x
        assertTrue(after < before)

        val path = listOf(0f, 0.1f, 0.2f, 0.3f, 0.44f, 0.6f, 0.9f).map { scene(run, 1, it)["v1"]!!.x }
        assertEquals(before, path.first())
        assertEquals(path.sortedDescending(), path)
        assertEquals(after, path.last(), 1e-3f)
        // It is out of the way before the newcomer is down.
        assertEquals(after, scene(run, 1, 0.47f)["v1"]!!.x, 0.5f)

        // It goes in one hop, and upright: it is only making room, and it has not far to go.
        val hopping = (15..43).map { scene(run, 1, it / 100f)["v1"]!! }
        assertTrue(hopping.maxOf { it.lift } > 10f)
        assertTrue(hopping.all { it.turn == 0f }, "there is a swing in it")

        // It looks at whoever is coming, the top of it leant that way — to the right, where
        // a newcomer always is — and so does everyone else who is waiting.
        assertTrue(scene(run, 1, 0.5f)["v1"]!!.lean > 0.25f)
        val watching = scene(run, 2, 0.5f)
        assertTrue(watching["v1"]!!.lean > 0.25f && watching["v2"]!!.lean > 0.25f)
    }

    @Test
    fun `a reference steps out of the citizen, and the citizen stays where it is`() {
        val run = Run(references) // val a = 3; then b = add(a, a): beat 2 spawns a copy of a
        assertEquals("spawn", verbs(run)[2])
        val citizen = staging.arrange(run.worldAfter(3))["v1"]!!
        val place = staging.arrange(run.worldAfter(3))["v2"]!!

        // It starts where the citizen stands, at the citizen's size and in the citizen's colour...
        val leaving = scene(run, 2, 0.065f)["v2"]!!
        assertEquals(citizen.x, leaving.x, 2f)
        assertEquals(citizen.y, leaving.y, 2f)
        assertEquals(citizen.scale, leaving.scale, 0.02f)
        assertEquals(1f, leaving.named)
        // ...wearing the value, not the name: it is a copy of what `a` holds.
        assertEquals("3", leaving.label)

        // It goes up in one leap, tipped back as anything going a long way is, growing as it comes...
        val over = scene(run, 2, 0.34f)["v2"]!!
        assertTrue(over.lift > 15f)
        assertTrue(over.y > citizen.y && over.y < place.y)
        assertTrue(abs(over.turn) > 15f, "there is no swing in it: ${over.turn}")
        assertTrue(over.scale > citizen.scale && over.scale < place.scale)
        assertTrue(over.named > 0f && over.named < 1f)

        // ...and lands in the arena, a plain value.
        val landed = scene(run, 2, 0.97f)["v2"]!!
        assertEquals(place.x, landed.x, 0.5f)
        assertEquals(place.y, landed.y, 0.5f)
        assertEquals(0f, landed.named)
        assertEquals(0f, landed.lift, 0.5f)

        // The citizen never moves from its place, and is still wearing its name.
        for (progress in listOf(0f, 0.2f, 0.5f, 0.9f)) {
            val original = scene(run, 2, progress)["v1"]!!
            assertEquals("a", original.label)
            assertEquals(citizen.y, original.y)
            assertEquals(1f, original.named)
            assertEquals(1f, original.alpha)
        }
    }

    // ----------------------------------------------------------------- absorb

    @Test
    fun `an absorb brings the operands together, and the result comes out of where they met`() {
        val run = Run(sample)
        assertEquals("absorb", verbs(run)[3]) // 3 and 4 become 12
        val three = staging.arrange(run.worldAfter(3))["v2"]!!
        val four = staging.arrange(run.worldAfter(3))["v3"]!!
        val meet = (three.x + four.x) / 2f

        // They eye each other and draw back first, and then they charge: each with its
        // leading edge up, which is one way about for one of them and the other for the other.
        val gathered = scene(run, 3, 0.11f)
        assertTrue(gathered["v2"]!!.x < three.x)
        assertTrue(gathered["v3"]!!.x > four.x)
        assertTrue(gathered["v2"]!!.lean > 0.25f && gathered["v3"]!!.lean < -0.25f)
        val charging = scene(run, 3, 0.4f)
        assertTrue(charging["v2"]!!.turn > 10f && charging["v3"]!!.turn < -10f)
        val gaps = listOf(0.14f, 0.24f, 0.34f, 0.4399f).map { scene(run, 3, it).let { s -> s["v3"]!!.x - s["v2"]!!.x } }
        assertEquals(gaps.sortedDescending(), gaps)
        // A charge gathers speed: more ground is covered late than early.
        assertTrue(gaps[0] - gaps[1] < gaps[2] - gaps[3])
        // When they meet they are touching — one character's width between their middles —
        // and not standing on each other.
        assertEquals(staging.cell, gaps.last(), 0.5f)
        // Moving that fast, each leaves a trail; standing still, before, neither did.
        assertEquals(setOf("v2", "v3"), scene(run, 3, 0.42f).trails.map { it.id }.toSet())
        assertTrue(scene(run, 3, 0.42f).trails.all { it.alpha < 0.4f && it.captionAlpha == 0f })
        assertTrue(scene(run, 3, 0.05f).trails.isEmpty())

        // The one that was there already, and is not part of this, has not moved.
        assertEquals(staging.arrange(run.worldAfter(3))["v1"]!!.x, scene(run, 3, 0.4f)["v1"]!!.x)

        // Then they are gone, and the result is there instead, coming out of the same place.
        val burst = scene(run, 3, 0.51f)
        assertNull(burst["v2"])
        assertNull(burst["v3"])
        val result = burst["v4"]!!
        assertEquals("12", result.label)
        assertEquals(meet, result.x, 1.5f)
        assertTrue(result.lift > 0f)
        assertTrue(result.scale < 1f)

        // It overshoots its size on the way out, and settles.
        assertTrue((60..75).any { scene(run, 3, it / 100f)["v4"]!!.scale > 1.02f })
        assertEquals(1f, scene(run, 3, 0.99f)["v4"]!!.scale, 0.01f)
    }

    @Test
    fun `the result comes out where they met, and then goes to its own place`() {
        // A narrow operand and a wide one: half way between them is not the middle of the stage.
        val run = Run("val f = multiply(3, 100000);")
        val before = staging.arrange(run.worldAfter(2))
        val meet = (before["v1"]!!.x + before["v2"]!!.x) / 2f
        val place = staging.arrange(run.worldAfter(3))["v3"]!!.x
        assertEquals(640f, place)
        assertTrue(abs(meet - place) > 20f)

        assertEquals(meet, scene(run, 2, 0.47f)["v3"]!!.x, 0.01f)
        val way = listOf(0.5f, 0.6f, 0.7f, 0.8f, 0.88f).map { scene(run, 2, it)["v3"]!!.x }
        assertEquals(way.sorted(), way)
        assertEquals(meet, way.first(), 0.01f)
        assertEquals(place, way.last(), 0.01f)

        // It had less than a stride to go, and a hop that short has no swing in it.
        assertTrue((50..80).all { scene(run, 2, it / 100f)["v3"]!!.turn == 0f })

        // The wide one has further to come, and each stops at its own edge of the meeting place.
        val meeting = scene(run, 2, 0.4399f)
        assertEquals(meet - staging.cell / 2f, meeting["v1"]!!.x, 0.5f)
        assertEquals(meet + 3f * staging.cell, meeting["v2"]!!.x, 0.5f)
    }

    @Test
    fun `the moment they meet is marked with light, a ring, sparks and the operator's sign`() {
        val run = Run(sample)
        val meeting = scene(run, 3, 0.5f)
        // White light at the middle, and the colour of the beat around it.
        val flashes = meeting.effects.filterIsInstance<Effect.Flash>()
        assertEquals(setOf(Ink.LIGHT, Ink.BEAT), flashes.map { it.ink }.toSet())
        assertTrue(flashes.single { it.ink == Ink.LIGHT }.radius < flashes.single { it.ink == Ink.BEAT }.radius)
        assertTrue(meeting.effects.any { it is Effect.Ring })
        assertEquals(14, meeting.effects.count { it is Effect.Streak })
        assertTrue(meeting.shake > 0f)

        // The light is brightest at the instant they meet, and then it fades as it spreads.
        val light = listOf(0.44f, 0.5f, 0.56f, 0.62f).map { at ->
            scene(run, 3, at).effects.filterIsInstance<Effect.Flash>().single { it.ink == Ink.LIGHT }
        }
        assertEquals(light.map { it.alpha }.sortedDescending(), light.map { it.alpha })
        assertEquals(light.map { it.radius }.sorted(), light.map { it.radius })
        assertTrue(light.first().alpha > 0.85f)

        // §9.2: one primitive, re-effected per operator. The sign is the operator's own.
        fun sign(run: Run, beat: Int) = scene(run, beat, 0.5f).effects.filterIsInstance<Effect.Sign>().single().text
        assertEquals("×", sign(run, 3)) // multiply(3, 4)
        assertEquals("+", sign(run, 4)) // add(1, 12)
        assertEquals("√", sign(Run("val d = root(value=2, index=2);"), 2))
        assertEquals("-", sign(Run("val z = subtract(10, 4);"), 2))
        assertEquals("/", sign(Run("val q = divide(1, 3);"), 2))
        assertEquals("^", sign(Run("val p = pow(2, 3);"), 2))
        assertEquals("-", sign(Run("val n = -4;"), 1))
        assertEquals("| |", sign(Run("val m = abs(3);"), 1))

        // Nothing is left of it by the end of the beat.
        assertTrue(scene(run, 3, 0.95f).effects.isEmpty())
        assertEquals(0f, scene(run, 3, 0.95f).shake)
        assertTrue(scene(run, 3, 0.1f).effects.isEmpty())
    }

    @Test
    fun `an absorb does not give the answer away`() {
        // §8: two operands become one character showing the un-simplified combination.
        val run = Run(acceptance)
        assertEquals(listOf("absorb", "simplify", "simplify", "bind"), verbs(run).drop(13))
        val emerged = scene(run, 13, 0.9f).poses.single { it.named == 0f }
        assertEquals("√2 · √2", emerged.label)
        assertEquals("real", emerged.caption)
    }

    @Test
    fun `an operand with nobody to meet jumps and spins where it stands`() {
        val run = Run("val n = -4;") // spawn 4 · absorb negate · bind
        val spot = staging.arrange(run.worldAfter(1))["v1"]!!
        val spinning = scene(run, 1, 0.3f)["v1"]!!
        assertEquals(spot.x, spinning.x)
        assertTrue(spinning.lift > 10f)
        assertTrue(spinning.turn > 90f && spinning.turn < 270f)

        val result = scene(run, 1, 0.6f)["v2"]!!
        assertEquals("-4", result.label)
        assertEquals(spot.x, result.x, 12f)
    }

    @Test
    fun `a ghost takes the others in and remains`() {
        // §5: the result of add(1, undefined) IS that undefined. Beat 5 is that absorb.
        val run = Run(ghosts)
        assertEquals(listOf("spawn", "spawn", "spawn", "absorb", "undefined", "absorb"), verbs(run).take(6))
        val ghost = "v4"
        val one = "v1"

        // The ghost is there the whole time.
        for (progress in listOf(0f, 0.3f, 0.5f, 0.7f, 0.99f)) {
            val pose = scene(run, 5, progress)[ghost]!!
            assertEquals(1f, pose.alpha)
            assertEquals(1f, pose.ghost)
            assertEquals("undefined", pose.label)
        }

        // The other is drawn towards it, pales, shrinks, and is gone.
        val start = scene(run, 5, 0f)
        val drawn = scene(run, 5, 0.52f)
        assertTrue(abs(drawn[one]!!.x - drawn[ghost]!!.x) < abs(start[one]!!.x - start[ghost]!!.x) / 2f)
        assertEquals(1f, drawn[one]!!.ghost)
        assertTrue(drawn[one]!!.scale < start[one]!!.scale)
        assertNull(scene(run, 5, 0.6f)[one])

        // No burst of light: nothing new was made.
        assertTrue((0..99).none { step -> scene(run, 5, step / 100f).effects.any { it is Effect.Flash } })
        assertTrue(scene(run, 5, 0.4f).effects.any { it.ink == Ink.DUST })
    }

    // -------------------------------------------------------------- transform

    @Test
    fun `a rewrite is one figure turning about and coming round re-lettered`() {
        // §8.1: "a rewrite chain is one character morphing, not a relay of new characters."
        val run = Run(acceptance)
        val id = run.timeline.beats[14].subject

        val labels = (0..99).map { scene(run, 14, it / 100f)[id]!!.label }.distinct()
        assertEquals(listOf("√2 · √2", "2¹"), labels)
        assertEquals(listOf("2¹", "2"), (0..99).map { scene(run, 15, it / 100f)[id]!!.label }.distinct())

        // It is edge-on at the moment its lettering changes, so the change is never seen.
        val turned = (0..999).map { scene(run, 14, it / 1000f)[id]!! }
        val change = turned.indexOfFirst { it.label == "2¹" }
        assertTrue(turned[change].flip < 0.03f, "it changes while showing ${turned[change].flip} of its face")
        assertTrue(turned[change - 1].flip < 0.03f)
        assertEquals(1f, turned.first().flip)
        assertEquals(1f, turned.last().flip, 0.01f)

        // It crouches, leaves the floor, and comes back down to it.
        assertTrue(scene(run, 14, 0.12f)[id]!!.squash > 0.1f)
        assertEquals(0f, scene(run, 14, 0.12f)[id]!!.lift)
        assertTrue(scene(run, 14, 0.45f)[id]!!.lift > 40f)
        assertEquals(0f, scene(run, 14, 0.8f)[id]!!.lift, 0.01f)

        // The type under it changes with it (§8.1: the type describes what is displayed).
        assertEquals("real", scene(run, 15, 0.1f)[id]!!.caption)
        assertEquals("natural", scene(run, 15, 0.9f)[id]!!.caption)

        // And nobody else is made or lost on the way.
        val cast = scene(run, 14, 0f).poses.map { it.id }.sorted()
        for (step in 0..99) assertEquals(cast, scene(run, 14, step / 100f).poses.map { it.id }.sorted())
    }

    @Test
    fun `a value that becomes undefined turns into a ghost where it stands`() {
        val run = Run(ghosts)
        assertEquals("undefined", verbs(run)[4])
        val id = run.timeline.beats[4].subject

        val before = scene(run, 4, 0.1f)[id]!!
        assertEquals("1 / 0", before.label)
        assertEquals(0f, before.ghost)

        val after = scene(run, 4, 0.9f)[id]!!
        assertEquals("undefined", after.label)
        assertEquals("division_by_zero", after.caption)
        assertEquals(1f, after.ghost)

        // The colour goes out of it by degrees, and it shudders as it does.
        val paling = listOf(0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f).map { scene(run, 4, it)[id]!!.ghost }
        assertEquals(paling.sorted(), paling)
        assertTrue(paling[2] > 0f && paling[2] < 1f)
        val place = staging.arrange(run.worldAfter(4))[id]!!.x
        assertTrue((5..35).any { abs(scene(run, 4, it / 100f)[id]!!.x - place) > 1f })

        // A ghost hangs in the air from then on (§5).
        assertTrue(rest(run, 5)[id]!!.lift > 5f)
    }

    @Test
    fun `a bind re-letters the value with its name, and it leaps down to the edge`() {
        val run = Run(sample)
        assertEquals("bind", verbs(run)[5])
        val id = "v5"
        val arena = staging.arrange(run.worldAfter(5))[id]!!
        val edge = staging.arrange(run.worldAfter(6))[id]!!
        assertTrue(edge.y < arena.y && edge.scale < arena.scale)

        // It is named first, where it stands...
        val named = scene(run, 5, 0.36f)[id]!!
        assertEquals("f", named.label)
        assertEquals("13 : natural", named.caption)
        assertEquals(1f, named.named)
        assertEquals(arena.x, named.x)
        assertEquals(arena.y, named.y)
        assertEquals("13", scene(run, 5, 0.15f)[id]!!.label)

        // ...and then goes down to the edge in one leap, shrinking as it goes.
        val way = listOf(0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.83f).map { scene(run, 5, it)[id]!! }
        assertEquals(way.map { it.y }.sortedDescending(), way.map { it.y })
        assertEquals(way.map { it.scale }.sortedDescending(), way.map { it.scale })
        assertTrue(way.any { it.lift > 15f })
        // It is a thing thrown: up off the arena's floor first, and then down faster and faster.
        val heights = listOf(0.4f, 0.46f, 0.6f, 0.72f, 0.83f).map { scene(run, 5, it)[id]!!.let { pose -> pose.y + pose.lift } }
        assertTrue(heights[1] > heights[0] + 5f, "it does not leave the floor upwards: $heights")
        assertTrue(heights[1] - heights[2] < heights[2] - heights[3], "it does not gather speed: $heights")
        assertEquals(heights.drop(1).sortedDescending(), heights.drop(1))
        // All that way it is tipped back, and it comes down still tipped.
        assertTrue(way.drop(1).all { abs(it.turn) > 12f }, "it leaps upright: ${way.map { it.turn }}")

        val home = scene(run, 5, 0.99f)[id]!!
        assertEquals(edge.x, home.x, 0.5f)
        assertEquals(edge.y, home.y, 0.5f)
        assertEquals(edge.scale, home.scale, 0.01f)
        assertEquals(0f, home.lift, 0.5f)
        assertEquals(0f, home.turn, 1f)
        assertEquals(1f, home.captionAlpha, 0.1f)
        // In the air between the two floors its caption is on neither.
        assertEquals(0f, scene(run, 5, 0.6f)[id]!!.captionAlpha)
    }

    @Test
    fun `a figure tips back from the way it is going, and those at the edge watch it come`() {
        // b is named in the middle of the arena, and its place at the edge is off to the right, beside a.
        val run = Run(acceptance)
        assertEquals("bind", verbs(run)[4])
        val id = run.timeline.beats[4].subject
        val resting = run.worldAfter(4).citizens.single().id
        val start = staging.arrange(run.worldAfter(4))[id]!!
        val end = staging.arrange(run.worldAfter(5))[id]!!
        assertTrue(end.x > start.x + Build.BODY)

        // It looks where it is going before it leaves, and goes with its leading edge up.
        assertTrue(scene(run, 4, 0.38f)[id]!!.lean > 0.1f)
        assertTrue(scene(run, 4, 0.6f)[id]!!.turn > 15f)

        // The one already resting there looks at where it will come down, and is out of the way by then.
        val watching = scene(run, 4, 0.7f)[resting]!!
        assertTrue(watching.x < end.x)
        assertTrue(watching.lean > 0.25f)
        val place = staging.arrange(run.worldAfter(5))[resting]!!
        assertEquals(place.x, scene(run, 4, 0.82f)[resting]!!.x, 1e-3f)
    }

    @Test
    fun `a ghost glides where another would hop, and never tips`() {
        // §5: it hangs in the air, so it has no floor to push off from.
        val run = Run(ghosts)
        val binding = run.timeline.beats.first { it.event is Event.Bind } // i, which is undefined, goes to the edge
        val id = binding.subject
        val way = (40..84 step 4).map { scene(run, binding.index, it / 100f)[id]!! }
        assertTrue(way.all { it.ghost == 1f && it.turn == 0f }, "it tips: ${way.map { it.turn }}")
        assertEquals(way.map { it.y }.sortedDescending(), way.map { it.y })
        assertTrue(way.first().y > way.last().y + 50f)
        // Nothing but its hovering holds it up: it does not go up before it goes down.
        assertTrue(way.all { it.lift < 12f })
    }

    @Test
    fun `a ghost can be named like anything else`() {
        val run = Run("val k: natural = subtract(3, 5);")
        assertEquals(listOf("spawn", "spawn", "absorb", "undefined", "bind"), verbs(run))
        val id = run.timeline.beats[4].subject
        val bound = rest(run, 5)[id]!!
        assertEquals("k", bound.label)
        assertEquals("undefined · narrowing", bound.caption)
        assertEquals(1f, bound.ghost)
        assertEquals(1f, bound.named)
        assertEquals(staging.edgeFloor, bound.y)
    }

    // ------------------------------------------------------------------- idle

    @Test
    fun `nobody stands perfectly still`() {
        val run = Run(acceptance)
        val moments = (0..600).map { rest(run, 17, ambient = it / 20f) } // thirty seconds of waiting

        for (id in moments.first().poses.map { it.id }) {
            val poses = moments.map { it[id]!! }
            val place = staging.arrange(run.worldAfter(17))[id]!!
            // It breathes; now and then it looks to one side, and to the other the next time,
            // though mostly it looks at nothing...
            assertTrue(poses.maxOf { it.squash } - poses.minOf { it.squash } > 0.02f, "$id does not breathe")
            assertTrue(poses.maxOf { it.lean } > 0.25f && poses.minOf { it.lean } < -0.25f, "$id never looks about")
            assertTrue(poses.count { it.lean == 0f } > poses.size / 2, "$id is always looking at something")
            // ...and now and then gives a little hop, upright, but it never leaves its place.
            assertTrue(poses.all { it.turn == 0f }, "$id swings where it stands")
            assertTrue(poses.any { it.lift > 3f }, "$id never hops")
            assertTrue(poses.count { it.lift > 0.01f } < poses.size / 4, "$id is hardly ever on the floor")
            assertTrue(poses.all { it.lift < 8f && it.x == place.x && it.y == place.y })
            assertTrue(poses.all { abs(it.squash) < 0.03f })
        }
        // They do not all hop together.
        assertTrue(moments.none { moment -> moment.poses.all { it.lift > 1f } })
    }

    @Test
    fun `the world goes on living while playback is paused`() {
        val run = Run(acceptance)
        run.timeline.seek(17)
        run.timeline.pause()
        val early = Choreographer.scene(run, staging, 1.0f)
        val later = Choreographer.scene(run, staging, 1.4f)
        assertEquals(17.0, run.timeline.position)
        assertTrue(early.poses.zip(later.poses).any { (a, b) -> a.squash != b.squash })
    }

    @Test
    fun `a value waiting in the arena breathes, but keeps its feet on the floor`() {
        // §9.2: idle is "a named citizen waiting". The little hop is a citizen's.
        val run = Run(sample)
        val poses = (0..600).map { rest(run, 3, ambient = it / 20f) }
        for (id in listOf("v1", "v2", "v3")) {
            assertTrue(poses.all { it[id]!!.lift == 0f }, "$id leaves the floor")
            val breath = poses.map { it[id]!!.squash }
            assertTrue(breath.max() - breath.min() > 0.02f, "$id does not breathe")
        }
        // Each is at a different point in its breathing.
        assertEquals(3, poses[7].poses.map { it.squash }.distinct().size)
    }

    @Test
    fun `a ghost hangs in the air and drifts, and does not hop`() {
        val run = Run(ghosts)
        val beats = run.timeline.beats.size
        val id = run.timeline.beats.last().subject
        val poses = (0..600).map { rest(run, beats, ambient = it / 20f)[id]!! }
        assertTrue(poses.all { it.lift > 3f && it.lift < 12f })
        assertTrue(poses.maxOf { it.lift } - poses.minOf { it.lift } > 2f)
        assertTrue(poses.maxOf { it.x } - poses.minOf { it.x } > 2f)
    }

    @Test
    fun `waiting does not disturb a beat that is playing`() {
        // Idle motion is laid over the animation, and stays small beside it.
        val run = Run(sample)
        for (beat in run.timeline.beats.indices) {
            for (step in 0..20) {
                val still = scene(run, beat, step / 20f * 0.999f, ambient = 0f)
                val later = scene(run, beat, step / 20f * 0.999f, ambient = 3.3f)
                assertEquals(still.poses.map { it.id }, later.poses.map { it.id })
                for (pose in still.poses) {
                    val other = later[pose.id]!!
                    assertEquals(pose.x, other.x, 2.1f)
                    assertEquals(pose.lift, other.lift, 7.5f)
                    assertEquals(pose.label, other.label)
                    assertEquals(pose.alpha, other.alpha)
                }
            }
        }
    }

    // ------------------------------------------------------------------ order

    @Test
    fun `the figure a beat is about is drawn over the others`() {
        for (program in programs) {
            val run = Run(program)
            for (beat in run.timeline.beats) {
                val scene = scene(run, beat.index, 0.5f)
                if (scene[beat.subject] != null) assertEquals(beat.subject, scene.poses.last().id, "beat ${beat.index}")
                assertEquals(beat.index, scene.beat?.index)
            }
        }

        // It matters when a ghost takes in something that arrived after it: `add(i, 1)`.
        // The ghost came first, and is still the one drawn on top, with the `1` going into it.
        val run = Run(ghosts)
        val haunting = run.timeline.beats.last { it.event is Event.Absorb }
        val scene = scene(run, haunting.index, 0.5f)
        assertEquals(2, scene.poses.count { it.named == 0f })
        assertEquals(haunting.subject, scene.poses.last().id)
        assertEquals("undefined", scene.poses.last().label)
    }

    @Test
    fun `citizens are drawn behind the arena`() {
        val run = Run(acceptance)
        val scene = rest(run, 9) // a, b and c named; two 2s waiting in the arena
        val named = scene.poses.map { it.named }
        assertEquals(named.sortedDescending(), named)
        assertEquals(3, named.count { it == 1f })
    }

    // ----------------------------------------------------------------- always

    @Test
    fun `whatever the program and wherever playback is, the scene is sound`() {
        val random = Random(1_618_033_988L)
        val generated = (1..120).map { program(random) }
        var scenes = 0
        for (program in programs + generated) {
            val run = Run(program)
            assertNull(run.error, program)
            for (beat in run.timeline.beats.indices) {
                val before = run.worldAfter(beat)
                val after = run.worldAfter(beat + 1)
                for (sample in 0 until 6) {
                    val progress = if (sample == 0) 0f else random.nextFloat() * 0.9999f
                    val scene = scene(run, beat, progress, ambient = random.nextFloat() * 100f)
                    scenes++
                    val context = "beat $beat at $progress of\n$program"

                    val ids = scene.poses.map { it.id }
                    assertEquals(ids.size, ids.distinct().size, "$context: someone is there twice")
                    for (pose in scene.poses) {
                        assertTrue(before[pose.id] != null || after[pose.id] != null, "$context: ${pose.id} is nobody")
                        val numbers = listOf(
                            pose.x, pose.y, pose.lift, pose.scale, pose.squash, pose.flip, pose.turn,
                            pose.alpha, pose.captionAlpha, pose.named, pose.ghost, pose.lean,
                        )
                        assertTrue(numbers.all { it.isFinite() }, "$context: $pose is not a number")
                        assertTrue(pose.alpha > 0f && pose.alpha <= 1f, "$context: alpha ${pose.alpha}")
                        assertTrue(pose.captionAlpha in 0f..1f, "$context: caption ${pose.captionAlpha}")
                        assertTrue(pose.flip in 0f..1f, "$context: flip ${pose.flip}")
                        assertTrue(pose.named in 0f..1f && pose.ghost in 0f..1f, "$context: $pose")
                        assertTrue(pose.scale > 0f && pose.scale < 1.3f, "$context: scale ${pose.scale}")
                        assertTrue(abs(pose.squash) < 0.5f, "$context: squash ${pose.squash}")
                        assertTrue(abs(pose.lean) < 0.4f, "$context: lean ${pose.lean}")
                        assertTrue(pose.lift >= -0.01f, "$context: ${pose.id} is under the floor")
                        // A value thrown in comes from beyond the right-hand side, while it is still above the top.
                        val onStage = pose.x > -50f && pose.x < staging.width + staging.height / 2f
                        assertTrue(onStage, "$context: ${pose.id} is off at ${pose.x}")
                        assertTrue(pose.label.isNotEmpty(), "$context: ${pose.id} wears nothing")
                    }
                    for (effect in scene.effects) {
                        val sound = effect.alpha.isFinite() && effect.alpha in 0f..1f
                        assertTrue(sound, "$context: an effect at ${effect.alpha}")
                    }
                    assertTrue(scene.shake.isFinite() && scene.shake in 0f..6f, "$context: shake ${scene.shake}")
                }
            }
        }
        assertTrue(scenes > 5_000, "only $scenes scenes were looked at")
    }

    /** A small program of nested calls, literals, references and the odd division by zero. */
    private fun program(random: Random): String {
        val names = ArrayList<String>()
        val lines = ArrayList<String>()
        repeat(1 + random.nextInt(4)) { index ->
            val name = "n$index"
            val type = listOf("", "", ": natural", ": integer", ": real")[random.nextInt(5)]
            lines += "val $name$type = ${expression(random, names, depth = random.nextInt(4))};"
            names += name
        }
        return lines.joinToString("\n")
    }

    private fun expression(random: Random, names: List<String>, depth: Int): String {
        if (depth == 0 || random.nextInt(5) == 0) {
            val refer = names.isNotEmpty() && random.nextInt(3) == 0
            return if (refer) names[random.nextInt(names.size)] else random.nextInt(10).toString()
        }
        fun inner() = expression(random, names, depth - 1)
        return when (random.nextInt(8)) {
            0 -> "add(${inner()}, ${inner()})"
            1 -> "subtract(${inner()}, ${inner()})"
            2 -> "multiply(${inner()}, ${inner()})"
            3 -> "divide(${inner()}, ${inner()})"
            4 -> "negate(${inner()})"
            5 -> "abs(${inner()})"
            6 -> "root(value=${inner()}, index=${2 + random.nextInt(2)})"
            else -> "pow(${inner()}, ${random.nextInt(4)})"
        }
    }

    @Test
    fun `a program that does not compile has an empty stage`() {
        val run = Run("val f = ;")
        assertNotNull(run.error)
        val scene = Choreographer.scene(run, staging, 0f)
        assertTrue(scene.poses.isEmpty())
        assertFalse(scene.effects.isNotEmpty())
    }
}
