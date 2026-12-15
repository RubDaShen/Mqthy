package com.rubdashen.mqthy.world

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §9.3 — the curves motion is drawn along. */
class EaseTest {

    private val steps = (0..100).map { it / 100f }

    private val curves = mapOf<String, (Float) -> Float>(
        "into" to Ease::into,
        "intoHard" to Ease::intoHard,
        "out" to Ease::out,
        "inOut" to Ease::inOut,
        "overshoot" to Ease::overshoot,
    )

    @Test
    fun `every curve starts at nothing and ends at all of it`() {
        for ((name, curve) in curves) {
            assertEquals(0f, curve(0f), 1e-6f, name)
            assertEquals(1f, curve(1f), 1e-6f, name)
        }
    }

    @Test
    fun `the plain curves never go backwards and never leave the range`() {
        for (name in listOf("into", "intoHard", "out", "inOut")) {
            val curve = curves.getValue(name)
            steps.zipWithNext { a, b -> assertTrue(curve(b) >= curve(a), "$name goes backwards at $b") }
            steps.forEach { assertTrue(curve(it) in 0f..1f, "$name leaves the range at $it") }
        }
    }

    @Test
    fun `each curve has the character it is named for`() {
        // Gathering speed: behind a steady pace half way. Coming to rest: ahead of it.
        assertTrue(Ease.into(0.5f) < 0.5f)
        assertTrue(Ease.intoHard(0.5f) < Ease.into(0.5f))
        assertTrue(Ease.out(0.5f) > 0.5f)

        // Easing away and easing in: slow at both ends, and symmetrical about the middle.
        assertEquals(0.5f, Ease.inOut(0.5f), 1e-6f)
        assertTrue(Ease.inOut(0.1f) < 0.1f)
        assertTrue(Ease.inOut(0.9f) > 0.9f)
        steps.forEach { assertEquals(1f, Ease.inOut(it) + Ease.inOut(1f - it), 1e-5f) }
    }

    @Test
    fun `a pop goes past where it is going and comes back`() {
        val furthest = steps.maxOf { Ease.overshoot(it) }
        assertTrue(furthest > 1.05f, "overshoot only reaches $furthest")
        assertTrue(furthest < 1.2f, "overshoot goes as far as $furthest")
        // It is past the mark before the end, and nowhere does it start off backwards.
        assertTrue(Ease.overshoot(0.8f) > 1f)
        assertTrue(steps.all { Ease.overshoot(it) >= 0f })
    }

    @Test
    fun `a hop leaves the ground and comes back to it`() {
        assertEquals(0f, Ease.arc(0f), 1e-6f)
        assertEquals(1f, Ease.arc(0.5f), 1e-6f)
        assertEquals(0f, Ease.arc(1f), 1e-6f)
        steps.forEach { assertEquals(Ease.arc(it), Ease.arc(1f - it), 1e-5f) }
        assertTrue(steps.all { Ease.arc(it) >= -1e-6f })
    }

    @Test
    fun `a jolt is at its worst at once and dies away to exactly nothing`() {
        assertEquals(1f, Ease.wobble(0f), 1e-6f)
        assertEquals(0f, Ease.wobble(1f), 0f)

        // It swings both ways as it settles, and never again as far as it started.
        assertTrue(steps.any { Ease.wobble(it) < -0.01f })
        assertTrue(steps.drop(1).all { kotlin.math.abs(Ease.wobble(it)) < 1f })
        // By three quarters of the way there is next to nothing left.
        assertTrue(steps.filter { it >= 0.75f }.all { kotlin.math.abs(Ease.wobble(it)) < 0.02f })
    }

    @Test
    fun `a window is the part of a beat a move is given`() {
        assertEquals(0f, Ease.window(0.1f, 0.2f, 0.6f))
        assertEquals(0f, Ease.window(0.2f, 0.2f, 0.6f))
        assertEquals(0.5f, Ease.window(0.4f, 0.2f, 0.6f), 1e-6f)
        assertEquals(1f, Ease.window(0.6f, 0.2f, 0.6f))
        assertEquals(1f, Ease.window(0.9f, 0.2f, 0.6f))
    }

    @Test
    fun `mixing goes from one value to the other`() {
        assertEquals(10f, Ease.lerp(10f, 30f, 0f))
        assertEquals(15f, Ease.lerp(10f, 30f, 0.25f))
        assertEquals(30f, Ease.lerp(10f, 30f, 1f))
        // Past the end is allowed: it is what an overshoot is.
        assertEquals(32f, Ease.lerp(10f, 30f, 1.1f), 1e-5f)
    }
}
