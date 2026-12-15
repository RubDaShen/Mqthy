package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.ComputedType
import com.rubdashen.mqthy.Event
import com.rubdashen.mqthy.TypeName

/**
 * A beat in words: what kind of thing happened, the one line that says it, and anything
 * worth adding underneath.
 *
 * Until the world has characters to show a beat with (build order step 9), this is how a
 * beat is shown at all. After that it is still the caption track.
 */
class Narration(val verb: String, val headline: String, val notes: List<String>)

/** README §8.1 — each kind of event, said plainly. */
fun narrate(event: Event): Narration = when (event) {
    is Event.Spawn -> Narration(
        verb = "spawn",
        headline = event.display,
        notes = listOfNotNull(
            event.name?.let { "a copy of $it steps in; $it stays where it is" },
            event.type.phrase,
        ),
    )

    is Event.Absorb -> Narration(
        verb = "absorb",
        headline = "${event.op.surfaceName} → ${event.display}",
        notes = listOfNotNull(
            event.caption,
            event.loweredForm?.let { "lowered: $it" },
            event.type.phrase,
        ),
    )

    is Event.Simplify -> Narration(
        verb = "simplify",
        headline = "${event.displayBefore} → ${event.displayAfter}",
        notes = listOf(
            "rule ${event.rule.number}: ${event.rule.explanation}",
            "now ${event.type.phrase}",
        ),
    )

    is Event.Bind -> {
        val declared = event.declaredType
        when (val computed = event.computedType) {
            // A ghost is named for what it is, whatever it was declared as.
            is ComputedType.Undefined -> Narration(
                verb = "bind",
                headline = "${event.name} : ${computed.sourceName}",
                notes = listOfNotNull(declared?.let { "declared ${it.sourceName}" }),
            )

            // §3: the name goes by its annotation; the value keeps its own type.
            is ComputedType.Numeric -> Narration(
                verb = "bind",
                headline = "${event.name} : ${(declared ?: computed.type).sourceName}",
                notes = listOf(
                    when (declared) {
                        null -> "no annotation, so its type is its computed type"
                        computed.type -> "declared ${declared.sourceName}, and it is one"
                        else -> "declared ${declared.sourceName}; the value itself is ${computed.phrase}"
                    },
                ),
            )
        }
    }

    is Event.Undefined -> Narration(
        verb = "undefined",
        headline = event.reason.sourceName,
        notes = listOf("the value becomes a ghost, and ghosts whatever it touches"),
    )

    is Event.Begin -> Narration("begin", event.nodeKind, emptyList())

    is Event.End -> Narration("end", "", emptyList())
}

/** `a natural`, `an integer` — or, for a ghost, the reason it is one. */
internal val ComputedType.phrase: String
    get() = when (this) {
        is ComputedType.Numeric -> (if (type == TypeName.INTEGER) "an " else "a ") + type.sourceName
        is ComputedType.Undefined -> "undefined (${reason.sourceName})"
    }
