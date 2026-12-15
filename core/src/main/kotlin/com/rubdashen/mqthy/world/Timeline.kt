package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.Event
import com.rubdashen.mqthy.Span
import java.util.IdentityHashMap
import kotlin.math.ceil
import kotlin.math.floor

/**
 * README §9.4 — "default 0.5s per beat, held in config, with a speed control:
 * 1× / 2× / 8×."
 */
data class PlaybackConfig(
    /** How long one beat lasts at 1×. */
    val secondsPerBeat: Float = 0.5f,
    /** The speeds the control steps through, slowest first. */
    val speeds: List<Int> = listOf(1, 2, 8),
) {
    init {
        require(secondsPerBeat > 0f) { "a beat has to last some time, got $secondsPerBeat s" }
        require(speeds.isNotEmpty() && speeds.all { it > 0 }) { "speeds must be positive, got $speeds" }
    }
}

/**
 * README §9.4 — "a beat is one event, not one node": an event worth watching, together
 * with where in the nesting it happens.
 */
class Beat internal constructor(
    val index: Int,
    val event: Event,
    /** Every `BEGIN` still open when this happens, outermost first. Never empty. */
    val path: List<Event.Begin>,
) {
    /** The innermost open `BEGIN` — what the camera follows. */
    val frame: Event.Begin get() = path.last()

    /** The declaration it all belongs to. */
    val declaration: Event.Begin get() = path.first()

    /** The source this beat is about — what the editor half highlights. */
    val span: Span
        get() = when (event) {
            is Event.Spawn -> event.span
            is Event.Absorb -> event.span
            is Event.Simplify -> event.span
            is Event.Bind -> event.span
            is Event.Undefined -> event.span
            is Event.Begin -> event.span
            is Event.End -> frame.span
        }

    /** The value this beat happens to: the one that enters, emerges, re-letters or is named. */
    val subject: String
        get() = when (event) {
            is Event.Spawn -> event.valueId
            is Event.Absorb -> event.resultId
            is Event.Simplify -> event.resultId
            is Event.Bind -> event.valueId
            is Event.Undefined -> event.valueId
            is Event.Begin, is Event.End -> error("a bracket is not a beat, and happens to no value")
        }
}

/**
 * README §8, §9.4 — the event stream, played back on the world's own clock.
 *
 * Evaluation is instantaneous; playback is timed. The evaluator has already finished by
 * the time this exists, which is the whole reason playback can pause, step and scrub: it
 * is only ever a position in a list that will not change.
 *
 * That position is measured in beats. Beat `i` occupies `[i, i + 1)`, so the whole part
 * says which beat is playing and the fraction says how far through it is; position `k`
 * exactly is the moment when `k` beats have happened and the next has not begun. A
 * timeline is pure arithmetic — no window, no GL — and whatever draws the world reads
 * [shown] and [shownProgress] from it each frame.
 *
 * It never changes its events. §9.4's re-run policy is to cancel the running timeline,
 * clear the world and replay from zero, so a new run is simply a new `Timeline`.
 */
class Timeline(events: List<Event>, val config: PlaybackConfig = PlaybackConfig()) {

    // Filled in by beatsOf, so it has to exist first. Keyed by the frame itself and not by its
    // id, because ids start again from 1 in every run.
    private val extents = IdentityHashMap<Event.Begin, IntRange>()

    /** The beats, in order: every event except the `BEGIN`/`END` that give the stream its shape. */
    val beats: List<Beat> = beatsOf(events)

    /** One of [PlaybackConfig.speeds]. */
    var speed: Int = config.speeds.first()
        set(value) {
            require(value in config.speeds) { "speed must be one of ${config.speeds}, got $value" }
            field = value
        }

    var isPlaying: Boolean = beats.isNotEmpty()
        private set

    /** Where playback is, in beats: from `0` to `beats.size`. */
    var position: Double = 0.0
        private set

    /** Every beat has played to its end. */
    val isFinished: Boolean get() = position >= beats.size

    /** The beat that is playing, or was last to play; `-1` when there are none. */
    val index: Int get() = if (beats.isEmpty()) -1 else minOf(position.toInt(), beats.lastIndex)

    /** How far through the current beat playback is, from `0` to `1`. */
    val progress: Float
        get() = when {
            beats.isEmpty() -> 0f
            isFinished -> 1f
            else -> (position - floor(position)).toFloat()
        }

    val current: Beat? get() = beats.getOrNull(index)

    /** Playback is standing still exactly between two beats — or before the first, or after the last. */
    val isAtRest: Boolean get() = !isPlaying && position == floor(position)

    /**
     * The beat on show.
     *
     * While one is playing, or frozen part-way through, it is that one. At rest between
     * two it is the one that has just *finished*: somebody stepping through wants to look
     * at what the step did, not at what the next one is about to do. Before anything has
     * happened there is none.
     */
    val shown: Beat? get() = if (isAtRest) beats.getOrNull(position.toInt() - 1) else current

    /** How far through [shown] playback is: all the way, when at rest after it. */
    val shownProgress: Float get() = if (isAtRest) 1f else progress

    /**
     * The beats that happen inside [frame], nested frames included — how long the camera
     * stays on a subexpression, and what a montage would skip (§8).
     */
    fun extent(frame: Event.Begin): IntRange = extents[frame] ?: IntRange.EMPTY

    /** Where a step forward is to stop, while one is under way. */
    private var stepTo: Double? = null

    /** Moves playback on by [deltaSeconds] of real time. Does nothing while paused. */
    fun update(deltaSeconds: Float) {
        if (!isPlaying || deltaSeconds <= 0f) return
        val end = stepTo ?: beats.size.toDouble()
        position = minOf(end, position + deltaSeconds.toDouble() * speed / config.secondsPerBeat)
        if (position >= end) {
            isPlaying = false
            stepTo = null
        }
    }

    /** Resumes — or, at the end, starts again from the top. */
    fun play() {
        stepTo = null
        if (isFinished) restart() else isPlaying = true
    }

    fun pause() {
        stepTo = null
        isPlaying = false
    }

    fun toggle() {
        if (isPlaying) pause() else play()
    }

    /**
     * Plays to the end of the beat it is in, and stops there.
     *
     * A step is watched, not jumped: the beat happens at its usual speed. Asking again
     * before it is over finishes it on the spot and starts the next, so tapping quickly
     * still lands on beats, one for each tap.
     */
    fun stepForward() {
        stepTo?.let { position = it }
        stepTo = null
        if (isFinished) {
            isPlaying = false
            return
        }
        stepTo = floor(position) + 1
        isPlaying = true
    }

    /** Goes back, at once, to before the beat it is in — or before the last one, when at rest. */
    fun stepBack() {
        stepTo = null
        isPlaying = false
        position = maxOf(0.0, ceil(position) - 1)
    }

    /**
     * Scrubs to the moment when [beat] beats have happened. Playback carries on from
     * there if it was playing; a step that was under way is called off, and it rests.
     */
    fun seek(beat: Int) {
        if (stepTo != null) isPlaying = false
        stepTo = null
        position = beat.coerceIn(0, beats.size).toDouble()
    }

    fun restart() {
        stepTo = null
        position = 0.0
        isPlaying = beats.isNotEmpty()
    }

    /** The speed control: 1× → 2× → 8× → 1×. */
    fun cycleSpeed() {
        speed = config.speeds[(config.speeds.indexOf(speed) + 1) % config.speeds.size]
    }

    private fun beatsOf(events: List<Event>): List<Beat> {
        val open = ArrayList<Event.Begin>()
        val opened = ArrayList<Int>() // for each open frame, the number of beats before it
        val beats = ArrayList<Beat>()
        for (event in events) {
            when (event) {
                is Event.Begin -> {
                    open += event
                    opened += beats.size
                }

                is Event.End -> {
                    val frame = open.removeAt(open.lastIndex)
                    extents[frame] = opened.removeAt(opened.lastIndex) until beats.size
                }

                else -> beats += Beat(beats.size, event, path = open.toList())
            }
        }
        return beats
    }
}
