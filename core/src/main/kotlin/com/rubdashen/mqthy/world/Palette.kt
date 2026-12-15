package com.rubdashen.mqthy.world

import com.badlogic.gdx.graphics.Color
import com.rubdashen.mqthy.Event
import com.rubdashen.mqthy.Syntax

/**
 * One colour at the strengths the screen needs it at. Each is a flat, opaque colour —
 * already mixed with the page it sits on — so that nothing drawn here depends on
 * blending.
 */
internal class Tone(hex: String, page: Color) {
    /** The colour itself: the marks a beat leaves in the air, an underline, what a problem is told in. */
    val full: Color = Color.valueOf(hex)

    /** A wash of it, pale enough that text stays readable on top. */
    val soft: Color = Color(page).lerp(full, 0.30f)
}

/** The screen's colours. Each kind of beat has its own, used wherever that beat shows up. */
internal object Palette {
    /** The world: black, as a stage is before anyone is on it. */
    val world: Color = Color.valueOf("000000")

    /** The floors the world's figures stand on. */
    val floor: Color = Color.valueOf("3a3a3a")

    /**
     * The code panel: the bar across its top, the page under that, and the rule down the
     * page. The first two are the colours the panel's rounded corners are drawn in, in the
     * sprite atlas: what is filled in between the corners has to be the very same.
     */
    val bar: Color = Color.valueOf("191918")
    val page: Color = Color.valueOf("313131")
    val rule: Color = Color.valueOf("686868")

    /** What a button is tinted with while it is held down. */
    val pressed: Color = Color.valueOf("b4b4b4")

    /** And when there is nothing it could do — no size smaller, say: it fades into the bar. */
    val unavailable: Color = Color(1f, 1f, 1f, 0.35f)

    val text: Color = Color.valueOf("d0d0d0")
    val muted: Color = Color.valueOf("858585")
    val accent: Color = Color.valueOf("f2c14e")

    val spawn = Tone("7bd88f", page)
    val absorb = Tone("6cb6ff", page)
    val simplify = Tone("c792ea", page)
    val bind = Tone("f2c14e", page)
    val undefined = Tone("ff7b72", page)

    /** For when no beat is playing: the run is over, or there was nothing to run. */
    val idle = Tone("858585", page)

    fun of(event: Event): Tone = when (event) {
        is Event.Spawn -> spawn
        is Event.Absorb -> absorb
        is Event.Simplify -> simplify
        is Event.Bind -> bind
        is Event.Undefined -> undefined
        is Event.Begin, is Event.End -> idle
    }

    /** Text that is selected on the page. */
    val selection: Color = Color.valueOf("2f4f7a")
    private val type: Color = Color.valueOf("5fb7a8")
    private val punctuation: Color = Color.valueOf("a8a8a8")

    /**
     * README §15, step 10 — syntax highlighting.
     *
     * A piece of source is lettered in the colour of what it will do on the stage: a
     * number is the green of the spawn it becomes, a function or an operator the blue of
     * its absorb, a name the amber of the citizen it names. So the page is a promise of
     * the playback, and the eye already knows the colours when the beats come.
     */
    fun of(syntax: Syntax): Color = when (syntax) {
        Syntax.NUMBER -> spawn.full
        Syntax.FUNCTION, Syntax.OPERATOR -> absorb.full
        Syntax.DECLARED, Syntax.REFERENCE -> accent
        Syntax.TYPE -> type
        Syntax.KEYWORD, Syntax.PARAMETER -> muted
        Syntax.PUNCTUATION -> punctuation
        Syntax.UNKNOWN -> undefined.full
    }
}
