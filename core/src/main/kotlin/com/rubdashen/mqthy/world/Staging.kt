package com.rubdashen.mqthy.world

/**
 * README §9.3 — the build of a figure, at full size: "the variable's name (or rendered
 * value) as a glyph with limbs". The glyph is the body; these are the limbs' lengths and
 * the room the body takes, in the same units the stage is measured in.
 */
internal object Build {
    /** The height of the body: the line the glyph is lettered on. */
    const val BODY = 46f
    const val LEG = 30f
    const val ARM = 26f

    /** How thick a limb is: about the weight of a stroke of the glyph, so that the two belong together. */
    const val LIMB = 4f

    /** How high a ghost hangs in the air (§5): it has no legs to stand on. */
    const val HOVER = 12f

    /** A figure is given room for at least this many characters, however little it wears. */
    const val LEAST_CELLS = 2

    /** The room a figure needs beside its body, for its arms and for the next figure's. */
    const val ELBOW_ROOM = 48f

    /** The same, around the line under its feet. */
    const val CAPTION_ROOM = 28f

    /** How far below the floor that line is lettered. */
    const val CAPTION_DROP = 24f
}

/** A place to stand: where the feet go, how big the figure is, and whether its caption shows. */
data class Spot(val x: Float, val y: Float, val scale: Float, val captioned: Boolean)

/** Where everybody stands, and who there was no room for. */
class Arrangement internal constructor(
    private val spots: Map<String, Spot>,
    /** Unnamed values, earliest first, that the arena had no room to show. */
    val arenaLeftOut: Int,
    /** Named values, earliest first, that the edge had no room to show. */
    val edgeLeftOut: Int,
) {
    /** Where the figure called [id] stands, or `null` if it has no place on the stage. */
    operator fun get(id: String): Spot? = spots[id]

    val size: Int get() = spots.size
}

/**
 * README §9.1 — where everybody stands.
 *
 * "Named values persist, wear their name, and rest at the edges of the arena. Unnamed
 * values are short-lived, wear their rendered value, and spawn in the arena." So there
 * are two floors: the arena's, where the action is, and the edge below and in front of
 * it, where the citizens wait at a smaller size.
 *
 * A row that is too long for the stage gives ground in three steps — first the captions
 * go, then everyone shrinks, and only then are the earliest left out.
 *
 * This is arithmetic on sizes handed in from outside. It knows nothing of fonts or of the
 * window, only how wide one character is.
 */
internal class Staging(
    val width: Float,
    val height: Float,
    /** The width of one character of what a figure wears, at full size. */
    val cell: Float,
    /** The width of one character of the line under its feet. */
    private val captionCell: Float,
) {
    /** The floor the citizens rest on: near the bottom, with room under it for their captions. */
    val edgeFloor: Float = Build.CAPTION_DROP + 8f

    /** The floor of the arena: above the citizens' heads, and never so high that there is no sky to fall from. */
    val arenaFloor: Float = maxOf(
        edgeFloor + EDGE_SCALE * (Build.LEG + Build.BODY) + HEADROOM + Build.CAPTION_DROP,
        height * ARENA_HEIGHT,
    )

    private val room: Float = width - 2 * MARGIN

    fun arrange(world: WorldState): Arrangement {
        val spots = HashMap<String, Spot>()
        val arenaLeftOut = row(world.arena, arenaFloor, ARENA_SCALE, ARENA_LEAST, spots)
        val edgeLeftOut = row(world.citizens, edgeFloor, EDGE_SCALE, EDGE_LEAST, spots)
        return Arrangement(spots, arenaLeftOut, edgeLeftOut)
    }

    /** The width of a figure's body at full size, with the room its arms need. */
    private fun body(lettering: Lettering): Float =
        maxOf(lettering.label.length, Build.LEAST_CELLS) * cell + Build.ELBOW_ROOM

    private fun caption(lettering: Lettering): Float = lettering.caption.length * captionCell + Build.CAPTION_ROOM

    /**
     * Sets [figures] out in a centred row on [floor], and returns how many of the
     * earliest had to be left out.
     */
    private fun row(
        figures: List<Figure>,
        floor: Float,
        full: Float,
        least: Float,
        into: MutableMap<String, Spot>,
    ): Int {
        val letterings = figures.map { lettering(it) }

        // First choice: everyone at full size, each with its caption.
        var captioned = true
        var scale = full
        var widths = letterings.map { maxOf(body(it) * full, caption(it)) }

        if (widths.sum() > room) {
            // Second: the captions go, and then everyone shrinks, down to a least size.
            captioned = false
            val bodies = letterings.map { body(it) }
            scale = (room / bodies.sum()).coerceIn(least, full)
            widths = bodies.map { it * scale }
        }

        // Last: the earliest are left out, the latest being the ones the action is about.
        var first = 0
        var total = widths.sum()
        while (total > room && first < figures.size - 1) {
            total -= widths[first]
            first++
        }

        var left = (width - total) / 2f
        for (index in first until figures.size) {
            into[figures[index].id] = Spot(left + widths[index] / 2f, floor, scale, captioned)
            left += widths[index]
        }
        return first
    }

    companion object {
        /** Clear space at each side of the stage. */
        const val MARGIN = 16f

        const val ARENA_SCALE = 1f
        const val ARENA_LEAST = 0.5f
        const val EDGE_SCALE = 0.72f
        const val EDGE_LEAST = 0.42f

        /** How far up the stage the arena's floor is, when the stage is tall enough to choose. */
        const val ARENA_HEIGHT = 0.4f

        /** Space kept clear above a citizen's head, so that its little hops stay under the arena's captions. */
        const val HEADROOM = 16f
    }
}
