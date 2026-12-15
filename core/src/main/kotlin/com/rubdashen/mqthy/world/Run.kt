package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.MqthyCompileError
import com.rubdashen.mqthy.evaluate
import java.util.Locale

/**
 * README §9.4 — one press of Run: a program's text, and what came of it.
 *
 * Either the text is a program, and there is a [timeline] to play; or it is not, and
 * there is the [error] to show instead and nothing to play at all. §5 draws that line: a
 * textual failure fails the compile, while a mathematical one is a value like any other
 * and plays as beats.
 *
 * The evaluator has finished by the time this exists. Everything after is playback.
 */
class Run(val source: String, config: PlaybackConfig = PlaybackConfig()) {

    /** The text, in the lines and columns it is drawn in. */
    val layout = SourceLayout(source)

    /** §5 — why the text is not a program, when it is not. */
    val error: MqthyCompileError?

    val timeline: Timeline

    init {
        var failure: MqthyCompileError? = null
        val events = try {
            evaluate(source).events
        } catch (thrown: MqthyCompileError) {
            failure = thrown
            emptyList()
        }
        error = failure
        timeline = Timeline(events, config)
    }

    // The few worlds last asked for. A beat is drawn from the one before it and the one
    // after, over and over until the next beat, so two or three are all that is ever wanted.
    private val worlds = object : LinkedHashMap<Int, WorldState>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, WorldState>): Boolean = size > WORLDS_KEPT
    }

    /**
     * Who is standing where once [beats] beats have happened.
     *
     * It is rebuilt from the beats rather than kept up to date, which is what makes
     * stepping backwards and scrubbing free — the world is a function of the position.
     */
    fun worldAfter(beats: Int): WorldState = worlds.getOrPut(beats) { WorldState.after(timeline.beats, beats - 1) }

    /** Who is standing where once the beat on show has happened: an empty world, before the first. */
    val world: WorldState get() = worldAfter((timeline.shown?.index ?: -1) + 1)

    /**
     * §9.4's re-run policy: "cancel the running timeline, clear the world, replay from
     * zero". Nothing of this run survives into the next except the speed it was left at,
     * which is a setting of the controls and not a part of the world.
     */
    fun again(source: String): Run = Run(source, timeline.config).also { it.timeline.speed = timeline.speed }

    /** Playback as plain text: where it is, who is standing where, and what is being said. */
    fun describe(): String = buildString {
        val beat = timeline.shown
        append("beat: ")
        append(
            when {
                timeline.beats.isEmpty() -> "none"
                beat == null -> "0 of ${timeline.beats.size}"
                else -> "${beat.index + 1} of ${timeline.beats.size}"
            },
        )
        append(" | position: ").append(String.format(Locale.ROOT, "%.3f", timeline.position))
        append(" | ").append(
            when {
                timeline.isPlaying -> "playing"
                timeline.isFinished -> "done"
                else -> "paused"
            },
        )
        append(" | speed: ").append(timeline.speed).append(NEWLINE)

        append("arena: ").append(world.arena.joinToString(" | ")).append(NEWLINE)
        append("citizens: ").append(world.citizens.joinToString(" | ")).append(NEWLINE)

        if (beat != null) {
            val narration = narrate(beat.event)
            append("saying: ").append(narration.verb).append(": ").append(narration.headline).append(NEWLINE)
            narration.notes.forEach { append("  note: ").append(it).append(NEWLINE) }
            append("in: ").append(beat.path.joinToString(" > ") { it.nodeKind }).append(NEWLINE)
            append("span: ").append(source.substring(beat.span.offset, beat.span.endOffset)).append(NEWLINE)
        }
        error?.let { append("error: ").append(it.format(source)).append(NEWLINE) }
    }

    private companion object {
        val NEWLINE = Char(10)
        const val WORLDS_KEPT = 4
    }
}
