package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.ComputedType

/**
 * README §9.1 — what a figure is lettered with: the glyph it wears, and the smaller line
 * that goes under its feet.
 *
 * A named value wears its name; an unnamed one wears its rendered value. The line
 * underneath says the rest: for a citizen, the value and the type its name goes by; for
 * anything else, its type, and whose copy it is.
 */
class Lettering(val label: String, val caption: String) {
    override fun toString(): String = "$label ($caption)"
}

internal fun lettering(figure: Figure): Lettering {
    val name = figure.name
    val reason = (figure.type as? ComputedType.Undefined)?.reason?.sourceName
    val type = figure.type.sourceName
    val nameType = figure.nameType.sourceName

    // A value can be any length — 2 to the 400th is 121 digits — so what a figure shows
    // of one is cut short. The whole of it is for the thought bubble (§9.5).
    val label = cut(name ?: figure.display, LABEL_CELLS)
    val caption = when {
        name == null -> (reason ?: type) + (figure.copyOf?.let { " · copy of ${cut(it, LABEL_CELLS)}" } ?: "")
        reason != null -> "${figure.display} · $reason"
        nameType == type -> "${cut(figure.display, VALUE_CELLS)} : $type"
        // §3: the name goes by its annotation, and the value goes on being what it is.
        else -> "${cut(figure.display, VALUE_CELLS)} : $nameType (${figure.type.phrase})"
    }
    return Lettering(label, caption)
}

/** The most characters a figure shows of what it wears, and of a value under a name. */
internal const val LABEL_CELLS = 24
internal const val VALUE_CELLS = 40

internal const val ELLIPSIS = "…"

/** [text], cut short with an ellipsis where it would not fit in [cells]. */
internal fun cut(text: String, cells: Int): String = when {
    text.length <= cells -> text
    cells <= 0 -> ""
    else -> text.take(cells - 1) + ELLIPSIS
}
