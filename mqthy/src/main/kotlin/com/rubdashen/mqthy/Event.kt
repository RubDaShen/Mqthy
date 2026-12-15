package com.rubdashen.mqthy

/**
 * README §8 — one entry in the event stream.
 *
 * The evaluator does not render. It emits these, in order, and the world plays them back
 * on its own clock: evaluation is instantaneous, playback is timed. That separation buys
 * three things — the language is testable with no window, playback can pause, step and
 * scrub, and the world can never reach back into the evaluator. So an event is plain
 * data: ids, strings and names from fixed vocabularies, and nothing that could be asked
 * to compute.
 *
 * Events are **nested, not flat**. [Begin] and [End] bracket each declaration and each
 * call, and everything else names the frame it happened in. A flat log would lose the
 * shape of `(a + b) · c`; with frames, a camera can stay on one subexpression and a
 * montage can skip a whole one.
 *
 * Events come from the **surface** layer (§4.4.1 layer 1), never the canonical one. A
 * `subtract` is one [Absorb] whose `op` is `subtract`; the `-1` that lowering puts in is
 * scaffolding, and shows up only in that event's `loweredForm`.
 */
sealed interface Event {

    /**
     * Counts up from 1 in the order events happen — except on [End], which carries the
     * id of the [Begin] it closes.
     */
    val id: Int

    /**
     * §9.4 — "a beat is one event". Every event is one except the two that only give the
     * stream its shape: `add(1, multiply(3, 4))` is six beats and four brackets.
     */
    val isBeat: Boolean get() = this !is Begin && this !is End

    /**
     * Entering a declaration or a call. [nodeKind] uses the surface vocabulary —
     * `declaration`, or a function's own name such as `subtract` — so that the world has
     * one vocabulary to learn, the same one [Absorb.op] speaks.
     */
    data class Begin(
        override val id: Int,
        val parentId: Int?,
        val nodeKind: String,
        val span: Span,
    ) : Event

    /** Leaving it. */
    data class End(override val id: Int) : Event

    /**
     * A value steps into the arena: a literal, or — when [name] is set — a copy of the
     * named citizen being referred to. The citizen itself stays at the edge (§9.1); it
     * is the copy, with its own [valueId], that goes on to be absorbed.
     */
    data class Spawn(
        override val id: Int,
        val parentId: Int,
        val valueId: String,
        val display: String,
        val type: ComputedType,
        val span: Span,
        val name: String? = null,
    ) : Event

    /**
     * Operands are consumed and a result emerges — the one verb every operation is (§9.2).
     *
     * [display] must not spoil the answer. When rules are about to fire it is the
     * *un-simplified combination*, `√2 · √2`, and the [Simplify] events that follow morph
     * it; [type] describes that displayed form, so it is `real`, not the answer's type.
     * When nothing fires, [display] and [type] are simply the value's, and [caption]
     * spells out the arithmetic that was just watched: `3 · 4 = 12`.
     *
     * [caption] and [loweredForm] are for the screen. Tests do not assert on them.
     *
     * When an operand is `undefined`, the result *is* that operand: its id appears in
     * [operandIds] and again as [resultId]. The ghost takes the others in and remains.
     */
    data class Absorb(
        override val id: Int,
        val parentId: Int,
        val operandIds: List<String>,
        val resultId: String,
        val op: Func,
        val display: String,
        val type: ComputedType,
        val caption: String?,
        val loweredForm: String?,
        val span: Span,
    ) : Event

    /**
     * One rule firing: a rewrite in place.
     *
     * A chain of these is one character re-lettering itself, not a relay of new ones.
     * The forms in between — the `2¹` of `√2 · √2 → 2¹ → 2` — are never built, so they
     * have no id to refer to; they exist only as [displayBefore] and [displayAfter].
     * [valueId] and [resultId] are therefore the same id, on every step of a chain: the
     * id the preceding [Absorb] gave its result.
     *
     * [type] describes what is displayed after this step. Only the last step of a chain
     * shows the finished value, so only the last step carries its type.
     *
     * Tests assert on [rule]'s id. [caption] is prose and free to be reworded.
     */
    data class Simplify(
        override val id: Int,
        val parentId: Int,
        val valueId: String,
        val resultId: String,
        val rule: Rule,
        val caption: String,
        val displayBefore: String,
        val displayAfter: String,
        val type: ComputedType,
        val span: Span,
    ) : Event

    /**
     * A value becomes a named citizen. It carries both of §3's types: the annotation as
     * written, and what the value itself turned out to be.
     */
    data class Bind(
        override val id: Int,
        val parentId: Int,
        val valueId: String,
        val name: String,
        val declaredType: TypeName?,
        val computedType: ComputedType,
        val span: Span,
    ) : Event

    /**
     * A value became `undefined`. Emitted once, where it happens: after the [Absorb] of
     * the call that had no value, or before the [Bind] whose annotation the value did
     * not fit. An `undefined` passing through later operations does not become
     * undefined again, so it is not announced again.
     */
    data class Undefined(
        override val id: Int,
        val parentId: Int,
        val valueId: String,
        val reason: UndefinedReason,
        val span: Span,
    ) : Event
}

// ---------------------------------------------------------------------------- JSON

/**
 * README §8.2 — the event as one JSON object, in the shape of the sample trace.
 *
 * The two display-only fields and a spawn's `name` are left out when they have nothing
 * to say; everything else is always present, `null` included.
 */
fun Event.toJson(): String = when (this) {
    is Event.Begin -> Json("BEGIN")
        .number("id", id).number("parentId", parentId).string("nodeKind", nodeKind).span(span).done()

    is Event.End -> Json("END").number("id", id).done()

    is Event.Spawn -> Json("SPAWN")
        .number("id", id).number("parentId", parentId).string("valueId", valueId)
        .string("display", display).string("type", type.sourceName).optional("name", name).span(span).done()

    is Event.Absorb -> Json("ABSORB")
        .number("id", id).number("parentId", parentId).strings("operandIds", operandIds)
        .string("resultId", resultId).string("op", op.surfaceName).string("display", display)
        .string("type", type.sourceName).optional("caption", caption).optional("loweredForm", loweredForm)
        .span(span).done()

    is Event.Simplify -> Json("SIMPLIFY")
        .number("id", id).number("parentId", parentId).string("valueId", valueId).string("resultId", resultId)
        .string("ruleId", rule.id).string("caption", caption).string("displayBefore", displayBefore)
        .string("displayAfter", displayAfter).string("type", type.sourceName).span(span).done()

    is Event.Bind -> Json("BIND")
        .number("id", id).number("parentId", parentId).string("valueId", valueId).string("name", name)
        .string("declaredType", declaredType?.sourceName).string("computedType", computedType.sourceName)
        .span(span).done()

    is Event.Undefined -> Json("UNDEFINED")
        .number("id", id).number("parentId", parentId).string("valueId", valueId)
        .string("reason", reason.sourceName).span(span).done()
}

/** The whole stream as a JSON array, one event to a line. */
fun List<Event>.toJson(): String =
    if (isEmpty()) "[]" else joinToString(separator = ",\n  ", prefix = "[\n  ", postfix = "\n]") { it.toJson() }

private const val QUOTE = '"'

// Built from its code so that this file holds no escape sequences at all.
private val BACKSLASH = Char(92)

/** Just enough JSON to write an event with, so that `mqthy` keeps depending on nothing. */
private class Json(kind: String) {

    private val text = StringBuilder("{").append(quoted("kind")).append(':').append(quoted(kind))

    fun string(name: String, value: String?): Json = raw(name, if (value == null) "null" else quoted(value))

    fun optional(name: String, value: String?): Json = if (value == null) this else string(name, value)

    fun number(name: String, value: Int?): Json = raw(name, value?.toString() ?: "null")

    fun strings(name: String, values: List<String>): Json =
        raw(name, values.joinToString(",", "[", "]") { quoted(it) })

    /** `[line, column, length]`, the triple §7 puts on every event. */
    fun span(span: Span): Json = raw("span", span.toTriple().joinToString(",", "[", "]"))

    fun done(): String = text.append('}').toString()

    private fun raw(name: String, value: String): Json {
        text.append(',').append(quoted(name)).append(':').append(value)
        return this
    }

    private companion object {
        fun quoted(text: String): String = buildString {
            append(QUOTE)
            for (character in text) {
                when {
                    character == QUOTE || character == BACKSLASH -> append(BACKSLASH).append(character)
                    character < ' ' -> append(BACKSLASH).append('u').append(character.code.toString(16).padStart(4, '0'))
                    else -> append(character)
                }
            }
            append(QUOTE)
        }
    }
}
