package com.rubdashen.mqthy

/**
 * README §6 — the v0.1 simplification rule set. **Exactly these five.**
 *
 * §8 gives "rewrite" a precise meaning: a `SIMPLIFY` fires if and only if one of these
 * fired. The other things a constructor does — folding rational coefficients, collapsing
 * identities, flattening, sorting — are not rewrites and never appear here. So `3 · 4`
 * becoming `12` is arithmetic, and so is `2³` becoming `8`; `√2 · √2` becoming `2` is
 * rules 4 and 1.
 *
 * [id] is the stable identifier golden tests assert on. [explanation] is prose for the
 * screen and is free to be reworded without breaking a single test.
 */
enum class Rule(val number: Int, val id: String, val explanation: String) {
    /** `Pow(x, 1)` → `x` */
    POW_ONE(1, "pow_one", "a power of one changes nothing"),

    /** `Pow(x, 0)` → `1`, only when `x` is proven non-zero (§4.4.1). */
    POW_ZERO(2, "pow_zero", "anything non-zero to the power zero is one"),

    /** `Pow(Pow(x, a), b)` → `Pow(x, a·b)`, where that is actually true — see [Algebra]. */
    POW_OF_POW(3, "pow_of_pow", "a power of a power, multiply exponents"),

    /** `Pow(a, p) · Pow(a, q)` → `Pow(a, p+q)`. The one that makes the acceptance test pass. */
    POW_SAME_BASE(4, "pow_same_base", "same base, add exponents"),

    /** Exact root extraction: `Pow(4, 1/2)` → `2`. */
    ROOT_EXACT(5, "root_exact", "the root comes out exactly"),
}

/**
 * README §6 — one rule firing: the rule, and the form before and after.
 *
 * [before] and [after] are **strings, not values**. Canonicalising on construction means
 * the intermediate forms are never built: in `√2 · √2 → 2¹ → 2` the node `Pow(2, 1)` has
 * no existence, no type and no id, so a step cannot refer to it — it can only show what
 * it would have looked like (§8.1). The world re-letters one character as these play.
 *
 * Within a trace each step's [before] is the previous step's [after], and the last
 * [after] is the display of the value that came out.
 */
data class RewriteStep(val rule: Rule, val before: String, val after: String) {

    /** §8.1's `caption`: the step explaining itself. Never assert on this. */
    val caption: String get() = "$before → $after  (${rule.explanation})"
}

/**
 * README §6 — what a smart constructor hands back: the canonical value **and** how it
 * got there. A constructor that discarded the trace would discard the acceptance test.
 *
 * - [trace] has one entry per rule that fired, and is empty when the answer came from
 *   arithmetic alone, or when the [value] is `undefined`.
 * - [combination] is the operands brought together and not yet simplified — `√2 · √2`,
 *   `3 · 4`, `10 - 4`. §8 uses it twice: as `ABSORB.display` when a rule fired, so the
 *   answer is not announced before its derivation plays, and as the left-hand side of
 *   the arithmetic caption otherwise. When the trace is not empty, its first `before`
 *   is this string.
 * - [loweredForm] is §8's muted subtitle: the scaffolding lowering introduced, such as
 *   `10 + (-1 · 4)` for `subtract(10, 4)`. `null` where lowering adds nothing.
 */
class Outcome(
    val value: Value,
    val trace: List<RewriteStep>,
    val combination: String,
    val loweredForm: String?,
)
