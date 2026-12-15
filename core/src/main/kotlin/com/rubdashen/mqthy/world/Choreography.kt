package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.Event
import com.rubdashen.mqthy.Func
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sign
import kotlin.math.sin

/**
 * README §9.2 — the four animations: **spawn**, **absorb**, **transform**, **idle**.
 *
 * "Every operation is the same verb: operands are absorbed, a result emerges." So there
 * is one absorb, and an operator only chooses the sign that is flung up as it happens. A
 * rewrite, a narrowing and a naming are all the same transform — a figure turning about
 * and coming round re-lettered — and they differ in what it wears afterwards and where
 * it goes.
 *
 * A scene is worked out from nothing each time: from where playback is, and from the
 * time on a clock that never stops. Nothing is carried over from the frame before. That
 * is what lets playback be paused, stepped and scrubbed in either direction, and it is
 * why every animation here is written as "where is everything, this far through the
 * beat?" and never as "move everything a little".
 *
 * A beat is drawn between two worlds: the one before it happened and the one after.
 * Whoever is in both walks from where they stood to where they will stand. Whoever is in
 * one only is arriving or leaving, and how they do that is the animation.
 */
internal object Choreographer {

    /**
     * The stage as it is now: [ambient] seconds into the life of the window, with
     * playback wherever the run's timeline says it is.
     */
    fun scene(run: Run, staging: Staging, ambient: Float): Scene {
        val timeline = run.timeline
        val beat = timeline.shown
        val progress = timeline.shownProgress
        val happened = if (beat == null) 0 else beat.index + 1
        val to = staging.arrange(run.worldAfter(happened))

        if (beat == null || progress >= 1f) {
            // Nothing is under way: everyone is simply where they stand.
            val after = run.worldAfter(happened)
            val take = Take(staging, after, after, to, to, 1f, happened)
            take.everyone(0f, 1f)
            take.idle(ambient)
            return Scene(take.seen(), emptyList(), take.effects, take.shake, beat, to)
        }

        val take = take(run, staging, beat, progress, ambient)
        val trails = trails(run, staging, beat, progress, ambient, take)
        return Scene(take.seen(), trails, take.effects, take.shake, beat, to)
    }

    /** Everything, [progress] of the way through [beat]. */
    private fun take(run: Run, staging: Staging, beat: Beat, progress: Float, ambient: Float): Take {
        val before = run.worldAfter(beat.index)
        val after = run.worldAfter(beat.index + 1)
        val take = Take(staging, before, after, staging.arrange(before), staging.arrange(after), progress, beat.index)
        when (val event = beat.event) {
            is Event.Spawn -> take.spawn(event)
            is Event.Absorb -> take.absorb(event)
            is Event.Simplify -> take.simplify(event)
            is Event.Undefined -> take.undefined(event)
            is Event.Bind -> take.bind(event)
            is Event.Begin, is Event.End -> take.everyone(0f, 1f)
        }
        take.bringForward(beat.subject)
        take.idle(ambient)
        return take
    }

    /**
     * §9.3 — the smear of something moving fast: where each figure was a moment ago, and
     * a moment before that, fainter each time. Only those that have really moved leave
     * one, so that a figure standing still has a clean edge.
     */
    private fun trails(run: Run, staging: Staging, beat: Beat, progress: Float, ambient: Float, now: Take): List<Pose> {
        val trails = ArrayList<Pose>()
        for (step in TRAILS downTo 1) {
            val earlier = progress - step * TRAIL_GAP
            if (earlier <= 0f) continue
            for (pose in take(run, staging, beat, earlier, ambient).seen()) {
                val current = now.poses[pose.id] ?: continue
                val moved = hypot(pose.x - current.x, pose.y + pose.lift - current.y - current.lift)
                if (moved < step * TRAIL_FROM * Build.BODY * current.scale) continue
                pose.alpha = minOf(pose.alpha, current.alpha) * TRAIL_ALPHA / step
                pose.captionAlpha = 0f
                trails += pose
            }
        }
        return trails
    }

    private const val TRAILS = 3

    /** How far back each trail looks, as a part of a beat. */
    private const val TRAIL_GAP = 0.028f

    /** How far a figure must have moved in each such part to leave one, in its own heights. */
    private const val TRAIL_FROM = 0.2f
    private const val TRAIL_ALPHA = 0.34f
}

/** One frame being worked out: [progress] of the way from the world [before] a beat to the world [after] it. */
private class Take(
    val staging: Staging,
    val before: WorldState,
    val after: WorldState,
    val from: Arrangement,
    val to: Arrangement,
    val progress: Float,
    /** What the scatter of dust and sparks is drawn from, so that a beat always scatters the same way. */
    val seed: Int,
) {
    val poses = LinkedHashMap<String, Pose>()
    val effects = ArrayList<Effect>()
    var shake = 0f

    /** Those who are on the stage to be seen, back to front. */
    fun seen(): List<Pose> = poses.values.filter { it.alpha > UNSEEN }

    private fun window(from: Float, to: Float): Float = Ease.window(progress, from, to)

    // ----------------------------------------------------------------- the cast

    /**
     * Stands everyone where they belong: those who are in both worlds part of the way
     * from one place to the other, walking it between [start] and [end] of the beat;
     * those who are only leaving, where they stood; those who are only arriving, where
     * they will stand, and not yet to be seen.
     */
    fun everyone(start: Float, end: Float) {
        val walked = Ease.inOut(window(start, end))
        // The edge first and the arena after, so that the arena is drawn in front.
        for (figure in before.citizens + before.arena) {
            val here = from[figure.id]
            val there = to[figure.id].takeIf { after[figure.id] != null }
            val pose = standing(figure, here ?: there ?: continue)
            when {
                after[figure.id] == null -> Unit
                here != null && there != null -> pose.place(here, there, walked)
                // The stage ran out of room for it, or found some: it fades where it is.
                here != null -> pose.alpha = 1f - walked
                else -> pose.alpha = walked
            }
            poses[figure.id] = pose
        }
        for (figure in after.citizens + after.arena) {
            if (figure.id in poses) continue
            poses[figure.id] = standing(figure, to[figure.id] ?: continue).also { it.alpha = 0f }
        }
    }

    private fun standing(figure: Figure, spot: Spot): Pose = Pose(figure.id).also {
        it.letter(figure)
        it.named = if (figure.isCitizen) 1f else 0f
        it.ghost = if (figure.isGhost) 1f else 0f
        it.place(spot, spot, 0f)
    }

    private fun Pose.letter(figure: Figure) {
        val lettering = lettering(figure)
        label = lettering.label
        caption = lettering.caption
    }

    private fun Pose.place(from: Spot, to: Spot, amount: Float) {
        x = Ease.lerp(from.x, to.x, amount)
        y = Ease.lerp(from.y, to.y, amount)
        scale = Ease.lerp(from.scale, to.scale, amount)
        captionAlpha = Ease.lerp(if (from.captioned) 1f else 0f, if (to.captioned) 1f else 0f, amount)
    }

    /** The figure a beat is about goes last, so that it is drawn over the others. */
    fun bringForward(id: String) {
        poses.remove(id)?.let { poses[id] = it }
    }

    /**
     * A figure's own height at the size it is. Every distance a figure moves is measured
     * in these, so that a small figure makes small moves and a big one big ones.
     */
    private fun body(scale: Float): Float = Build.BODY * scale

    /** Half the width of what a figure is wearing. */
    private fun halfWidth(pose: Pose): Float = pose.label.length * staging.cell * pose.scale / 2f

    /** The height of the middle of a figure's body. */
    private fun middle(pose: Pose): Float = pose.y + pose.lift + (Build.LEG + Build.BODY / 2f) * pose.scale

    // ------------------------------------------------------------------- spawn

    /**
     * §9.2, 1 — a value enters.
     *
     * A literal drops out of the sky and lands with its weight. A reference to a named
     * value is different: the citizen stays where it is and a copy of it steps out, off
     * the edge and into the arena.
     */
    fun spawn(event: Event.Spawn) {
        everyone(0f, 0.42f)
        val pose = poses[event.valueId] ?: return
        val spot = to[event.valueId] ?: return
        val original = event.name?.let { name -> after.citizens.firstOrNull { it.name == name } }
        val origin = original?.let { to[it.id] }
        if (original != null && origin != null) stepOut(pose, spot, origin, poses[original.id]) else drop(pose, spot)
    }

    private fun drop(pose: Pose, spot: Spot) {
        val fall = window(0.04f, LAND)
        val landed = window(LAND, 0.96f)
        val down = progress >= LAND

        pose.alpha = window(0.02f, 0.08f)
        pose.lift = (staging.height - spot.y + DROP_FROM) * (1f - Ease.into(fall))
        // The faster it falls the longer it is drawn out, and then it lands with all its weight at once.
        pose.squash = if (down) 0.38f * Ease.wobble(landed) else -0.24f * Ease.into(fall)
        pose.armLeft = 1f - landed
        pose.armRight = 1f - landed
        pose.captionAlpha *= window(LAND, 0.7f)

        if (down) {
            dust(spot.x, spot.y, spot.scale, window(LAND, 0.92f), 8)
            ripple(spot.x, spot.y, spot.scale, window(LAND, 0.86f))
            shake = 3f * (1f - window(LAND, 0.62f))
        } else if (fall > 0f) {
            // The air it is falling through.
            val top = middle(pose) + body(spot.scale) * 0.8f
            for (index in 0 until 3) {
                val x = spot.x + (index - 1) * 0.3f * body(spot.scale)
                val length = (0.5f + 0.7f * chance(index)) * body(spot.scale) * Ease.into(fall)
                effects += Effect.Streak(x, top + length / 2f, 90f, length, 2f, 0.5f * Ease.arc(fall), Ink.LIGHT)
            }
        }
    }

    private fun stepOut(pose: Pose, spot: Spot, origin: Spot, original: Pose?) {
        val going = window(0.06f, STEP_IN)
        val down = progress >= STEP_IN

        pose.place(origin, spot, Ease.inOut(going))
        pose.alpha = window(0.04f, 0.14f)
        pose.lift = 1.3f * body(pose.scale) * Ease.arc(going)
        pose.squash = if (down) 0.22f * Ease.wobble(window(STEP_IN, 0.96f)) else -0.1f * Ease.arc(going)
        // It leaves looking like the citizen it is a copy of, and arrives as a plain value.
        pose.named = 1f - window(0.10f, 0.50f)
        pose.armLeft = 0.7f * Ease.arc(going)
        pose.armRight = 0.7f * Ease.arc(going)
        pose.captionAlpha = (if (spot.captioned) 1f else 0f) * window(STEP_IN, 0.8f)

        // The citizen gives a little as its copy pushes off.
        original?.let { it.squash += 0.16f * Ease.arc(window(0f, 0.26f)) }
        val leaving = window(0.04f, 0.40f)
        if (leaving > 0f && leaving < 1f) {
            val y = origin.y + (Build.LEG + Build.BODY / 2f) * origin.scale
            val radius = (0.3f + 1.1f * Ease.out(leaving)) * body(origin.scale)
            effects += Effect.Ring(origin.x, y, radius, 1f, 1f + 2f * (1f - leaving), 0.75f * (1f - leaving), Ink.BEAT)
        }
        if (down) dust(spot.x, spot.y, spot.scale * 0.75f, window(STEP_IN, 0.94f), 6)
    }

    // ------------------------------------------------------------------ absorb

    /**
     * §9.2, 2 — operands consumed, a result emerges.
     *
     * The operands gather themselves, charge at each other, and meet in a burst of light
     * out of which the result jumps. §8: what jumps out wears the un-simplified
     * combination when rules are about to fire — the answer is not given away here.
     *
     * §5: when one of the operands is a ghost, the result *is* that ghost. Nothing bursts.
     * It takes the others in and remains.
     */
    fun absorb(event: Event.Absorb) {
        everyone(0.50f, 0.90f)
        val operands = event.operandIds.mapNotNull { poses[it] }
        val result = poses[event.resultId]
        if (event.resultId in event.operandIds) {
            if (result != null) haunt(result, operands.filter { it !== result })
            return
        }

        val spot = to[event.resultId]
        val meet = when {
            operands.isNotEmpty() -> operands.sumOf { it.x.toDouble() }.toFloat() / operands.size
            spot != null -> spot.x
            else -> staging.width / 2f
        }
        val size = if (operands.isEmpty()) spot?.scale ?: 1f else operands.maxOf { it.scale }
        val height = staging.arenaFloor + (Build.LEG + Build.BODY / 2f) * size

        for (pose in operands) charge(pose, meet)
        if (result != null && spot != null) emerge(result, spot, meet)
        burst(meet, height, body(size), signOf(event.op))
    }

    /** An operand gathers itself, charges at where the others are coming to, and is gone in the burst. */
    private fun charge(pose: Pose, meet: Float) {
        val start = pose.x
        val side = sign(meet - start)
        val gather = window(0f, 0.14f)
        val dash = window(0.14f, MEET)
        val gone = window(MEET, 0.50f)

        if (side == 0f) {
            // Alone — `negate`, `abs` — there is nobody to charge at. It jumps and spins on the spot.
            pose.lift = 0.9f * body(pose.scale) * Ease.arc(dash)
            pose.turn = 360f * Ease.inOut(dash)
        } else {
            val back = start - side * 0.3f * body(pose.scale) * Ease.out(gather)
            pose.x = Ease.lerp(back, meet - side * halfWidth(pose), Ease.intoHard(dash))
            pose.lift = 0.4f * body(pose.scale) * Ease.arc(dash)
            pose.turn = -side * 14f * Ease.arc(dash)
        }
        pose.squash = 0.12f * Ease.arc(gather) + 0.2f * Ease.arc(dash)
        pose.armLeft = 0.45f * Ease.arc(dash)
        pose.armRight = 0.45f * Ease.arc(dash)
        pose.captionAlpha *= 1f - window(0.05f, 0.25f)
        pose.alpha = 1f - gone
        pose.scale *= 1f - 0.5f * gone
    }

    /** The result jumps out of the burst, arms up, and comes down where it is going to stand. */
    private fun emerge(pose: Pose, spot: Spot, meet: Float) {
        val hop = window(MEET, EMERGED)
        pose.alpha = window(MEET, 0.50f)
        pose.x = Ease.lerp(meet, spot.x, Ease.inOut(window(0.50f, 0.88f)))
        pose.scale = spot.scale * Ease.lerp(0.3f, 1f, Ease.overshoot(window(MEET, 0.76f)))
        pose.lift = 0.7f * body(spot.scale) * Ease.arc(hop)
        pose.squash = if (progress >= EMERGED) 0.18f * Ease.wobble(window(EMERGED, 1f)) else -0.12f * Ease.arc(hop)
        pose.armLeft = Ease.arc(window(MEET, 0.92f))
        pose.armRight = Ease.arc(window(MEET, 0.92f))
        pose.captionAlpha = (if (spot.captioned) 1f else 0f) * window(0.7f, 0.9f)
    }

    /** The moment two become one: light, a ring running out from it, sparks, and the operator's own sign. */
    private fun burst(x: Float, y: Float, body: Float, sign: String) {
        val light = window(MEET - 0.01f, 0.66f)
        if (light > 0f && light < 1f) {
            val fade = (1f - light) * (1f - light)
            effects += Effect.Flash(x, y, (1.0f + 1.5f * Ease.out(light)) * body, 0.6f * (1f - light), Ink.BEAT)
            effects += Effect.Flash(x, y, (0.7f + 0.9f * Ease.out(light)) * body, fade, Ink.LIGHT)
        }
        val spread = window(MEET, 0.88f)
        if (spread > 0f && spread < 1f) {
            val radius = (0.8f + 2.4f * Ease.out(spread)) * body
            effects += Effect.Ring(x, y, radius, 1f, 1f + 5f * (1f - spread), 0.9f * (1f - spread), Ink.BEAT)
            for (index in 0 until SPARKS) {
                val angle = index * 360f / SPARKS + 20f * chance(index)
                val reach = (0.8f + 2.2f * Ease.out(spread)) * body * (0.7f + 0.6f * chance(index + SPARKS))
                val length = (0.12f + 0.5f * (1f - spread)) * body
                val sparkX = x + cos(angle.radians) * reach
                val sparkY = y + sin(angle.radians) * reach
                effects += Effect.Streak(sparkX, sparkY, angle, length, 3f, 1f - spread, Ink.BEAT)
            }
        }
        val flung = window(0.38f, 0.72f)
        if (flung > 0f && flung < 1f) {
            val signY = y + (1.2f + 0.9f * Ease.out(flung)) * body
            val scale = (0.9f + 0.7f * Ease.out(flung)) * body / Build.BODY
            effects += Effect.Sign(sign, x, signY, scale, Ease.arc(flung), Ink.BEAT)
        }
        if (progress >= MEET) shake = 6f * (1f - window(MEET, 0.64f))
    }

    /** §5 — "a ghost figure that ghosts whatever it touches": the others turn pale, are drawn in, and are gone. */
    private fun haunt(ghost: Pose, others: List<Pose>) {
        val height = middle(ghost) + Build.HOVER * ghost.scale
        val body = body(ghost.scale)
        for (pose in others) {
            val pull = Ease.intoHard(window(0.08f, 0.56f))
            pose.x = Ease.lerp(pose.x, ghost.x, pull)
            pose.lift = 0.6f * body(pose.scale) * pull
            pose.turn = 220f * pull
            pose.ghost = maxOf(pose.ghost, window(0.10f, 0.42f))
            pose.scale *= 1f - 0.65f * pull
            pose.alpha = 1f - window(0.46f, 0.56f)
            pose.captionAlpha *= 1f - window(0.05f, 0.25f)
        }
        ghost.scale *= 1f + 0.16f * Ease.arc(window(0.44f, 0.80f))

        val closing = window(0.20f, 0.60f)
        if (closing > 0f && closing < 1f) {
            val radius = (2.4f - 1.9f * Ease.into(closing)) * body
            effects += Effect.Ring(ghost.x, height, radius, 1f, 2f, 0.7f * Ease.arc(closing), Ink.DUST)
            for (index in 0 until WISPS) {
                val angle = index * 360f / WISPS + 140f * closing
                val reach = 2.1f * (1f - Ease.into(closing)) * body
                val x = ghost.x + cos(angle.radians) * reach
                val y = height + sin(angle.radians) * reach
                effects += Effect.Speck(x, y, 0.09f * body, 0.6f * Ease.arc(closing), Ink.DUST)
            }
        }
    }

    // --------------------------------------------------------------- transform

    /**
     * §9.2, 3 — a value simplifies in place.
     *
     * §8.1: "a rewrite chain is one character morphing, not a relay of new characters."
     * The figure crouches, jumps, turns about in the air, and comes round wearing the
     * next form. The same figure, re-lettered.
     */
    fun simplify(event: Event.Simplify) {
        everyone(0.42f, 0.80f)
        val pose = poses[event.valueId] ?: return
        val crouch = window(0f, LEAP)
        val jump = window(LEAP, 0.74f)
        val around = window(0.28f, 0.62f)

        pose.squash = when {
            progress < LEAP -> 0.22f * Ease.out(crouch)
            progress < 0.74f -> 0.22f * (1f - window(LEAP, 0.22f)) - 0.14f * Ease.arc(jump)
            else -> 0.2f * Ease.wobble(window(0.74f, 1f))
        }
        pose.lift = 1.3f * body(pose.scale) * Ease.arc(jump)
        pose.armLeft = Ease.arc(jump)
        pose.armRight = Ease.arc(jump)
        turnAbout(pose, around, event.valueId)

        mark(pose, window(0.42f, 0.80f), window(0.45f, 0.92f), 12)
        val glow = window(0.36f, 0.60f)
        if (glow > 0f && glow < 1f) {
            val radius = (0.5f + 0.9f * Ease.out(glow)) * body(pose.scale)
            effects += Effect.Flash(pose.x, middle(pose), radius, 0.6f * Ease.arc(glow), Ink.BEAT)
        }
        if (progress >= 0.74f) dust(pose.x, pose.y, pose.scale * 0.6f, window(0.74f, 1f), 4)
    }

    /**
     * §9.2, 3 — a value narrows in place, and what it narrows to is nothing (§5).
     *
     * It shudders, the colour goes out of it, and it comes round a ghost. From here on it
     * hangs in the air, and takes in whatever it touches.
     */
    fun undefined(event: Event.Undefined) {
        everyone(0.45f, 0.85f)
        val pose = poses[event.valueId] ?: return
        val body = body(pose.scale)

        pose.x += 0.1f * body * sin(progress * SHUDDER) * Ease.arc(window(0f, 0.42f))
        pose.squash = 0.08f * Ease.arc(window(0f, 0.30f))
        // The colour goes out of it by degrees.
        pose.ghost = maxOf(pose.ghost, Ease.inOut(window(0.22f, 0.62f)))
        turnAbout(pose, window(0.30f, 0.60f), event.valueId)

        mark(pose, window(0.30f, 0.78f), window(0.42f, 0.90f), 0)
        val falling = window(0.42f, 0.92f)
        if (falling > 0f && falling < 1f) {
            // What it was, coming away in pieces.
            for (index in 0 until SHARDS) {
                val angle = 200f + 140f * index / (SHARDS - 1)
                val reach = (0.3f + 1.2f * Ease.out(falling)) * body
                val x = pose.x + cos(angle.radians) * reach
                val y = middle(pose) + sin(angle.radians) * reach - 0.9f * falling * falling * body
                effects += Effect.Streak(x, y, angle, 0.22f * body, 3f, 1f - falling, Ink.BEAT)
            }
        }
    }

    /**
     * §8.1 — a value becomes a named citizen.
     *
     * It turns about and comes round wearing its name, and then leaves the arena for the
     * edge, where it will wait for as long as the run lasts (§9.1).
     */
    fun bind(event: Event.Bind) {
        everyone(0.30f, 0.80f)
        val pose = poses[event.valueId] ?: return
        val start = from[event.valueId]
        val end = to[event.valueId]
        val naming = window(0.06f, 0.34f)
        val joy = window(0.04f, 0.36f)
        val travel = window(0.38f, HOME)
        val strides = abs(sin(2f * PI.toFloat() * travel))

        if (start != null && end != null) {
            pose.place(start, end, Ease.inOut(travel))
            pose.turn = -sign(end.x - start.x) * 8f * Ease.arc(travel)
            // Its caption is left behind in the arena and is waiting for it at the edge.
            val leaving = (if (start.captioned) 1f else 0f) * (1f - window(0f, 0.15f))
            val arriving = (if (end.captioned) 1f else 0f) * window(HOME, 1f)
            pose.captionAlpha = leaving + arriving
        }
        // With no room left for it at the edge, it is named where it stands, and then is gone.
        if (start != null && end == null) pose.alpha = 1f - window(HOME, 1f)
        pose.lift = body(pose.scale) * (0.45f * Ease.arc(joy) + 0.7f * strides)
        pose.squash = if (progress >= HOME) 0.18f * Ease.wobble(window(HOME, 1f)) else 0f
        pose.named = Ease.inOut(window(0.10f, 0.34f))
        pose.armLeft = 0.9f * Ease.arc(joy) + 0.5f * strides
        pose.armRight = 0.9f * Ease.arc(joy) + 0.5f * strides
        turnAbout(pose, naming, event.valueId)

        mark(pose, window(0.20f, 0.56f), window(0.20f, 0.70f), 10)
        if (progress >= HOME && end != null) dust(end.x, end.y, end.scale * 0.7f, window(HOME, 1f), 4)
    }

    /**
     * The turn that re-letters a figure: about its own upright axis, edge-on at the half
     * way point, which is where what it wears is changed.
     */
    private fun turnAbout(pose: Pose, around: Float, id: String) {
        pose.flip = abs(cos(PI.toFloat() * around))
        (if (around >= 0.5f) after[id] else before[id])?.let { pose.letter(it) }
    }

    // --------------------------------------------------------------------- idle

    /**
     * §9.2, 4 — a named citizen waiting.
     *
     * Nobody stands perfectly still. Everyone breathes and lets their arms swing; a
     * citizen, with nothing else to do, gives a little hop now and then; a ghost hangs in
     * the air and drifts. None of it depends on playback, so the world goes on living
     * while playback is paused and after it is over.
     */
    fun idle(ambient: Float) {
        for (pose in poses.values) {
            val phase = phaseOf(pose.id)
            val body = body(pose.scale)
            val grounded = 1f - (pose.lift / (0.18f * body)).coerceIn(0f, 1f)
            val solid = 1f - pose.ghost

            pose.squash += 0.016f * sin(ambient * 2.6f + phase) * grounded
            pose.armLeft += 0.05f * sin(ambient * 1.9f + phase)
            pose.armRight += 0.05f * sin(ambient * 1.9f + phase + 1.3f)

            val every = 4.2f + 2.3f * (phase / TURN)
            val since = (ambient + phase * 3f).mod(every)
            if (since < HOP) {
                val hop = Ease.arc(since / HOP) * pose.named * solid * grounded
                pose.lift += 0.22f * body * hop
                pose.armLeft += 0.5f * hop
                pose.armRight += 0.5f * hop
            }

            pose.lift += pose.ghost * (Build.HOVER * pose.scale + 0.07f * body * sin(ambient * 2.2f + phase))
            pose.x += pose.ghost * 2f * sin(ambient * 1.1f + phase)
        }
    }

    // ------------------------------------------------------------------ effects

    /** Dust kicked up by a landing: [puffs] of it, thrown out to both sides along the floor. */
    private fun dust(x: Float, floor: Float, scale: Float, age: Float, puffs: Int) {
        if (age <= 0f || age >= 1f) return
        val body = body(scale)
        for (index in 0 until puffs) {
            val side = if (index % 2 == 0) -1f else 1f
            val far = (0.35f + (0.8f + 0.9f * chance(index)) * Ease.out(age)) * body
            val up = (0.1f + 0.4f * chance(index + puffs) * age) * body
            val radius = (0.11f + 0.1f * chance(index)) * (1f - 0.6f * age) * body
            effects += Effect.Speck(x + side * far, floor + up, radius, 0.6f * (1f - age), Ink.DUST)
        }
    }

    /** The ring a landing sends out across the floor. */
    private fun ripple(x: Float, floor: Float, scale: Float, age: Float) {
        if (age <= 0f || age >= 1f) return
        val radius = (0.5f + 1.6f * Ease.out(age)) * body(scale)
        effects += Effect.Ring(x, floor, radius, 0.28f, 1f + 3f * (1f - age), 0.8f * (1f - age), Ink.BEAT)
    }

    /** The mark of a figure changing where it stands: a ring spreading from it, and [sparks] thrown off. */
    private fun mark(pose: Pose, ring: Float, scatter: Float, sparks: Int) {
        val height = middle(pose)
        val body = body(pose.scale)
        if (ring > 0f && ring < 1f) {
            val radius = (0.5f + 1.6f * Ease.out(ring)) * body
            effects += Effect.Ring(pose.x, height, radius, 1f, 1f + 3f * (1f - ring), 0.85f * (1f - ring), Ink.BEAT)
        }
        if (scatter > 0f && scatter < 1f) {
            for (index in 0 until sparks) {
                val angle = index * 360f / sparks + 30f * chance(index)
                val reach = (0.6f + 1.5f * Ease.out(scatter)) * body * (0.7f + 0.6f * chance(index + sparks))
                val x = pose.x + cos(angle.radians) * reach
                val y = height + sin(angle.radians) * reach - scatter * scatter * body
                effects += Effect.Speck(x, y, 0.1f * (1f - scatter) * body, 1f - scatter, Ink.BEAT)
            }
        }
    }

    // A number from 0 up to 1 that is always the same for the same beat and the same
    // index: scatter that looks thrown, and yet is where it was when playback comes back.
    private fun chance(index: Int): Float = scatter(seed * 374761393 + index * 668265263)

    // Where in its breathing a figure is when the clock starts. Ids are `v1`, `v2`, `v3`:
    // nearly the same string, so they are well stirred first, or everyone would breathe
    // and hop together.
    private fun phaseOf(id: String): Float = scatter(id.hashCode() * 668265263) * TURN

    private fun scatter(value: Int): Float {
        var hash = (value xor (value ushr 13)) * 1274126177
        hash = hash xor (hash ushr 16)
        return (hash and 0xFFFFFF) / 16777216f
    }

    private val Float.radians: Float get() = this * PI.toFloat() / 180f

    /**
     * §9.2: "one primitive, retimed and re-effected per operator." What is flung up as an
     * absorb happens is the operator's own sign.
     */
    private fun signOf(op: Func): String = when (op) {
        Func.ADD -> "+"
        Func.SUBTRACT, Func.NEGATE -> "-"
        // §9.6 writes a product with a dot, which at this size is a speck. The cross is the same operator, legible.
        Func.MULTIPLY -> "×"
        Func.DIVIDE -> "/"
        Func.ABS -> "| |"
        Func.POW -> "^"
        Func.ROOT -> "√"
    }

    private companion object {
        const val TURN = 2f * PI.toFloat()

        /** Fainter than this and a figure is not on the stage at all. */
        const val UNSEEN = 0.001f

        /** How far above the top of the stage a falling value starts. */
        const val DROP_FROM = 12f

        // The moments within a beat, from 0 to 1, that more than one move is timed against.
        /** A falling value touches the floor. */
        const val LAND = 0.46f

        /** A copy stepping out of a citizen touches the floor. */
        const val STEP_IN = 0.62f

        /** The operands of an absorb meet. */
        const val MEET = 0.44f

        /** The result of an absorb is back on the floor. */
        const val EMERGED = 0.80f

        /** A figure being rewritten leaves the floor. */
        const val LEAP = 0.16f

        /** A newly named citizen reaches its place at the edge. */
        const val HOME = 0.88f

        const val SPARKS = 14
        const val WISPS = 8
        const val SHARDS = 7

        /** How fast a value shudders as it becomes undefined, in radians over the beat. */
        const val SHUDDER = 88f

        /** How long an idle hop lasts, in seconds. */
        const val HOP = 0.42f
    }
}
