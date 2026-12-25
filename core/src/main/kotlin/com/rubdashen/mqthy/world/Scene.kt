package com.rubdashen.mqthy.world

import java.util.Locale

/**
 * README §9.3 — one figure at one instant: where it is, what it wears, and how it is
 * holding itself.
 *
 * Everything here is a plain number. Motion is made by the [Choreographer] setting these
 * from one frame to the next; drawing is done by something that only reads them. Nothing
 * in a pose remembers the frame before.
 */
class Pose internal constructor(
    /** The id of the value this is, as the event stream knows it. */
    val id: String,
) {
    /** What it wears: its name, or its rendered value (§9.1). */
    var label = ""
        internal set

    /** The smaller line under it. */
    var caption = ""
        internal set

    /** How much of that line shows: none while it is in the air, or when the row is too full for captions. */
    var captionAlpha = 1f
        internal set

    /** Where it stands, from the left of the stage: the middle of the foot of what it wears. */
    var x = 0f
        internal set

    /** The floor it stands on, from the bottom of the stage. The floor is never drawn; this is where it is. */
    var y = 0f
        internal set

    /** How far off that floor it is. */
    var lift = 0f
        internal set

    var scale = 1f
        internal set

    /**
     * Above zero it is wider and shorter; below, taller and thinner. Its breathing, and
     * the crouch before it rewrites itself: never a hop, which leaves it as stiff as it
     * was. Its foot stays where it is: it is the top that comes down or goes up.
     */
    var squash = 0f
        internal set

    /** `1` facing us, `0` edge-on: a turn about its own upright axis, which is how it is re-lettered. */
    var flip = 1f
        internal set

    /**
     * A turn in the plane of the screen, about its own middle, in degrees, anticlockwise.
     * This is the swing of a figure that is going somewhere: tipped back, its leading
     * edge up, for as long as it is off the floor. So it is above zero going right, and
     * below going left.
     */
    var turn = 0f
        internal set

    /**
     * How far its top is carried to one side while its foot stays put, as a part of its
     * height: above zero to the right, below to the left. It has no eyes, and this is how
     * it looks at something.
     */
    var lean = 0f
        internal set

    /** `0` not there, `1` there. */
    var alpha = 1f
        internal set

    /** `0` wearing a value, `1` wearing a name: what colour it is lettered in. */
    var named = 0f
        internal set

    /** `0` solid, `1` a ghost (§5): pale, and hanging in the air. */
    var ghost = 0f
        internal set

    override fun toString(): String = String.format(
        Locale.ROOT, "%s \"%s\" at %.1f,%.1f lift %.1f scale %.2f alpha %.2f turn %.0f lean %.2f",
        id, label, x, y, lift, scale, alpha, turn, lean,
    )
}

/** What a mark is drawn in. */
enum class Ink {
    /** The colour of the kind of beat being played. */
    BEAT,

    /** White: light itself. */
    LIGHT,

    /** The grey of dust and of ghosts. */
    DUST,
}

/**
 * README §9.3 — "heavy on visual effects". A mark that is not a figure: something a beat
 * leaves in the air for a moment. Like a [Pose] it is only numbers, worked out afresh for
 * every frame.
 */
sealed interface Effect {
    val alpha: Float
    val ink: Ink

    /** Light bursting from a point: two values becoming one. Drawn over the figures. */
    class Flash(
        val x: Float,
        val y: Float,
        val radius: Float,
        override val alpha: Float,
        override val ink: Ink,
    ) : Effect

    /**
     * A circle spreading from where something happened. [flatten] below `1` lays it down
     * on the floor, as the ripple of a landing.
     */
    class Ring(
        val x: Float,
        val y: Float,
        val radius: Float,
        val flatten: Float,
        val thickness: Float,
        override val alpha: Float,
        override val ink: Ink,
    ) : Effect

    /** A short streak, thrown out from an impact or trailing behind a fall. [angle] is in degrees. */
    class Streak(
        val x: Float,
        val y: Float,
        val angle: Float,
        val length: Float,
        val thickness: Float,
        override val alpha: Float,
        override val ink: Ink,
    ) : Effect

    /** A round speck: dust kicked up, or a spark. */
    class Speck(
        val x: Float,
        val y: Float,
        val radius: Float,
        override val alpha: Float,
        override val ink: Ink,
    ) : Effect

    /** The sign of an operation, flung up at the moment it happens. */
    class Sign(
        val text: String,
        val x: Float,
        val y: Float,
        val scale: Float,
        override val alpha: Float,
        override val ink: Ink,
    ) : Effect
}

/** README §9 — everything on the stage at one instant. */
class Scene internal constructor(
    /** The figures, back to front. */
    val poses: List<Pose>,
    /** Where the fast-moving ones were a moment ago, faintest first: the smear they leave behind them. */
    val trails: List<Pose>,
    val effects: List<Effect>,
    /** How far the whole stage is jolted sideways, when something has just hit something. */
    val shake: Float,
    /** The beat on show, whose colour the [Ink.BEAT] marks take; `null` when nothing has happened yet. */
    val beat: Beat?,
    /** The arrangement everything is settling into, for whoever has to say who was left out of it. */
    val arrangement: Arrangement,
) {
    operator fun get(id: String): Pose? = poses.firstOrNull { it.id == id }

    /** The stage in words, one figure to a line. */
    fun describe(): String = poses.joinToString(separator = "") { "  figure: $it" + Char(10) }
}
