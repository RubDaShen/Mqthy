package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.ComputedType
import com.rubdashen.mqthy.Event
import com.rubdashen.mqthy.TypeName

/**
 * README §9.1 — one value standing in the world.
 *
 * There is no distinction between citizens and anything else: every value is one of
 * these, and the only difference is lifespan. A figure with a [name] persists and rests
 * at the edge of the arena; one without is short-lived, wears its [display], and is
 * absorbed by the next operation.
 */
class Figure internal constructor(
    /** The id this value goes by in the event stream. */
    val id: String,
    display: String,
    type: ComputedType,
    /** The citizen this is a copy of, when it stepped in by reference. */
    val copyOf: String?,
) {
    /** What it reads as right now. A rewrite re-letters this; it does not replace the figure. */
    var display: String = display
        internal set

    var type: ComputedType = type
        internal set

    /** Set once it has been bound. */
    var name: String? = null
        internal set

    /** §3 — the annotation it was bound under, if one was written. */
    var declaredType: TypeName? = null
        internal set

    /**
     * §3 — the type its name goes by: the annotation where there is one and the value
     * passed it, what the value is otherwise. `val m: integer = 3` is an `integer` named
     * `m`, though [type] goes on saying the value is a `natural`.
     */
    val nameType: ComputedType
        get() {
            val declared = declaredType
            return if (declared != null && type is ComputedType.Numeric) ComputedType.Numeric(declared) else type
        }

    val isCitizen: Boolean get() = name != null

    /** §5 — `undefined`: a ghost figure that ghosts whatever it touches. */
    val isGhost: Boolean get() = type is ComputedType.Undefined

    override fun toString(): String = (name?.let { "$it = " } ?: "") + display + " : " + type.sourceName
}

/**
 * README §8, §9 — who is standing where, after some number of beats.
 *
 * This is the world's whole knowledge of the program, and it comes from the event stream
 * and nothing else: the world cannot reach back into the evaluator, and has no need to.
 * Each event says precisely what changes.
 *
 * It holds no positions and no timing. Those belong to the animation; this is the cast.
 */
class WorldState {

    private val figures = LinkedHashMap<String, Figure>()
    private val named = ArrayList<Figure>()

    /** The unnamed values in the arena, in the order they arrived. */
    val arena: List<Figure> get() = figures.values.filter { !it.isCitizen }

    /** The named values at the edges, in the order they were named. */
    val citizens: List<Figure> get() = named

    operator fun get(id: String): Figure? = figures[id]

    fun apply(event: Event) {
        when (event) {
            // The brackets move the camera, not the cast.
            is Event.Begin, is Event.End -> Unit

            is Event.Spawn -> figures[event.valueId] = Figure(event.valueId, event.display, event.type, event.name)

            is Event.Absorb -> {
                // Operands are consumed and a result emerges. When the result is one of
                // the operands it is a ghost, taking the others in and remaining.
                for (operand in event.operandIds) {
                    if (operand != event.resultId) figures.remove(operand)
                }
                val survivor = figures[event.resultId]
                if (survivor == null) {
                    figures[event.resultId] = Figure(event.resultId, event.display, event.type, copyOf = null)
                } else {
                    survivor.display = event.display
                    survivor.type = event.type
                }
            }

            // One character, re-lettering itself.
            is Event.Simplify -> figures[event.valueId]?.let {
                it.display = event.displayAfter
                it.type = event.type
            }

            is Event.Undefined -> figures[event.valueId]?.let {
                it.display = GHOST
                it.type = ComputedType.Undefined(event.reason)
            }

            is Event.Bind -> figures[event.valueId]?.let {
                it.name = event.name
                it.declaredType = event.declaredType
                it.type = event.computedType
                named += it
            }
        }
    }

    companion object {
        /** What an undefined value reads as. Its reason is for the thought bubble (§9.6). */
        const val GHOST = "undefined"

        /** The world once beats `0..through` have happened; an empty one for `through < 0`. */
        fun after(beats: List<Beat>, through: Int): WorldState {
            val state = WorldState()
            for (index in 0..minOf(through, beats.lastIndex)) state.apply(beats[index].event)
            return state
        }
    }
}
