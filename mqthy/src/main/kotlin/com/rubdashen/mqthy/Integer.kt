package com.rubdashen.mqthy

/**
 * README §10 — an integer: a [Natural] magnitude plus a sign flag.
 *
 * **Sign + magnitude, never two's complement** (§10.2). This mirrors the lattice of §3
 * directly: a `natural` *is* the magnitude alone, and an `integer` is that magnitude with
 * one bit beside it. The types share a layout instead of converting, so narrowing an
 * integer to a natural is reading a field ([toNaturalOrNull]) and widening a natural is
 * supplying a flag.
 *
 * The one invariant: **zero is always positive-signed.** There is no `-0`. Every
 * construction path goes through [of], which enforces it, and that is what lets equality
 * be structural — the same discipline as the expression trees.
 *
 * All the arithmetic here is written against the [Natural] interface, so none of it
 * changes when the backend does.
 *
 * The name shadows `java.lang.Integer` throughout this package, deliberately: the README
 * names the type, and Kotlin code reaches for `Int` rather than the JVM's class anyway.
 */
class Integer private constructor(
    val magnitude: Natural,
    val isNegative: Boolean,
) : Comparable<Integer> {

    val isZero: Boolean get() = magnitude.isZero

    /** `-1`, `0` or `1`. */
    val sign: Int
        get() = when {
            isZero -> 0
            isNegative -> -1
            else -> 1
        }

    operator fun unaryMinus(): Integer = of(magnitude, !isNegative)

    /**
     * Signed addition, the sign-and-magnitude way: like signs add their magnitudes;
     * unlike signs subtract the smaller magnitude from the larger and keep the larger
     * one's sign. The comparison is what discharges [Natural.minus]'s precondition.
     */
    operator fun plus(other: Integer): Integer = when {
        isNegative == other.isNegative -> of(magnitude + other.magnitude, isNegative)
        magnitude >= other.magnitude -> of(magnitude - other.magnitude, isNegative)
        else -> of(other.magnitude - magnitude, other.isNegative)
    }

    operator fun minus(other: Integer): Integer = this + (-other)

    operator fun times(other: Integer): Integer =
        of(magnitude * other.magnitude, isNegative != other.isNegative)

    /**
     * Requires `exponent >= 0`. A negative base keeps its sign on odd powers only:
     * `(-2)³ = -8`, `(-2)² = 4`. See [Natural.pow] for what a zero exponent means here.
     */
    fun pow(exponent: Int): Integer =
        of(magnitude.pow(exponent), isNegative && exponent % 2 != 0)

    /**
     * §3 — narrowing to `natural`: the magnitude if this is not negative, otherwise
     * `null`. The caller turns that `null` into `undefined(narrowing)`; nothing here
     * takes an absolute value on anyone's behalf (§4.6).
     */
    fun toNaturalOrNull(): Natural? = if (isNegative) null else magnitude

    override fun compareTo(other: Integer): Int = when {
        // Zero is never negative, so differing flags really are differing signs.
        isNegative != other.isNegative -> if (isNegative) -1 else 1
        isNegative -> other.magnitude.compareTo(magnitude)
        else -> magnitude.compareTo(other.magnitude)
    }

    override fun equals(other: Any?): Boolean =
        other is Integer && isNegative == other.isNegative && magnitude == other.magnitude

    override fun hashCode(): Int = 31 * magnitude.hashCode() + isNegative.hashCode()

    override fun toString(): String = if (isNegative) "-$magnitude" else magnitude.toString()

    companion object {
        val ZERO: Integer = of(Natural.ZERO)
        val ONE: Integer = of(Natural.ONE)

        /**
         * The integer with this [magnitude] and sign. A negative zero is quietly made
         * positive, which is the whole of the invariant.
         */
        fun of(magnitude: Natural, isNegative: Boolean = false): Integer =
            Integer(magnitude, isNegative && !magnitude.isZero)

        fun of(value: Long): Integer = when {
            value >= 0 -> of(Natural.of(value))
            // -Long.MIN_VALUE does not fit in a Long, so it is built as MAX_VALUE + 1.
            value == Long.MIN_VALUE -> of(Natural.of(Long.MAX_VALUE) + Natural.ONE, isNegative = true)
            else -> of(Natural.of(-value), isNegative = true)
        }

        /**
         * Parses decimal digits with an optional leading `-`. Mqthy source never needs
         * this — `-4` is `negate(4)` (§4.5), so the lexer only ever sees magnitudes — but
         * tests and tooling do.
         */
        fun parse(text: String): Integer =
            if (text.startsWith("-")) {
                of(Natural.parse(text.substring(1)), isNegative = true)
            } else {
                of(Natural.parse(text))
            }
    }
}
