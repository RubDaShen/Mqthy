package com.rubdashen.mqthy.world

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * README §9.3 — the curves motion is drawn along.
 *
 * "Smooth, cartoon-dramatic" is mostly a matter of nothing moving at a constant speed:
 * things gather themselves before they go, arrive a little too far and settle back, and
 * land with their weight. Each function here takes how far through something is, from
 * `0` to `1`, and returns how far along it should *look*.
 */
internal object Ease {

    /**
     * How far [progress] is through the stretch of a beat from [from] to [to]: `0` before
     * it, `1` after it. This is what lets one beat hold several moves, each in its own
     * part of the half second.
     */
    fun window(progress: Float, from: Float, to: Float): Float = ((progress - from) / (to - from)).coerceIn(0f, 1f)

    fun lerp(from: Float, to: Float, amount: Float): Float = from + (to - from) * amount

    /** Starts slow and gathers speed: a fall, or a dash from a standing start. */
    fun into(t: Float): Float = t * t

    /** The same, more so: for a charge that should feel like one. */
    fun intoHard(t: Float): Float = t * t * t

    /** Starts fast and comes to rest: anything thrown outwards. */
    fun out(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)

    /** Eases away and eases in: a turn of the head, or a fade. */
    fun inOut(t: Float): Float = if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).let { it * it * it } / 2f

    /** The same, gently, and from anything: `0` below zero and `1` above one, with no sudden start or stop between. */
    fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

    /**
     * How far back a figure is tipped, [t] of the way through one arc of its hopping, as
     * a part of the most it tips. The figures are read off the owner's reference frames
     * (§9.3): it is tipped furthest on the floor between two arcs, and has eased to about
     * two thirds of that at the top of each (23.5° of 38.5°).
     *
     * An arc made [fromRest] has to get there first, and tips back in the first fifth of
     * its time in the air. The [last] arc of a move comes down to half, which is what is
     * left for the figure to [rock] upright from once it has landed.
     */
    fun tipped(t: Float, fromRest: Boolean, last: Boolean): Float {
        val eased = 1f - EASED * 4f * t * (1f - t)
        val leaving = if (fromRest) out(minOf(1f, t / TIPPING)) else 1f
        val arriving = if (last && t > 0.5f) 1f - (1f - LANDED) * (2f * t - 1f) * (2f * t - 1f) else 1f
        return eased * leaving * arriving
    }

    /**
     * What is left of that tip, [t] of the way through settling after the last arc: the
     * figure lands on its trailing corner, tips through upright a third of the way in and
     * a little past it, and is still at the end.
     */
    fun rock(t: Float): Float = LANDED * (1f - t) * (1f - t) * cos(1.5f * PI.toFloat() * t)

    /** How much of its tip a figure has lost by the top of an arc. */
    private const val EASED = 0.35f

    /** How far through an arc from a standing start it is tipped right back. */
    private const val TIPPING = 0.2f

    /** How much of its tip it still has as it touches down for the last time. */
    private const val LANDED = 0.5f

    /** Arrives past where it is going and settles back: a pop. */
    fun overshoot(t: Float): Float {
        val back = 1.70158f
        val u = t - 1f
        return 1f + (back + 1f) * u * u * u + back * u * u
    }

    /** Up and back down again: `0` at both ends, `1` in the middle. The path of a hop. */
    fun arc(t: Float): Float = sin(PI.toFloat() * t)

    /**
     * What is left of a jolt [t] of the way through recovering from it: `1` at the moment
     * of impact, then a wobble that dies away to exactly `0`. The squash of a landing.
     */
    fun wobble(t: Float): Float = (1f - t) * exp(-4f * t) * cos(9f * t)
}
