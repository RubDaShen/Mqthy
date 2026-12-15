package com.rubdashen.mqthy

/**
 * README §4.4.1 layer 1 — the **surface** AST.
 *
 * Operators have already become function calls here (§4.2): after parsing, `1 + 3` and
 * `add(1, 3)` are the same node, so there is one node kind, one evaluator path and one
 * animation downstream. What has *not* happened yet is lowering into the three
 * canonical kinds (`Add`, `Mul`, `Pow`) — that is build order step 4, and §8 is
 * emphatic that the evaluator keeps walking *this* tree so `ABSORB.op` still has a
 * surface function to name.
 *
 * Every node carries a span covering its entire subtree (§7).
 */
sealed interface Node {
    val span: Span
}

/** `program = { statement }` (§14). */
data class Program(val declarations: List<Declaration>, override val span: Span) : Node

/**
 * §4.1 — `val` and `var` both parse and are **semantically identical in v0.1**, because
 * v0.1 has no assignment statement. Rebinding arrives in v0.2, and the distinction
 * starts mattering then; it is recorded now so the parse tree does not lose it.
 */
enum class Binding(val keyword: String) {
    VAL("val"),
    VAR("var"),
}

/**
 * §3 — the type lattice, `natural ⊂ integer ⊂ rational ⊂ real`.
 *
 * Inherited from mathematics, not invented. [ordinal] is the widening order: widening
 * is implicit and always safe, narrowing yields `undefined(narrowing)`.
 */
enum class TypeName(val sourceName: String) {
    NATURAL("natural"),
    INTEGER("integer"),
    RATIONAL("rational"),
    REAL("real");

    /** True when `this` sits at or below [other] in the lattice, i.e. widening is safe. */
    fun widensTo(other: TypeName): Boolean = ordinal <= other.ordinal

    companion object {
        fun fromSourceName(name: String): TypeName? = entries.find { it.sourceName == name }
    }
}

/**
 * `declaration = ( "val" | "var" ) identifier [ ":" type ] "=" expression ";"` (§14).
 *
 * [declaredType] is optional and acts as a *filter*, not a constraint (§3) — the value
 * also carries a computed type, and the two are reconciled by the type checker.
 */
data class Declaration(
    val binding: Binding,
    val name: String,
    val nameSpan: Span,
    val declaredType: TypeName?,
    val declaredTypeSpan: Span?,
    val initializer: Expr,
    override val span: Span,
) : Node

sealed interface Expr : Node

/**
 * §4.5 — a numeric literal, kept as **digits**, never as a `Double`.
 *
 * `0.5` is exactly the rational `1/2`; a decimal literal is a rational literal and is
 * never a float at any stage. Holding the text here means the value layer does the
 * conversion exactly ([toRational]), and there is no point in the pipeline where a
 * `toDouble()` could sneak in and defeat §1.
 *
 * There is no fraction literal — `1/3` is `divide(1, 3)` — which is what removes the
 * parser ambiguity between a literal and a division.
 */
data class NumberLit(
    val integerPart: String,
    val fractionPart: String?,
    override val span: Span,
) : Expr {
    /** The literal exactly as written. */
    val text: String get() = if (fractionPart == null) integerPart else "$integerPart.$fractionPart"

    /** The literal's exact value: `0.5` is `1/2`, not the nearest double to it. */
    fun toRational(): Rational = Rational.fromDecimal(integerPart, fractionPart)
}

/** A reference to a named value. Resolution happens in the type checker (step 5). */
data class VarRef(val name: String, override val span: Span) : Expr

/**
 * §4.3 — the eight surface functions of v0.1.
 *
 * [parameterNames] is non-empty only for `root`, the one function §4.3 gives named
 * arguments. The rest are positional.
 */
enum class Func(
    val surfaceName: String,
    val arity: Int,
    val parameterNames: List<String> = emptyList(),
) {
    ADD("add", 2),
    SUBTRACT("subtract", 2),
    MULTIPLY("multiply", 2),
    DIVIDE("divide", 2),
    NEGATE("negate", 1),
    ABS("abs", 1),
    POW("pow", 2),
    ROOT("root", 2, listOf("value", "index"));

    companion object {
        private val bySourceName = entries.associateBy { it.surfaceName }

        fun fromSourceName(name: String): Func? = bySourceName[name]
    }
}

/**
 * One argument of a call. [name] is set only for a named argument such as
 * `root(value=2, index=2)`; [span] covers the name too when there is one.
 */
data class Argument(
    val name: String?,
    val nameSpan: Span?,
    val value: Expr,
    override val span: Span,
) : Node

/**
 * §4.2 — a call to one of the eight surface functions.
 *
 * Operators desugar into these **at parse time**, so this node has no idea whether the
 * programmer wrote `1 + 3` or `add(1, 3)`. That is the point: the ambiguity is removed
 * downstream, not at the syntax. The [span] still distinguishes them, which is all the
 * editor highlight needs.
 *
 * [arguments] are in canonical parameter order — named arguments have already been
 * reordered by the parser, so `root(index=2, value=4)` and `root(value=4, index=2)`
 * produce identical argument lists.
 */
data class Call(
    val function: Func,
    val arguments: List<Argument>,
    override val span: Span,
) : Expr

/** Returns a copy of this expression carrying [span] instead of its own. */
fun Expr.withSpan(span: Span): Expr = when (this) {
    is NumberLit -> copy(span = span)
    is VarRef -> copy(span = span)
    is Call -> copy(span = span)
}
