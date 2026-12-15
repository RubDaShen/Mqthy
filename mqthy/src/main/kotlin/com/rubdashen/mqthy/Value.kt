package com.rubdashen.mqthy

/**
 * README §5 — why a value is `undefined`.
 *
 * `undefined` is a type, not a sentinel and not an error string, and it carries one of
 * these. They are kept distinct on purpose: each tag marks the expressions that gain a
 * value *together*, when one particular piece of later work lands, and finding them by
 * tag is trivial where finding them by archaeology is not.
 */
enum class UndefinedReason(val sourceName: String) {
    /** `divide(x, 0)` — including when it arrives disguised as a negative exponent (§4.4.1). */
    DIVISION_BY_ZERO("division_by_zero"),

    /** The value does not fit its declared type (§3). */
    NARROWING("narrowing"),

    /** The operation has no value for this input at all, such as `0⁰` (§4.4.1). */
    NOT_IN_DOMAIN("not_in_domain"),

    /** An even root of a negative. Reserved for `complex` in v0.2; these gain a value then. */
    NOT_REPRESENTABLE_YET("not_representable_yet"),

    /** A `Pow` exponent that did not reduce to a rational. Reserved for π and e (§4.4.1). */
    NON_RATIONAL_EXPONENT("non_rational_exponent"),

    /** The sign of a symbolic real was not settled within the precision budget (§4.4.1). */
    SIGN_UNKNOWN("sign_unknown"),

    /**
     * Whether a symbolic real fits its declared type could not be settled (§3).
     *
     * The sibling of [SIGN_UNKNOWN], for a different question. `√(3 + 2√2) - √2` is
     * exactly `1`, but with five rules it never canonicalises to `1` — so asked whether
     * it is a `natural`, the honest answer is neither "yes" nor [NARROWING]'s "no". Like
     * its sibling, it is what incomplete canonicalisation looks like when it is honest.
     */
    TYPE_UNKNOWN("type_unknown"),

    /** The evaluation exceeded its budget (§6). */
    BUDGET_EXHAUSTED("budget_exhausted"),
}

/**
 * README §7, §8 — where a node came from: the literal or surface call that produced it,
 * and whether the programmer wrote it.
 *
 * Every canonical node carries one. It is **not** part of a node's identity — two trees
 * are equal when they are the same mathematics, wherever in the source each happened to
 * come from. Rule 4 depends on that: the two `√2`s in the acceptance test sit at
 * different spans and must still be recognised as the same base.
 */
data class Origin(val span: Span, val provenance: Provenance)

/**
 * README §5 — the result of evaluating anything: a [Real], or [Undefined].
 *
 * Every syntactically valid expression evaluates to one of these. Mathematical failures
 * are values, so nothing in this layer throws on one.
 */
sealed interface Value {
    val origin: Origin
}

/**
 * README §5 — `undefined`, with its reason.
 *
 * **It is absorbing.** Any operation with an `undefined` operand yields that same
 * `undefined`, with no shortcuts: `multiply(0, divide(1, 0))` is
 * `undefined(division_by_zero)`, not `0`. Because the operand is passed through rather
 * than rebuilt, its [origin] still points at the place where things first went wrong —
 * which is what lets the world be the error console.
 */
class Undefined internal constructor(
    val reason: UndefinedReason,
    override val origin: Origin,
) : Value {

    override fun equals(other: Any?): Boolean = other is Undefined && reason == other.reason

    override fun hashCode(): Int = reason.hashCode()

    override fun toString(): String = "undefined(${reason.sourceName})"
}

/**
 * README §3, §10 — a real number: an expression tree of [Pow], [Add] and [Mul] over
 * rationals ([Num]).
 *
 * This is the thesis of §1 as a data type. `√2` is the node `Pow(2, 1/2)`, not
 * `1.4142135…`, and it stays that node until something exact can be said about it.
 *
 * **Every instance is canonical.** The constructors are not public; trees are built only
 * by [Algebra], whose smart constructors fold rational coefficients, collapse identities,
 * flatten nested sums and products, and put commutative operands into a stable order
 * before anything is returned (§6). That is what makes equality structural: without it
 * `x + x` and `2·x` would be different objects and equality would lie.
 *
 * Canonicalisation is deliberately incomplete — §6 has exactly five rules — so two
 * *different* trees may still denote the same number. That is acceptable. A wrong answer
 * is not.
 */
sealed class Real : Value {

    /**
     * §3 — the tightest type this value inhabits **after simplification**: a rational's
     * own position in `natural ⊂ integer ⊂ rational`, and `real` for anything that is
     * still a tree.
     */
    abstract val tightestType: TypeName

    /** The same node standing at a different place in the source. */
    internal abstract fun withOrigin(origin: Origin): Real
}

/** A rational number: the leaf every tree bottoms out in. */
class Num internal constructor(
    val value: Rational,
    override val origin: Origin,
) : Real() {

    override val tightestType: TypeName get() = value.tightestType

    override fun withOrigin(origin: Origin): Real = Num(value, origin)

    override fun equals(other: Any?): Boolean = other is Num && value == other.value

    override fun hashCode(): Int = value.hashCode()

    override fun toString(): String = value.toString()
}

/**
 * README §4.4 — `base` raised to a **rational** exponent. `pow` and `root` are this one
 * node: radicals are only a display form of rational exponents.
 *
 * In a canonical tree the exponent is never `0` or `1`, and whatever the exponent
 * demands of the base was *proven* when the node was built (§4.4.1): a negative exponent
 * means the base is known to be non-zero, and an even root means it is known to be
 * non-negative.
 */
class Pow internal constructor(
    val base: Real,
    val exponent: Rational,
    override val origin: Origin,
) : Real() {

    override val tightestType: TypeName get() = TypeName.REAL

    override fun withOrigin(origin: Origin): Real = Pow(base, exponent, origin)

    override fun equals(other: Any?): Boolean =
        other is Pow && exponent == other.exponent && base == other.base

    override fun hashCode(): Int = 31 * base.hashCode() + exponent.hashCode()

    override fun toString(): String = "Pow($base, $exponent)"
}

/**
 * README §4.3 — an n-ary, flattened product.
 *
 * In a canonical tree: at least two operands; at most one rational, which comes first
 * and is neither `0` nor `1`; no operand is itself a [Mul]; and no two operands are
 * powers of the same base — rule 4 has already merged those.
 *
 * A sum can be a factor. When it is, it is *primitive* — whatever rational its terms had
 * in common has moved to the coefficient — and it is never the only factor beside a
 * coefficient: a rational times one sum is simply that sum, scaled.
 */
class Mul internal constructor(
    val operands: List<Real>,
    override val origin: Origin,
) : Real() {

    /** The leading rational, or `1` when there is none. */
    internal val coefficient: Rational get() = (operands[0] as? Num)?.value ?: Rational.ONE

    /** The operands without the leading rational. */
    internal val factors: List<Real>
        get() = if (operands[0] is Num) operands.subList(1, operands.size) else operands

    override val tightestType: TypeName get() = TypeName.REAL

    override fun withOrigin(origin: Origin): Real = Mul(operands, origin)

    override fun equals(other: Any?): Boolean = other is Mul && operands == other.operands

    override fun hashCode(): Int = 17 + operands.hashCode()

    override fun toString(): String = operands.joinToString(", ", "Mul(", ")")
}

/**
 * README §4.3 — an n-ary, flattened sum.
 *
 * In a canonical tree: at least two operands; at most one rational, which comes **last**
 * and is not `0`; no operand is itself an [Add]; and no two operands are multiples of
 * the same thing — like terms have already been collected, so `x + x` is `2·x`.
 */
class Add internal constructor(
    val operands: List<Real>,
    override val origin: Origin,
) : Real() {

    override val tightestType: TypeName get() = TypeName.REAL

    override fun withOrigin(origin: Origin): Real = Add(operands, origin)

    override fun equals(other: Any?): Boolean = other is Add && operands == other.operands

    override fun hashCode(): Int = 23 + operands.hashCode()

    override fun toString(): String = operands.joinToString(", ", "Add(", ")")
}

/**
 * README §6 — the stable order commutative operands are sorted into.
 *
 * Any total order consistent with structural equality would do; canonical form only
 * needs *an* order, so that `add(a, b)` and `add(b, a)` build the same tree. This one
 * goes by kind first — numbers, then powers, then products, then sums — and by contents
 * within a kind, which happens to read naturally: `√2 + √3`, not the other way round.
 */
internal object StructuralOrder : Comparator<Real> {

    override fun compare(a: Real, b: Real): Int {
        val byKind = rank(a).compareTo(rank(b))
        if (byKind != 0) return byKind
        return when (a) {
            is Num -> a.value.compareTo((b as Num).value)
            is Pow -> {
                val byBase = compare(a.base, (b as Pow).base)
                if (byBase != 0) byBase else a.exponent.compareTo(b.exponent)
            }
            is Mul -> compareAll(a.operands, (b as Mul).operands)
            is Add -> compareAll(a.operands, (b as Add).operands)
        }
    }

    private fun rank(node: Real): Int = when (node) {
        is Num -> 0
        is Pow -> 1
        is Mul -> 2
        is Add -> 3
    }

    private fun compareAll(a: List<Real>, b: List<Real>): Int {
        for (index in 0 until minOf(a.size, b.size)) {
            val byOperand = compare(a[index], b[index])
            if (byOperand != 0) return byOperand
        }
        return a.size.compareTo(b.size)
    }
}
