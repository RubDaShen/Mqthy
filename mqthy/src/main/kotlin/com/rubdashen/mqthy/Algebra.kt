package com.rubdashen.mqthy

/**
 * README §4.4.1, §6 — the canonical layer: the only thing that builds [Real] trees.
 *
 * Two layers meet here, and conflating them is the easiest way to get this wrong.
 *
 *  - **Smart constructors** ([add], [mul], [pow]) take canonical operands and return a
 *    canonical result *together with its rewrite trace*. They fold rational coefficients,
 *    collapse identities, flatten, sort and collect like terms — none of which is a
 *    rewrite — and they apply §6's five rules, each of which is.
 *  - **Lowering** ([apply]) takes one of the eight surface functions and expresses it
 *    with those three constructors: `subtract(a, b)` is `Add(a, Mul(-1, b))`, `divide`
 *    is a product with a `Pow(b, -1)` in it, `root` is `Pow` with a reciprocal exponent.
 *    `abs` alone has no node; it is decided on the spot.
 *
 * **Nothing here returns a wrong answer.** Where a rule's textbook form is only true
 * under a condition, the condition is checked, and where it cannot be checked the rule
 * does not fire. Where a value's existence depends on a sign that cannot be settled, the
 * result is `undefined(sign_unknown)` rather than a guess. §6 permits incompleteness and
 * forbids wrongness.
 *
 * **Flattening has more to it than §6 spells out**, and each extra piece is forced by
 * something §6 does spell out. None of them is a rule, so none of them leaves a step.
 *
 *  - *A rational times a sum is that sum, scaled.* Flattening makes `x + x` a sum with
 *    doubled terms, so `2·x` must be that same sum, or the two would be different
 *    objects — the very thing canonical form exists to prevent.
 *  - *Inside a product, a sum is held as its primitive part*, its common rational folded
 *    into the coefficient. Otherwise a product would depend on how it was grouped, and
 *    `2 + 2√2` over `1 + √2` would not be seen to be `2`.
 *  - *A power spreads over a product, where that is true.* Otherwise `x / x` would not
 *    be `1` for a product `x`, and `³√(x³)` would not come back as `x`.
 *
 * What is *not* done is just as deliberate: no root is taken unless it is exact, no
 * factor is pulled out of a radical, no sum is multiplied out against another, no
 * denominator is rationalised. Five rules, and they stay five.
 */
class Algebra(val limits: Limits = Limits.DEFAULT) {

    private val oracle = SignOracle(limits)

    /** A literal enters the world as a written leaf (§8's `SPAWN`). */
    fun literal(value: Rational, span: Span): Num = Num(value, Origin(span, Provenance.WRITTEN))

    /**
     * §4.4.1 — everything the tier stack can prove about the sign of [value] within the
     * precision budget. Undecided is an answer, not a failure.
     */
    fun signOf(value: Real): SignKnowledge = oracle.decide(value) { it.isDecided }

    // --------------------------------------------------------- smart constructors (§6)

    /** `Add(operands…)`, canonical. A sum never fires a rule, so its trace is always empty. */
    fun add(operands: List<Real>, span: Span): Outcome {
        val call = Call(span)
        return call.finish(call.sum(operands), emptyList(), sumOf(operands), lowered = null)
    }

    /** `Mul(operands…)`, canonical. Rule 4 lives here. */
    fun mul(operands: List<Real>, span: Span): Outcome {
        val call = Call(span)
        val combination = Notation.Product(operands.map { it.notation() }, tight = false)
        val (value, steps) = call.product(operands.map { Entry.Operand(it) }, combination)
        return call.finish(value, steps, combination, lowered = null)
    }

    /** `Pow(base, exponent)`, canonical. Rules 1, 2, 3 and 5 live here, with §4.4.1's guards. */
    fun pow(base: Real, exponent: Rational, span: Span): Outcome {
        val call = Call(span)
        val combination = pending(base, exponent)
        val (value, steps) = call.product(listOf(Entry.Raw(base, exponent)), combination)
        return call.finish(value, steps, combination, lowered = null)
    }

    // ---------------------------------------------------------------- lowering (§4.4.1)

    /**
     * One of the eight surface functions applied to already-evaluated arguments, in
     * parameter order.
     *
     * `undefined` is absorbing (§5): if any argument is undefined, the first such
     * argument *is* the result, untouched, and nothing else is looked at.
     */
    fun apply(function: Func, arguments: List<Value>, span: Span): Outcome {
        require(arguments.size == function.arity) {
            "'${function.surfaceName}' takes ${function.arity} arguments, got ${arguments.size}"
        }
        val call = Call(span)

        val ghost = arguments.firstOrNull { it is Undefined }
        if (ghost != null) {
            return Outcome(ghost, emptyList(), surface(function, arguments).render(), loweredForm = null)
        }

        val a = arguments[0] as Real
        val b = arguments.getOrNull(1) as Real?
        val combination = surface(function, arguments)

        return when (function) {
            Func.ADD -> call.finish(call.sum(listOf(a, b!!)), emptyList(), combination, lowered = null)

            Func.SUBTRACT -> {
                // Add(a, Mul(-1, b))
                val value = when (val negated = call.scaled(MINUS_ONE, b!!)) {
                    is Real -> call.sum(listOf(a, negated))
                    is Undefined -> negated
                }
                val scaffolding = Notation.Group(Notation.Product(listOf(MINUS_ONE_SHOWN, b.notation()), tight = false))
                val lowered = Notation.Sum(a.notation(), listOf(Notation.Addend(subtracted = false, term = scaffolding)))
                call.finish(value, emptyList(), combination, lowered)
            }

            Func.MULTIPLY -> {
                val (value, steps) = call.product(listOf(Entry.Operand(a), Entry.Operand(b!!)), combination)
                call.finish(value, steps, combination, lowered = null)
            }

            Func.DIVIDE -> {
                // Mul(a, Pow(b, -1))
                val (value, steps) = call.product(listOf(Entry.Operand(a), Entry.Raw(b!!, MINUS_ONE)), combination)
                val lowered = Notation.Product(
                    listOf(a.notation(), Notation.Power(b.notation(), MINUS_ONE)),
                    tight = false,
                )
                call.finish(value, steps, combination, lowered)
            }

            Func.NEGATE -> {
                // Mul(-1, a)
                val lowered = Notation.Product(listOf(MINUS_ONE_SHOWN, a.notation()), tight = false)
                call.finish(call.scaled(MINUS_ONE, a), emptyList(), combination, lowered)
            }

            Func.POW -> {
                // Pow(a, n) — and n has to have come out rational (§4.4.1).
                val exponent = (b as? Num)?.value
                    ?: return call.finish(
                        call.undefined(UndefinedReason.NON_RATIONAL_EXPONENT), emptyList(), combination, lowered = null,
                    )
                val (value, steps) = call.product(listOf(Entry.Raw(a, exponent)), combination)
                call.finish(value, steps, combination, lowered = null)
            }

            Func.ROOT -> {
                // Pow(a, 1/n). An index of zero asks for a reciprocal that does not exist.
                val index = (b as? Num)?.value
                    ?: return call.finish(
                        call.undefined(UndefinedReason.NON_RATIONAL_EXPONENT), emptyList(), combination, lowered = null,
                    )
                val exponent = index.reciprocalOrNull()
                    ?: return call.finish(
                        call.undefined(UndefinedReason.DIVISION_BY_ZERO), emptyList(), combination, lowered = null,
                    )
                val (value, steps) = call.product(listOf(Entry.Raw(a, exponent)), combination)
                call.finish(value, steps, combination, lowered = Notation.Power(a.notation(), exponent))
            }

            Func.ABS -> {
                // No node. The sign is decided here and now, or it is undefined (§4.4.1).
                val known = oracle.decide(a) { it.isNonNegative || it.isNonPositive }
                val value = when {
                    known.isNonNegative -> a
                    known.isNonPositive -> call.scaled(MINUS_ONE, a)
                    else -> call.undefined(UndefinedReason.SIGN_UNKNOWN)
                }
                call.finish(value, emptyList(), combination, lowered = null)
            }
        }
    }

    /**
     * The outcome of *not* carrying a call out: `undefined` for [reason], with the call
     * still shown as it was written. This is how the evaluator spends an exhausted step
     * budget (§6) — the call is declined rather than attempted and thrown away.
     */
    fun refuse(function: Func, arguments: List<Value>, span: Span, reason: UndefinedReason): Outcome =
        Outcome(
            Undefined(reason, Origin(span, Provenance.WRITTEN)),
            emptyList(),
            surface(function, arguments).render(),
            loweredForm = null,
        )

    /**
     * The surface call as a person would write it, with its operands in place and
     * nothing yet simplified: `√2 · √2`, `10 - 4`, `|x|`.
     */
    private fun surface(function: Func, arguments: List<Value>): Notation {
        val a = arguments[0].notation()
        val b = arguments.getOrNull(1)?.notation()
        return when (function) {
            Func.ADD -> Notation.Sum(a, listOf(Notation.Addend(subtracted = false, term = b!!)))
            Func.SUBTRACT -> Notation.Sum(a, listOf(Notation.Addend(subtracted = true, term = b!!)))
            Func.MULTIPLY -> Notation.Product(listOf(a, b!!), tight = false)
            Func.DIVIDE -> Notation.Quotient(a, b!!)
            Func.NEGATE -> Notation.Negation(a)
            Func.ABS -> Notation.Absolute(a)
            Func.POW, Func.ROOT -> {
                val base = arguments[0] as? Real
                val other = (arguments[1] as? Num)?.value
                val exponent = if (function == Func.POW) other else other?.reciprocalOrNull()
                when {
                    base != null && exponent != null -> pending(base, exponent)
                    // No rational exponent to show a power with: an undefined operand, a
                    // zero index, or an exponent like √2. Say what was asked for instead.
                    function == Func.POW -> Notation.Word("(" + a.render() + ")^(" + b!!.render() + ")")
                    else -> Notation.Word("root(value=" + a.render() + ", index=" + b!!.render() + ")")
                }
            }
        }
    }

    private fun sumOf(operands: List<Real>): Notation = when (operands.size) {
        0 -> numeral(Rational.ZERO)
        else -> Notation.Sum(
            operands[0].notation(),
            operands.drop(1).map { Notation.Addend(subtracted = false, term = it.notation()) },
        )
    }

    /** A power that has been written down but not yet looked at: `√4`, `(√2)²`, `2¹`. */
    private fun pending(base: Real, exponent: Rational): Notation =
        productNotation(Rational.ONE, listOf(Factor(base, exponent, literal = true)))

    // ------------------------------------------------------------------- the machinery

    /** What goes into a product: a finished operand, or a power still to be reduced. */
    private sealed interface Entry {
        class Operand(val node: Real) : Entry
        class Raw(val base: Real, val exponent: Rational) : Entry
    }

    /** One factor of a product under construction. */
    private class Slot(
        var base: Real,
        var exponent: Rational,
        /** The canonical node this slot still is, if nothing has touched it. */
        var node: Real?,
        /** A raw power: written down, not yet reduced, and shown with its exponent. */
        var pending: Boolean,
    )

    /** What reducing a raw power does next. */
    private sealed interface Reduction {
        /** There is no value. */
        class Failed(val reason: UndefinedReason) : Reduction

        /** It settles, by arithmetic or by simply being canonical already. No rule. */
        class Done(val value: Real) : Reduction

        /** A rule fires, and either settles it or leaves another raw power to reduce. */
        class ByRule(
            val rule: Rule,
            val settled: Real? = null,
            val base: Real? = null,
            val exponent: Rational? = null,
        ) : Reduction

        /**
         * A power of a product becomes the product of the powers: each of [operands] is
         * now a raw power with the same exponent. Not a rule — it is the power-shaped
         * half of flattening — and done only where it is true (see `spreads`).
         */
        class Spread(val operands: List<Real>) : Reduction
    }

    /**
     * One surface call's worth of construction. Everything built on its behalf is
     * stamped with its span (§4.4.1: lowering preserves spans). Nodes it had to invent
     * are `SYNTHESIZED`; the result itself is `WRITTEN`, because the programmer wrote
     * the call. Operands that survive untouched keep the origin they came with.
     */
    private inner class Call(val span: Span) {

        private val invented = Origin(span, Provenance.SYNTHESIZED)

        fun num(value: Rational): Num = Num(value, invented)

        fun undefined(reason: UndefinedReason): Undefined = Undefined(reason, Origin(span, Provenance.WRITTEN))

        fun finish(value: Value, steps: List<RewriteStep>, combination: Notation, lowered: Notation?): Outcome =
            when (value) {
                is Undefined -> Outcome(value, emptyList(), combination.render(), lowered?.render())
                is Real -> Outcome(
                    value.withOrigin(Origin(span, Provenance.WRITTEN)),
                    steps,
                    combination.render(),
                    lowered?.render(),
                )
            }

        private fun withinBudget(value: Rational): Boolean =
            value.numerator.magnitude.bitLength <= limits.maxMagnitudeBits &&
                value.denominator.bitLength <= limits.maxMagnitudeBits

        // ------------------------------------------------------------------ sums

        /**
         * `Add`, canonical: flattened, rationals folded into one constant, like terms
         * collected, the rest sorted with the constant last.
         *
         * Collecting like terms is what makes `x + x` and `2·x` the same object. None of
         * this is one of the five rules, so a sum has no trace.
         */
        fun sum(operands: List<Real>): Value {
            class Term(var coefficient: Rational, val key: Real, var node: Real?)

            var constant = Rational.ZERO
            var constantNode: Num? = null
            var constantParts = 0
            val terms = LinkedHashMap<Real, Term>()

            fun visit(node: Real) {
                when (node) {
                    is Add -> node.operands.forEach(::visit)
                    is Num -> {
                        constant += node.value
                        constantNode = node
                        constantParts++
                    }
                    else -> {
                        val (coefficient, key) = split(node)
                        val seen = terms[key]
                        if (seen == null) {
                            terms[key] = Term(coefficient, key, node)
                        } else {
                            seen.coefficient += coefficient
                            seen.node = null
                        }
                    }
                }
            }
            operands.forEach(::visit)

            val result = ArrayList<Real>()
            val ordered = terms.values.sortedWith { x, y ->
                val byKey = StructuralOrder.compare(x.key, y.key)
                if (byKey != 0) byKey else x.coefficient.compareTo(y.coefficient)
            }
            for (term in ordered) {
                if (term.coefficient.isZero) continue
                if (!withinBudget(term.coefficient)) return undefined(UndefinedReason.BUDGET_EXHAUSTED)
                result += term.node ?: times(term.coefficient, term.key)
            }
            if (!withinBudget(constant)) return undefined(UndefinedReason.BUDGET_EXHAUSTED)
            if (!constant.isZero) result += constantNode.takeIf { constantParts == 1 } ?: num(constant)

            return when (result.size) {
                0 -> num(Rational.ZERO)
                1 -> result[0]
                else -> Add(result, invented)
            }
        }

        /** A term as its rational coefficient and what that coefficient multiplies. */
        private fun split(node: Real): Pair<Rational, Real> {
            if (node is Mul && node.operands[0] is Num) {
                val rest = node.factors
                return node.coefficient to (if (rest.size == 1) rest[0] else Mul(rest, node.origin))
            }
            return Rational.ONE to node
        }

        /** `coefficient · key`, for a [key] that has no coefficient of its own. */
        private fun times(coefficient: Rational, key: Real): Real = when {
            coefficient == Rational.ONE -> key
            key is Mul -> Mul(listOf<Real>(num(coefficient)) + key.operands, invented)
            else -> Mul(listOf(num(coefficient), key), invented)
        }

        /** `coefficient · node`, with no rule able to fire: a product of one rational and one operand. */
        fun scaled(coefficient: Rational, node: Real): Value =
            product(listOf(Entry.Operand(num(coefficient)), Entry.Operand(node)), numeral(Rational.ONE)).first

        // -------------------------------------------------------------- products

        /**
         * `Mul`, canonical — and the place every rule fires, because a lone power is
         * just a product of one factor.
         *
         * The state is a rational coefficient and a row of slots, each a base and an
         * exponent. Raw powers are reduced first; then any two slots with the same base
         * are merged (rule 4) and the merged power is reduced in turn, until no two
         * bases are alike.
         *
         * A step is recorded each time a rule changes what the whole product *reads*
         * as. That last clause matters: `divide(1, √2)` lowers to `Pow(Pow(2, 1/2), -1)`,
         * rule 3 turns that into `Pow(2, -1/2)`, and both read `1 / √2`. A beat in which
         * nothing on screen changes is not a beat, so none is recorded.
         */
        fun product(entries: List<Entry>, combination: Notation): Pair<Value, List<RewriteStep>> {
            var coefficient = Rational.ONE
            val slots = ArrayList<Slot>()
            val steps = ArrayList<RewriteStep>()
            var shown = combination.render()

            fun record(rule: Rule) {
                val now = productNotation(coefficient, slots.map { Factor(it.base, it.exponent, it.pending) }).render()
                if (now != shown) {
                    steps += RewriteStep(rule, shown, now)
                    shown = now
                }
            }

            /** Puts a canonical node's factors into the row at [index]; returns where the next one goes. */
            fun insert(node: Real, index: Int): Int = when (node) {
                is Num -> {
                    coefficient *= node.value
                    index
                }
                is Mul -> node.operands.fold(index) { at, operand -> insert(operand, at) }
                is Pow -> {
                    slots.add(index, Slot(node.base, node.exponent, node, pending = false))
                    index + 1
                }
                is Add -> {
                    // As a factor, a sum gives its common rational to the coefficient.
                    val (content, core) = primitive(node)
                    coefficient *= content
                    slots.add(index, Slot(core, Rational.ONE, core, pending = false))
                    index + 1
                }
            }

            /**
             * Reduces a raw power until it settles. [fired] is a rule that has already
             * produced this raw power but has not been recorded yet — recording waits
             * until it is known whether the power is about to be rewritten again (so it
             * should be shown as it stands) or simply folds away (so the folded state is
             * what the rule led to).
             */
            fun settle(slot: Slot, fired: Rule?): Undefined? {
                var unrecorded = fired
                while (true) {
                    when (val next = reduce(slot.base, slot.exponent)) {
                        is Reduction.Failed -> return undefined(next.reason)

                        is Reduction.Done -> {
                            insert(next.value, slots.indexOf(slot).also { slots.removeAt(it) })
                            if (unrecorded != null) record(unrecorded)
                            return null
                        }

                        is Reduction.ByRule -> {
                            if (unrecorded != null) record(unrecorded)
                            unrecorded = next.rule
                            if (next.settled != null) {
                                insert(next.settled, slots.indexOf(slot).also { slots.removeAt(it) })
                                record(next.rule)
                                return null
                            }
                            slot.base = next.base!!
                            slot.exponent = next.exponent!!
                            slot.node = null
                        }

                        is Reduction.Spread -> {
                            val parts = next.operands.map { Slot(it, slot.exponent, node = null, pending = true) }
                            slots.addAll(slots.indexOf(slot).also { slots.removeAt(it) }, parts)
                            if (unrecorded != null) record(unrecorded)
                            for (part in parts) settle(part, fired = null)?.let { return it }
                            return null
                        }
                    }
                }
            }

            for (entry in entries) {
                when (entry) {
                    is Entry.Operand -> insert(entry.node, slots.size)
                    is Entry.Raw -> {
                        val slot = Slot(entry.base, entry.exponent, node = null, pending = true)
                        slots += slot
                        settle(slot, fired = null)?.let { return it to emptyList() }
                    }
                }
            }

            // Rule 4: Pow(a, p) · Pow(a, q) → Pow(a, p + q). A bare factor is a power of 1.
            while (true) {
                val (first, second) = sameBase(slots) ?: break
                val kept = slots[first]
                kept.exponent += slots.removeAt(second).exponent
                kept.node = null
                kept.pending = true
                settle(kept, fired = Rule.POW_SAME_BASE)?.let { return it to emptyList() }
            }

            if (!withinBudget(coefficient)) return undefined(UndefinedReason.BUDGET_EXHAUSTED) to emptyList()

            val value = build(coefficient, slots)
            if (value is Undefined) return value to emptyList()

            // Whatever arithmetic was left — sorting, a coefficient spread over a sum — is
            // not a rule, so it belongs to the last one that fired.
            if (steps.isNotEmpty()) {
                val last = steps.last()
                val final = value.display()
                when {
                    last.after == final -> Unit
                    last.before == final -> steps.removeAt(steps.lastIndex)
                    else -> steps[steps.lastIndex] = last.copy(after = final)
                }
            }
            return value to steps
        }

        private fun sameBase(slots: List<Slot>): Pair<Int, Int>? {
            for (first in slots.indices) {
                for (second in first + 1 until slots.size) {
                    if (slots[first].base == slots[second].base) return first to second
                }
            }
            return null
        }

        /** The canonical node for a settled coefficient and row of slots. */
        private fun build(coefficient: Rational, slots: List<Slot>): Value {
            if (coefficient.isZero) return num(Rational.ZERO)

            val factors = slots
                .sortedWith { x, y ->
                    val byBase = StructuralOrder.compare(x.base, y.base)
                    if (byBase != 0) byBase else x.exponent.compareTo(y.exponent)
                }
                .map { it.node ?: if (it.exponent == Rational.ONE) it.base else Pow(it.base, it.exponent, invented) }

            if (factors.isEmpty()) return num(coefficient)
            if (coefficient == Rational.ONE) return if (factors.size == 1) factors[0] else Mul(factors, invented)

            val only = factors.singleOrNull()
            if (only is Add) {
                // A rational times a sum, and nothing else, is that sum scaled term by
                // term. §6 leaves no choice about this: flattening makes `x + x` a sum
                // with doubled terms, so `2·x` has to be that same sum, or `x + x` and
                // `2·x` would be different objects after all.
                //
                // Scaling every term by the same non-zero number keeps the terms distinct
                // and in order, so this is canonical as it stands.
                val scaled = only.operands.map { operand ->
                    val (inner, key) = split(operand)
                    val scale = if (operand is Num) coefficient * operand.value else coefficient * inner
                    if (!withinBudget(scale)) return undefined(UndefinedReason.BUDGET_EXHAUSTED)
                    if (operand is Num) num(scale) else times(scale, key)
                }
                return Add(scaled, invented)
            }
            return Mul(listOf<Real>(num(coefficient)) + factors, invented)
        }

        /**
         * A sum as `content · primitive`: the rational every term has in common, signed
         * so that the primitive part opens with a positive term.
         *
         * Inside a product a sum is always held this way, with its content folded into
         * the product's coefficient. That is what makes a product independent of how it
         * was grouped — `(a · k) · c` and `a · (k · c)` would otherwise leave the rational
         * `k` spread through whichever sum it met first — and it is what lets rule 4 see
         * that `2 + 2√2` and `1 + √2` are the same base.
         *
         * Standing on its own, a sum is left exactly as it is. `√2 + 1/2` is not rewritten
         * as `(2√2 + 1) / 2` just for existing.
         */
        private fun primitive(sum: Add): Pair<Rational, Add> {
            var top = Natural.ZERO
            var bottom = Natural.ONE
            for (operand in sum.operands) {
                val coefficient = if (operand is Num) operand.value else split(operand).first
                top = top.gcd(coefficient.numerator.magnitude)
                bottom = lcm(bottom, coefficient.denominator)
            }
            val leading = split(sum.operands[0]).first
            val content = Rational.of(Integer.of(top, isNegative = leading.sign < 0), bottom)
            if (content == Rational.ONE) return Rational.ONE to sum

            val inverse = checkNotNull(content.reciprocalOrNull())
            val operands = sum.operands.map { operand ->
                if (operand is Num) {
                    num(operand.value * inverse)
                } else {
                    val (coefficient, key) = split(operand)
                    times(coefficient * inverse, key)
                }
            }
            return content to Add(operands, invented)
        }

        private fun lcm(a: Natural, b: Natural): Natural = a.divRem(a.gcd(b)).quotient * b

        // ---------------------------------------------------------------- powers

        /**
         * What happens next to the raw power `base ^ exponent`: §4.4.1's guards, then
         * §6's rules 2, 1, 3 and 5, then plain arithmetic, then nothing at all.
         */
        fun reduce(base: Real, exponent: Rational): Reduction {
            // Rule 2, and the reason it has a condition: 0⁰ has no agreed value.
            if (exponent.isZero) {
                val known = oracle.decide(base) { it.isNonZero || it.isZero }
                return when {
                    known.isNonZero -> Reduction.ByRule(Rule.POW_ZERO, settled = num(Rational.ONE))
                    known.isZero -> Reduction.Failed(UndefinedReason.NOT_IN_DOMAIN)
                    else -> Reduction.Failed(UndefinedReason.SIGN_UNKNOWN)
                }
            }

            // Rule 1.
            if (exponent == Rational.ONE) return Reduction.ByRule(Rule.POW_ONE, settled = base)

            // Division by zero, arriving disguised as a negative exponent. It must never
            // proceed on the assumption that an undecided base is non-zero: returning a
            // reciprocal of zero as an ordinary real would be a wrong answer.
            if (exponent.sign < 0) {
                val known = oracle.decide(base) { it.isNonZero || it.isZero }
                if (known.isZero) return Reduction.Failed(UndefinedReason.DIVISION_BY_ZERO)
                if (!known.isNonZero) return Reduction.Failed(UndefinedReason.SIGN_UNKNOWN)
            }

            if (base is Num) return numeric(base, exponent)

            // (a · b)ᵉ = aᵉ · bᵉ, where that is true. Not one of the five rules: it is
            // flattening. Without it a product would hide its factors from rule 4, and
            // `x / x` for x = √2 · √3 would never notice that it is 1.
            if (base is Mul && spreads(base, exponent)) return Reduction.Spread(base.operands)

            // The same for a sum with a common rational: (2 + 2√2)ⁿ is 2ⁿ · (1 + √2)ⁿ,
            // which is what keeps `x · x` and `pow(x, 2)` the same object.
            if (base is Add && exponent.isInteger) {
                val (content, core) = primitive(base)
                if (content != Rational.ONE) return Reduction.Spread(listOf(num(content), core))
            }

            // Rule 3 — where it is true.
            if (base is Pow && merges(base, exponent)) {
                return Reduction.ByRule(Rule.POW_OF_POW, base = base.base, exponent = base.exponent * exponent)
            }

            // An even root needs a non-negative base. A negative one is complex's seat.
            if (exponent.denominator.isEven) {
                val known = oracle.decide(base) { it.isNonNegative || it.isNegative }
                if (known.isNegative) return Reduction.Failed(UndefinedReason.NOT_REPRESENTABLE_YET)
                if (!known.isNonNegative) return Reduction.Failed(UndefinedReason.SIGN_UNKNOWN)
            }
            return Reduction.Done(Pow(base, exponent, invented))
        }

        /**
         * Whether `Pow(Pow(x, a), b)` really is `Pow(x, a·b)`.
         *
         * As written in §6, rule 3 has no condition. Over the reals it needs one:
         * `((-2)²)^(1/2)` is `2`, while `(-2)^(2 · 1/2)` is `-2`. The identity holds
         * whenever `b` is a whole number, and whenever `b`'s denominator is odd; with an
         * even root on the outside it holds only for `x >= 0`. So in that last case the
         * rule fires when `x` is *proven* non-negative, and otherwise it does not fire
         * at all — the powers stay nested, which is merely incomplete.
         */
        private fun merges(inner: Pow, outer: Rational): Boolean =
            outer.isInteger ||
                !outer.denominator.isEven ||
                oracle.decide(inner.base) { it.isNonNegative || it.isNegative }.isNonNegative

        /**
         * Whether `(a · b)ᵉ` really is `aᵉ · bᵉ`.
         *
         * For a whole exponent, always. For an odd root, always: odd roots exist across
         * the whole line and multiply through. For an even root it holds only when every
         * factor is non-negative on its own — `√((-2) · (-3))` is `√6`, while `√-2 · √-3`
         * is two things that do not exist — so there the product is split only when each
         * factor is *proven* non-negative, and otherwise it is left whole.
         */
        private fun spreads(base: Mul, exponent: Rational): Boolean =
            exponent.isInteger ||
                !exponent.denominator.isEven ||
                base.operands.all { operand ->
                    oracle.decide(operand) { it.isNonNegative || it.isNegative }.isNonNegative
                }

        /** A rational to a rational power: arithmetic where it is whole, rule 5 where a root is exact. */
        private fun numeric(base: Num, exponent: Rational): Reduction {
            val value = base.value
            val up = exponent.numerator
            val down = exponent.denominator

            // A whole power of a rational is arithmetic, exactly as 3 · 4 is. It is not
            // one of the five rules, so it gets a caption and no beat of its own.
            if (down == Natural.ONE) {
                val folded = power(value, up) ?: return Reduction.Failed(UndefinedReason.BUDGET_EXHAUSTED)
                return Reduction.Done(num(folded))
            }

            // From here on there is a root in it. (A negative exponent has already had
            // its base proven non-zero, so a zero base here has a positive exponent.)
            if (value.isZero) return Reduction.ByRule(Rule.ROOT_EXACT, settled = num(Rational.ZERO))

            // Negative bases: the root index decides. Odd, and a real root exists.
            if (value.sign < 0 && down.isEven) return Reduction.Failed(UndefinedReason.NOT_REPRESENTABLE_YET)

            // Rule 5: only when the root comes out exactly.
            val root = exactRoot(value.abs(), down) ?: return Reduction.Done(Pow(base, exponent, invented))
            val signed = if (value.sign < 0) -root else root
            val result = power(signed, up) ?: return Reduction.Failed(UndefinedReason.BUDGET_EXHAUSTED)
            return Reduction.ByRule(Rule.ROOT_EXACT, settled = num(result))
        }

        /**
         * `value ^ exponent` for a whole, non-zero [exponent], or `null` if the answer
         * would be past the magnitude budget. The size is estimated before any
         * multiplying is done: the estimate is the whole point.
         */
        private fun power(value: Rational, exponent: Integer): Rational? {
            if (value.isZero) return Rational.ZERO
            if (value.numerator.magnitude == Natural.ONE && value.denominator == Natural.ONE) {
                // ±1 to any power, however large the power.
                return if (value.sign < 0 && !exponent.magnitude.isEven) value else Rational.ONE
            }
            val times = exponent.magnitude.toIntOrNull() ?: return null
            // A number of b bits is at least 2^(b-1), so its n-th power has more than
            // (b-1)·n bits. If even that floor is over budget there is nothing to compute.
            val widest = maxOf(value.numerator.magnitude.bitLength, value.denominator.bitLength)
            if ((widest - 1).toLong() * times > limits.maxMagnitudeBits) return null
            val result = checkNotNull(value.powOrNull(if (exponent.isNegative) -times else times))
            return result.takeIf(::withinBudget)
        }

        /** The exact [index]-th root of a positive rational, or `null` if it has none. */
        private fun exactRoot(value: Rational, index: Natural): Rational? {
            val top = exactRoot(value.numerator.magnitude, index) ?: return null
            val bottom = exactRoot(value.denominator, index) ?: return null
            return Rational.of(Integer.of(top), bottom)
        }

        private fun exactRoot(value: Natural, index: Natural): Natural? {
            if (value.bitLength <= 1) return value // 0 and 1 are every root of themselves
            val times = index.toIntOrNull() ?: return null
            // Anything above 1 raised to this index has more bits than the number does.
            if (times >= value.bitLength) return null
            val root = value.floorRoot(times)
            return if (root.pow(times) == value) root else null
        }
    }

    private companion object {
        val MINUS_ONE: Rational = Rational.of(-1)

        /** The lowered `-1`, shown as lowering wrote it rather than as a negation. */
        val MINUS_ONE_SHOWN: Notation = Notation.Numeral("-1", whole = true)
    }
}
