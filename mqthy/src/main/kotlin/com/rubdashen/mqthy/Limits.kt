package com.rubdashen.mqthy

/**
 * README §6 — the budgets that keep evaluation finite.
 *
 * Values are unbounded and nothing crashes to stop a computation, so something has to.
 * These live in `mqthy`, with defaults chosen on mathematical grounds rather than on how
 * a UI feels — §2 forbids this module from knowing a UI exists. `core` may pass its own.
 *
 * **Precision** is stated as a bit count, never as a tolerance. The sign test of §4.4.1
 * starts at [startPrecisionBits] of working precision, doubles on each retry, and gives
 * up past [maxPrecisionBits] with `undefined(sign_unknown)`. The interval endpoints are
 * exact rationals; the budget bounds their size, and nothing anywhere compares against
 * an epsilon.
 *
 * **Magnitude** is the half of "evaluation exceeded its budget" that a step count cannot
 * see. `pow(10, 1000000000)` is a single step and a number of three billion digits, so
 * an exact rational is never allowed to grow past [maxMagnitudeBits]; asking for one that
 * would is `undefined(budget_exhausted)`. A million bits is about 315,000 decimal digits —
 * far past anything v0.1 can display, and still small enough that one operation on two
 * such numbers stays quick.
 *
 * **Steps** are counted one per call evaluated. Past [maxSteps] no further call is
 * carried out: each is `undefined(budget_exhausted)` in its turn. v0.1 has no loops and
 * no functions of its own (§11), so a program takes exactly as many steps as it has
 * calls and this can only trip on a very large one — it is here because v0.2 will have
 * ways to go round again, and a budget is easier to have had than to add.
 */
data class Limits(
    val startPrecisionBits: Int = 64,
    val maxPrecisionBits: Int = 4096,
    val maxMagnitudeBits: Int = 1 shl 20,
    val maxSteps: Int = 100_000,
) {
    init {
        require(startPrecisionBits >= 1) { "precision must start at one bit or more" }
        require(maxPrecisionBits >= startPrecisionBits) { "the precision ceiling is below its start" }
        require(maxMagnitudeBits >= 64) { "a magnitude budget under 64 bits cannot hold ordinary numbers" }
        require(maxSteps >= 0) { "a step budget cannot be negative" }
    }

    companion object {
        val DEFAULT = Limits()
    }
}
