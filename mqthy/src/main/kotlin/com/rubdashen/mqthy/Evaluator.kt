package com.rubdashen.mqthy

/**
 * README §6 — the whole pipeline, from source text to event stream:
 *
 * ```
 * source → lexer → Pratt parser → AST → type checker → evaluator → event stream
 * ```
 *
 * Throws [MqthyCompileError] for a textual failure — a syntax error, a name that refers
 * to nothing. Never for a mathematical one: those are values (§5), and they are in the
 * stream like everything else.
 */
fun evaluate(source: String, limits: Limits = Limits.DEFAULT): Evaluation =
    Evaluator(limits).evaluate(parse(source))

/** What running a program produced. */
class Evaluation internal constructor(
    /** §8 — the ordered, nested event stream: all the world ever sees. */
    val events: List<Event>,
    /** The named values the program left behind, in the order they were declared. */
    val names: List<NamedValue>,
) {
    /** §9.4 — the events worth a beat: everything but the brackets. */
    val beats: List<Event> get() = events.filter { it.isBeat }

    /** The named value called [name]. */
    operator fun get(name: String): NamedValue =
        names.firstOrNull { it.name == name } ?: throw NoSuchElementException("no value named '$name'")
}

/**
 * README §8 — walks the **surface** AST and emits the event stream.
 *
 * It does not render and it does not simplify. For each call it visits, it evaluates the
 * arguments, hands their values to [Algebra] — which lowers the call, builds the
 * canonical result and reports which rules fired — and writes down what happened as
 * events. Because it is the surface node being visited, `ABSORB.op` always has a
 * function the programmer wrote to name: `subtract` stays `subtract`.
 *
 * Lowering is therefore never an event. Neither is folding: `3 · 4` becoming `12` is the
 * absorb itself. What *is* an event beyond the absorb is each rule that fired, as a
 * `SIMPLIFY`, in the order it fired.
 */
class Evaluator(val limits: Limits = Limits.DEFAULT) {

    private val algebra = Algebra(limits)
    private val checker = TypeChecker(limits)

    /**
     * Evaluates [program] from the top. The names are checked first, so a program that
     * is wrong as text produces no events at all rather than half a stream.
     */
    fun evaluate(program: Program): Evaluation {
        checker.check(program)
        val run = Run()
        program.declarations.forEach(run::declare)
        return Evaluation(run.events, run.named)
    }

    /** A value together with the id it goes by in the stream. */
    private class Operand(val value: Value, val id: String)

    private inner class Run {

        val events = ArrayList<Event>()
        val named = ArrayList<NamedValue>()

        private val citizens = HashMap<String, Value>()
        private var lastEvent = 0
        private var lastValue = 0
        private var steps = 0

        private fun nextEvent(): Int = ++lastEvent

        private fun nextValue(): String = "v" + ++lastValue

        private fun begin(parent: Int?, kind: String, span: Span): Int {
            val id = nextEvent()
            events += Event.Begin(id, parent, kind, span)
            return id
        }

        /** `declaration = ( "val" | "var" ) identifier [ ":" type ] "=" expression ";"` */
        fun declare(declaration: Declaration) {
            val frame = begin(parent = null, kind = "declaration", span = declaration.span)
            val initial = evaluate(declaration.initializer, frame)

            // §3 — the annotation is a filter, applied here and nowhere else.
            val result = checker.bind(declaration, initial.value)
            val rejected = result.value as? Undefined
            if (rejected != null && initial.value is Real) {
                // The value was fine until it met its annotation. It becomes a ghost
                // where it stands — same character, same id — and is then named.
                events += Event.Undefined(nextEvent(), frame, initial.id, rejected.reason, rejected.origin.span)
            }

            events += Event.Bind(
                nextEvent(), frame, initial.id, declaration.name,
                declaration.declaredType, result.computedType, declaration.span,
            )
            events += Event.End(frame)

            citizens[declaration.name] = result.value
            named += result
        }

        private fun evaluate(expression: Expr, parent: Int): Operand = when (expression) {
            is NumberLit ->
                spawn(algebra.literal(expression.toRational(), expression.span), parent, expression.span, name = null)

            // A copy steps into the arena; the citizen stays at the edge (§9.1). The
            // checker has already established that the name exists.
            is VarRef -> spawn(citizens.getValue(expression.name), parent, expression.span, expression.name)

            is Call -> call(expression, parent)
        }

        private fun spawn(value: Value, parent: Int, span: Span, name: String?): Operand {
            val id = nextValue()
            events += Event.Spawn(nextEvent(), parent, id, value.display(), value.computedType, span, name)
            return Operand(value, id)
        }

        private fun call(call: Call, parent: Int): Operand {
            val frame = begin(parent, call.function.surfaceName, call.span)

            // Arguments are evaluated in the order they were written — a function call
            // makes its evaluation order visible in the source (§4.2), and
            // `root(index=2, value=4)` wrote its index first — but handed over in
            // parameter order, which is the order the parser keeps them in.
            val evaluated = arrayOfNulls<Operand>(call.arguments.size)
            for (index in call.arguments.indices.sortedBy { call.arguments[it].span.offset }) {
                evaluated[index] = evaluate(call.arguments[index].value, frame)
            }
            val operands = evaluated.map { checkNotNull(it) }
            val values = operands.map { it.value }

            // §5 — undefined is absorbing, and that comes before everything, the budget
            // included: a ghost is the answer whether or not there were steps left.
            val ghost = operands.firstOrNull { it.value is Undefined }
            steps++
            val outcome = if (ghost == null && steps > limits.maxSteps) {
                algebra.refuse(call.function, values, call.span, UndefinedReason.BUDGET_EXHAUSTED)
            } else {
                algebra.apply(call.function, values, call.span)
            }

            val result = absorb(call, frame, operands, ghost, outcome)
            events += Event.End(frame)
            return result
        }

        /** Writes down what one call did, and returns the value that came out of it. */
        private fun absorb(call: Call, frame: Int, operands: List<Operand>, ghost: Operand?, outcome: Outcome): Operand {
            val operandIds = operands.map { it.id }
            val value = outcome.value

            if (ghost != null) {
                // The ghost takes the others in and remains itself. It did not *become*
                // undefined here, so nothing announces that it did.
                events += Event.Absorb(
                    nextEvent(), frame, operandIds, ghost.id, call.function,
                    value.display(), value.computedType, caption = null, loweredForm = null, call.span,
                )
                return Operand(value, ghost.id)
            }

            val id = nextValue()
            when {
                // No value: the operands come together as written, and then go dark.
                value is Undefined -> {
                    events += Event.Absorb(
                        nextEvent(), frame, operandIds, id, call.function,
                        outcome.combination, UNSIMPLIFIED, caption = null, outcome.loweredForm, call.span,
                    )
                    events += Event.Undefined(nextEvent(), frame, id, value.reason, call.span)
                }

                // Rules fired. The absorb must not spoil the answer: it shows the
                // un-simplified combination, and the rules then morph that one character.
                outcome.trace.isNotEmpty() -> {
                    events += Event.Absorb(
                        nextEvent(), frame, operandIds, id, call.function,
                        outcome.combination, UNSIMPLIFIED, caption = null, outcome.loweredForm, call.span,
                    )
                    outcome.trace.forEachIndexed { index, step ->
                        val finished = index == outcome.trace.lastIndex
                        events += Event.Simplify(
                            nextEvent(), frame, id, id, step.rule, step.caption, step.before, step.after,
                            if (finished) value.computedType else UNSIMPLIFIED, call.span,
                        )
                    }
                }

                // Arithmetic. The absorb is the whole story, and the caption tells it.
                else -> {
                    val display = value.display()
                    events += Event.Absorb(
                        nextEvent(), frame, operandIds, id, call.function,
                        display, value.computedType, caption(outcome.combination, display), outcome.loweredForm, call.span,
                    )
                }
            }
            return Operand(value, id)
        }

        /** `3 · 4 = 12` — unless both sides already read the same, as `√2` and `√2` do. */
        private fun caption(combination: String, display: String): String? =
            if (combination.replace(" ", "") == display.replace(" ", "")) null else "$combination = $display"
    }

    private companion object {
        /** §8.1 — the type of anything not yet simplified: `√2 · √2` is `real`, whatever it is about to become. */
        val UNSIMPLIFIED: ComputedType = ComputedType.Numeric(TypeName.REAL)
    }
}
