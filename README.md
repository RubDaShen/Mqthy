
---

# libGDX

A [libGDX](https://libgdx.com/) project generated with [gdx-liftoff](https://github.com/libgdx/gdx-liftoff).

This project was generated with a template including simple application launchers and a main class extending `Game` that sets the first screen.

## Platforms

- `core`: Main module with the application logic shared by all platforms.
- `lwjgl3`: Primary desktop platform using LWJGL3; was called 'desktop' in older docs.
- `android`: Android mobile platform. Needs Android SDK.
- `ios`: iOS mobile platform using RoboVM.

## Gradle

This project uses [Gradle](https://gradle.org/) to manage dependencies.
The Gradle wrapper was included, so you can run Gradle tasks using `gradlew.bat` or `./gradlew` commands.
Useful Gradle tasks and flags:

- `--continue`: when using this flag, errors will not stop the tasks from running.
- `--daemon`: thanks to this flag, Gradle daemon will be used to run chosen tasks.
- `--offline`: when using this flag, cached dependency archives will be used.
- `--refresh-dependencies`: this flag forces validation of all dependencies. Useful for snapshot versions.
- `android:lint`: performs Android project validation.
- `build`: builds sources and archives of every project.
- `cleanEclipse`: removes Eclipse project data.
- `cleanIdea`: removes IntelliJ project data.
- `clean`: removes `build` folders, which store compiled classes and built archives.
- `eclipse`: generates Eclipse project data.
- `idea`: generates IntelliJ project data.
- `lwjgl3:jar`: builds application's runnable jar, which can be found at `lwjgl3/build/libs`.
- `lwjgl3:run`: starts the application.
- `test`: runs unit tests (if any).

Note that most tasks that are not specific to a single project can be run with `name:` prefix, where the `name` should be replaced with the ID of a specific project.
For example, `core:clean` removes `build` folder only from the `core` project.

---

# Mqthy

A **mathematical programming language** paired with a 2D animated world.

The name means "math-y" — little math. The `q` replaces the `a` for aesthetic reasons only; it carries no meaning.

Mqthy is a personal project. It is not a product and has no release plan.

---

## 1. The thesis

Mqthy does not store numbers as `float` or `double`. Every value is a **symbolic expression tree** over exact rationals.

This is the entire point of the project. `root(value=2, index=2)` is √2 — a node, not `1.4142135`. Because of that:

```mqthy
val e = multiply(root(value=2, index=2), root(value=2, index=2));
// e : natural = 2      — exactly, not 2.0000000000000004
```

A language that collapses √2 to a double is a calculator. Mqthy is not that. Any change that introduces `toDouble()` into evaluation is a change that defeats the project.

Numeric expansion happens **only** at display time, on request, with an explicit digit budget.

---

## 2. Repository and module layout

Repo name: `Mqthy`. Source file extension: `.mqthy`.

Generate the libGDX skeleton with **gdx-liftoff** (Kotlin, LWJGL3 desktop target), then add one module by hand:

```
Mqthy/
  mqthy/     ← the language. Plain Kotlin + JUnit. NO libGDX.
  core/      ← the world / animation. depends on :mqthy
  lwjgl3/    ← desktop launcher
```

- `settings.gradle` → `include 'mqthy'`
- `core/build.gradle` → `implementation project(':mqthy')`
- `mqthy/build.gradle` → **must never list libGDX as a dependency**

**This is a hard architectural rule.** The dependency runs one direction only: `core → mqthy`. Because libGDX is not on the `mqthy` classpath, `import com.badlogic.gdx.*` will not compile there. The decoupling is enforced by the build, not by discipline.

Consequence: the language test suite runs in milliseconds with no GL context and no window. Iterate on the evaluator headlessly.

---

## 3. The type lattice

```
natural ⊂ integer ⊂ rational ⊂ real
```

This hierarchy is inherited from mathematics, not invented. Do not extend or reinterpret it.

| Type | Representation |
|---|---|
| `natural` | unbounded magnitude — `0, 1, 2, …` |
| `integer` | `natural` + sign flag |
| `rational` | two integers, always reduced by GCD |
| `real` | expression tree over rationals |
| `undefined` | its own type, carrying a reason (§5) |

**Every value carries two types:**

- **declared type** — the annotation, if written. Acts as a *filter*, not a constraint.
- **computed type** — the tightest type the value actually inhabits, determined after simplification.

Widening is implicit and always safe (`natural` → `integer` → `rational` → `real`).
Narrowing yields `undefined(narrowing)`.

Type annotations are optional. When omitted, the value's type is its computed type.

Simplification can narrow the computed type: `root(value=4, index=2)` is declared-or-inferred `real` but computes to `natural = 2`. This is a first-class event and gets an animation (§9).

---

## 4. Syntax

### 4.1 Declarations

```mqthy
val a: natural = 3;
val b: integer = -4;
val c: rational = 0.5;
val d: real = root(value=2, index=2);
val e = add(1, multiply(3, 4));   // annotation optional
```

`val` and `var` both parse and are **semantically identical in v0.1**, because v0.1 has no assignment statement. Rebinding arrives in v0.2.

### 4.2 Functions over operators

Mqthy prefers function calls to operators, because function calls make evaluation order explicit in the source:

```mqthy
val a: integer = 1 + 3 * 4;              // order is implicit
val b: integer = add(1, multiply(3, 4)); // order is visible
```

Both forms exist. **Operators desugar into function calls at parse time.** After parsing, `1 + 3` and `add(1, 3)` are the same AST node — one node kind, one evaluator path, one animation. The parser still implements precedence; desugaring is what removes the ambiguity downstream, not the operator syntax itself.

### 4.3 Function set (v0.1)

| Function | Operator | Notes |
|---|---|---|
| `add(x, y)` | `x + y` | |
| `subtract(x, y)` | `x - y` | |
| `multiply(x, y)` | `x * y` | |
| `divide(x, y)` | `x / y` | `y = 0` → `undefined(division_by_zero)` |
| `negate(x)` | `-x` | unary minus desugars here |
| `pow(x, n)` | — | |
| `root(value=, index=)` | — | named arguments |
| `abs(x)` | — | see §4.6 |

All functions accept and return `real` — the top of the lattice, so they accept any value beneath it. The computed type is narrowed after evaluation.

Arguments are **binary at the surface** (exactly two, except `negate`/`abs`). Internally, `Add` and `Mul` are **n-ary and flattened** with sorted operands, so that `add(add(1,2),3)` and `add(1,add(2,3))` canonicalize identically.

### 4.4 `root` and `pow` are one node

Internally there is a single node: `Pow(base, rationalExponent)`.

- `pow(x, n)` → `Pow(x, n)`
- `root(x, n)` → `Pow(x, 1/n)`

Radicals are a **display form** of rational exponents. This is what production CAS engines do, and it gives you one node kind, one canonicalizer, one animation.

Because `index` is itself a `real`, `root` chains and subsumes exponentiation:

```mqthy
val p = root(value=2, index=divide(1, 3));  // Pow(2, 3) = 8
```

### 4.5 Literals

- `0.5` is **exactly** the rational `1/2`. A decimal literal is a rational literal. It is never a float, at any stage.
- There is **no fraction literal**. `1/3` is `divide(1, 3)`. This removes a parser ambiguity.
- `-4` is `negate(4)`.

### 4.6 `abs` instead of narrowing casts

An earlier design considered making `val a: natural = subtract(3, 5)` yield `2` — silently taking the absolute value at the binding site. **This is rejected**, because it breaks substitution:

```mqthy
val t: natural = subtract(3, 5);         // -2 → 2
val u: natural = add(t, 1);              // 3

val v: natural = add(subtract(3, 5), 1); // -1 → 1
```

Identical mathematics, different answers, differing only in whether an intermediate got a name. Since the evaluator's core job is rewriting trees, every canonicalization crossing a narrowing boundary would silently change behavior. It also invents a ℤ→ℕ collapse that mathematics does not have, forfeiting the "inherited and therefore correct" property of the lattice. And a value flipping sign with no code causing it emits no event, so it cannot be animated honestly.

The behavior is available as an ordinary function instead: `abs(subtract(3, 5))` is `2`. It composes, it is visible in the source, and it animates.

---

## 5. Errors vs. undefined

**The rule: textual failures are errors, mathematical failures are values.**

- **Syntax errors are real compile errors.** `val a: natural = add(1,;` has no expression to hand a value back from. Report it, fail the compile.
- **Every syntactically valid expression evaluates to a value.** Division by zero does not throw. It returns `undefined`.

`undefined` is a type, not a sentinel and not an error string. It carries a **reason**:

| Reason | Cause |
|---|---|
| `division_by_zero` | `divide(x, 0)` |
| `narrowing` | value does not fit its declared type |
| `not_in_domain` | operation undefined for its input |
| `not_representable_yet` | `root(value=-4, index=2)` — reserved for `complex` in v0.2 |
| `budget_exhausted` | evaluation exceeded the step budget (§6) |

Keep `not_representable_yet` distinct from `not_in_domain`. When `complex` lands, those are exactly the expressions that gain a value, and finding them by reason tag is trivial where finding them by archaeology is not.

**`undefined` is absorbing.** Any operation with an `undefined` operand yields `undefined`, with no shortcuts:

```mqthy
val i = add(1, divide(1, 0));       // undefined(division_by_zero)
val j = multiply(0, divide(1, 0));  // undefined(division_by_zero) — NOT 0
```

Consistency beats cleverness here, and it makes `undefined` a good character: a ghost figure that ghosts whatever it touches.

The diagnostic is now a property of the value, readable in its thought bubble. **The world is the error console.**

---

## 6. Evaluation

Pipeline:

```
source → lexer → Pratt parser → AST → type checker → evaluator → event stream
```

**Canonicalize on construction.** Node constructors are smart constructors, not dumb containers. `Mul(a, b)` folds rational coefficients, collapses identities, flattens nested same-kind nodes, and sorts commutative operands into a stable order *before returning*. Without this, `x + x` and `2·x` are different objects and structural equality lies.

**The v0.1 simplification rule set — exactly these five:**

1. `Pow(x, 1)` → `x`
2. `Pow(x, 0)` → `1`
3. `Pow(Pow(x, a), b)` → `Pow(x, a·b)`
4. `Pow(a, p) · Pow(a, q)` → `Pow(a, p+q)`
5. Exact root extraction — `Pow(4, 1/2)` → `2`

Rule 4 is what makes the acceptance test pass. Rule 5 produces the best transformation animation.

**Canonicalization is incomplete by design.** Nested radical denesting is a genuinely hard algorithm and is not attempted. Two structurally distinct expressions may be mathematically equal — that is acceptable. A wrong answer is not.

**Step budget.** Values are unbounded, so evaluation can run arbitrarily long, and nothing crashes to stop it. Enforce a step budget; on exhaustion, yield `undefined(budget_exhausted)`.

---

## 7. Source spans — build this first

Playback highlights **one instruction at a time, not one line at a time**. Highlighting `multiply(3,4)` inside `add(1, multiply(3,4))` requires a sub-line character range, so:

- every **token** carries `(line, column, length)`
- every **AST node** carries a span covering its entire subtree
- every **event** carries the span of the node that produced it

Retrofitting spans touches the lexer, the parser, and the event schema simultaneously and is miserable. On day one it costs nearly nothing. **Do it in the first commit.**

---

## 8. The event stream

The evaluator does not render. It **emits an ordered event stream** that the world consumes on its own clock. Evaluation is instantaneous; playback is timed.

This buys three things: the language is testable headlessly, playback can pause/step/scrub, and the world can never reach back into the evaluator.

Events are **nested, not flat** — `BEGIN`/`END` spans with parent IDs. A flat log loses the shape of `(a+b)·c`, which means the camera can never focus a subexpression and deep recursion can never be fast-forwarded as a montage.

### 8.1 Event kinds

| Event | Fields | Meaning |
|---|---|---|
| `BEGIN` | `id, parentId, nodeKind, span` | entering a subexpression |
| `END` | `id` | leaving it |
| `SPAWN` | `id, valueId, display, type, span` | a literal enters the world |
| `ABSORB` | `id, operandIds[], resultId, op, display, type, span` | operands consumed, result emerges |
| `SIMPLIFY` | `id, valueId, resultId, rule, displayBefore, displayAfter, span` | rewrite in place |
| `BIND` | `id, valueId, name, declaredType, computedType, span` | value becomes a named citizen |
| `UNDEFINED` | `id, valueId, reason, span` | value became undefined |

### 8.2 Sample trace

For `val f = add(1, multiply(3, 4));`

```json
[
  {"kind":"BEGIN","id":1,"parentId":null,"nodeKind":"Decl","span":[1,0,30]},
  {"kind":"BEGIN","id":2,"parentId":1,"nodeKind":"Add","span":[1,10,19]},
  {"kind":"SPAWN","id":3,"parentId":2,"valueId":"v1","display":"1","type":"natural","span":[1,14,1]},
  {"kind":"BEGIN","id":4,"parentId":2,"nodeKind":"Mul","span":[1,17,14]},
  {"kind":"SPAWN","id":5,"parentId":4,"valueId":"v2","display":"3","type":"natural","span":[1,26,1]},
  {"kind":"SPAWN","id":6,"parentId":4,"valueId":"v3","display":"4","type":"natural","span":[1,29,1]},
  {"kind":"ABSORB","id":7,"parentId":4,"operandIds":["v2","v3"],"resultId":"v4",
   "op":"multiply","display":"12","type":"natural","span":[1,17,14]},
  {"kind":"END","id":4},
  {"kind":"ABSORB","id":8,"parentId":2,"operandIds":["v1","v4"],"resultId":"v5",
   "op":"add","display":"13","type":"natural","span":[1,10,19]},
  {"kind":"END","id":2},
  {"kind":"BIND","id":9,"parentId":1,"valueId":"v5","name":"f",
   "declaredType":null,"computedType":"natural","span":[1,0,30]},
  {"kind":"END","id":1}
]
```

---

## 9. The world

### 9.1 One character system

There is **no distinction between "citizens" and "combatants"**. Every value is a citizen. The only difference is lifespan:

- **Named values** — persist after the run completes, wear their **name**, rest at the edges of the arena.
- **Unnamed values** — short-lived, wear their **rendered value**, spawn in the arena, and are absorbed by the next operation.

### 9.2 One animation primitive

Every operation is the same verb: **operands are absorbed, a result emerges.** Add, multiply, root, simplify — one primitive, retimed and re-effected per operator. Four animations total for v0.1:

1. **spawn** — a value enters
2. **absorb** — operands consumed, result emerges
3. **transform** — a value simplifies or narrows in place (`√4` → `2`)
4. **idle** — a named citizen waiting

### 9.3 Visual direction

Alan Becker's animation *style* — smooth, cartoon-dramatic, heavy on visual effects. **Not** a premise that the characters are fighting. The characters are not combatants; they are simply animated in that idiom.

Characters are the variable's name (or rendered value) as a glyph with limbs.

### 9.4 Playback

- **A beat is one event, not one node.** `add(1, multiply(3,4))` plays as: spawn `1` · spawn `3` · spawn `4` · absorb → `12` · absorb → `13` · bind → `f`. Six beats.
- Default **0.5s per beat**, held in config, with a speed control: 1× / 2× / 8×.
- The editor half **highlights the active source span** in sync with the current beat.
- The camera focus follows the active `BEGIN`/`END` span.
- **Re-run policy:** cancel the running timeline, clear the world, replay from zero. Predictable beats clever.

### 9.5 Inspection

Hover (desktop) or tap (Android, long-term) shows a thought bubble with the value's **tree**, not its decimal:

- first tap on `d` → `√2`
- second tap → `1.41421356…`

The value being a structure is the whole thesis. Let the UI make that argument.

### 9.6 Display forms

Display is separate from canonical form:

| Canonical | Displayed |
|---|---|
| `Pow(2, 1/2)` | `√2` |
| `Pow(x, 2)` | `x²` |
| `Rational(3, 4)` | `3/4` |
| `undefined(division_by_zero)` | `undefined` + reason in bubble |

Decimal expansion requires a digit budget and an ellipsis. `1/3` never terminates.

---

## 10. Arithmetic backend

Values are unbounded, so the number layer sits under everything:

```
world / animation
evaluator + event stream
Real      — tree of Pow, Add, Mul over rationals
Rational  — two Integers, reduced by GCD
Integer   — Natural + sign flag
Natural   — unbounded magnitude          ← everything above lands here
```

### 10.1 v0.1: interface now, `BigInteger` behind it

Define the `Natural` interface immediately. **Back it with `java.math.BigInteger` for v0.1.** Writing the bignum by hand is weeks of work orthogonal to everything that makes Mqthy *Mqthy*, and the semantics are identical either way — `BigInteger` is already an unbounded limb array with no 32/64-bit ceiling.

Swap a hand-written implementation in behind the interface later, with the golden tests as the safety net. The side quest must never block the fun part.

### 10.2 Design for the eventual hand-written version

Recorded here so the interface is shaped correctly now:

- **Sign + magnitude, never two's complement.** This mirrors the lattice: a `natural` *is* the magnitude alone; an `integer` is a magnitude plus a sign flag. The types share a layout instead of converting.
- **Limbs of 2³², held in `UInt`, products accumulated in `ULong`.** Schoolbook multiplication needs a container twice the limb width; the JVM has 64-bit but no 128-bit, so 2³² is forced, not chosen. The worst case in the inner loop — (B−1)² + (B−1) + (B−1) — is exactly `ULong.MAX_VALUE`, with no bits to spare.
- Unsigned limbs, because sign lives in a separate flag. A signed limb type would waste a bit and break carry logic.
- **Invariants:** no leading zero limbs, ever; zero is always positive-signed. Enforce on construction, and equality becomes structural — same discipline as the expression trees.

### 10.3 Difficulty order

1. **Add, subtract, compare** — an afternoon.
2. **Schoolbook multiply** — another afternoon, and fast enough forever at these sizes. Karatsuba only wins past ~1000 limbs. Do not write it.
3. **Stein's binary GCD** — write this early. It uses only subtraction, comparison, and bit shifts, so it works *before* division exists. It is also the hot path: `rational` must stay reduced (6/8 and 3/4 must be the same value, and `a/b + c/d = (ad+cb)/(bd)` grows denominators exponentially without reduction), so every rational operation ends in a GCD.
4. **Knuth's Algorithm D** (TAOCP vol. 2, §4.3.1) — the wall. Long division where quotient digits must be *estimated* from the leading limbs, because in base 2³² you cannot see the answer. Normalizing so the divisor's leading limb is ≥ half the base bounds the estimate error at 2, so a correction pass always fixes it. Days of work, and the classic home of a bug that fires once in 10⁶ operands.

### 10.4 Differential testing

Non-negotiable for the hand-written backend: generate millions of random operand pairs, run both the custom implementation and `BigInteger`, assert equality. This finds the Algorithm D correction bug in minutes instead of in six months of confused animations.

---

## 11. Explicitly out of scope for v0.1

Cutting these is the point. Do not add them.

- **`==` and all comparisons.** Deciding whether an arbitrary symbolic expression equals zero is undecidable in general (Richardson's theorem), so equality on `real` can only be sound-and-incomplete: structural equality on canonical forms plus a numeric fallback with interval bounds, and a third answer — *unknown*. Worth doing properly in v0.2, not hacked in now.
- **`complex`.** v0.2. It is the obvious next type and it will be tempting now. `not_representable_yet` reserves its seat.
- **Assignment / rebinding.** v0.2, with a "becoming" animation — a character transforming into another. That is a headline feature, not a leftover.
- **π, e, trig, logarithms.**
- **User-defined functions, control flow, collections, strings, I/O, comments.**
- **Karatsuba multiplication.**

---

## 12. Acceptance test for v0.1

One sentence defines "done":

> **Type four lines, press Run, and watch `√2 · √2` become `2` on screen.**

```mqthy
val a: natural = 3;
val b: integer = -4;
val c: rational = 0.5;
val e = multiply(root(value=2, index=2), root(value=2, index=2));
```

`e` is `natural = 2`, exactly, and the transformation is visible as an animation.

Smallest slice worth building first: naturals, `add`, spawn, one absorb. If that is delightful, everything else is more of it.

---

## 13. Golden tests

Language-level tests, runnable headlessly in the `mqthy` module. `input → expected (computedType, canonical display)`.

| # | Input | Expected |
|---|---|---|
| 1 | `val a: natural = 3;` | `natural`, `3` |
| 2 | `val b: integer = -4;` | `integer`, `-4` |
| 3 | `val c: rational = 0.5;` | `rational`, `1/2` |
| 4 | `val d: real = root(value=2, index=2);` | `real`, `√2` |
| 5 | `val e = multiply(root(value=2,index=2), root(value=2,index=2));` | `natural`, `2` |
| 6 | `val f = add(1, multiply(3, 4));` | `natural`, `13` |
| 7 | `val g = 1 + 3 * 4;` | `natural`, `13` (desugar equivalence with #6) |
| 8 | `val h = divide(1, 0);` | `undefined(division_by_zero)` |
| 9 | `val i = add(1, divide(1, 0));` | `undefined(division_by_zero)` |
| 10 | `val j = multiply(0, divide(1, 0));` | `undefined(division_by_zero)` — not `0` |
| 11 | `val k: natural = subtract(3, 5);` | `undefined(narrowing)` |
| 12 | `val l = subtract(3, 5);` | `integer`, `-2` |
| 13 | `val m: integer = 3;` | `integer`, `3` (widening) |
| 14 | `val n = root(value=4, index=2);` | `natural`, `2` (exact extraction) |
| 15 | `val o = pow(2, 3);` | `natural`, `8` |
| 16 | `val p = root(value=2, index=divide(1,3));` | `natural`, `8` (root subsumes pow) |
| 17 | `val q = divide(1, 3);` | `rational`, `1/3` |
| 18 | `val r = add(divide(1,2), divide(1,2));` | `natural`, `1` |
| 19 | `val s = root(value=-4, index=2);` | `undefined(not_representable_yet)` |
| 20 | `val t = abs(subtract(3, 5));` | `natural`, `2` |
| 21 | `val u = add(add(1,2), 3);` | `natural`, `6` — same canonical form as `add(1, add(2,3))` |
| 22 | `val v: natural = add(1,;` | **compile error** (syntax), not `undefined` |

---

## 14. Grammar (EBNF)

```ebnf
program     = { statement } ;
statement   = declaration ;

declaration = ( "val" | "var" ) identifier [ ":" type ] "=" expression ";" ;
type        = "natural" | "integer" | "rational" | "real" ;

expression  = term { ( "+" | "-" ) term } ;
term        = factor { ( "*" | "/" ) factor } ;
factor      = [ "-" ] primary ;
primary     = number
            | identifier
            | call
            | "(" expression ")" ;

call        = funcname "(" [ arglist ] ")" ;
arglist     = arg { "," arg } ;
arg         = [ identifier "=" ] expression ;
funcname    = "add" | "subtract" | "multiply" | "divide"
            | "negate" | "abs" | "pow" | "root" ;

number      = digit { digit } [ "." digit { digit } ] ;
identifier  = letter { letter | digit | "_" } ;
letter      = "a".."z" | "A".."Z" ;
digit       = "0".."9" ;
```

The EBNF above documents precedence. Implement with a **Pratt parser** — it handles precedence and unary minus more cleanly than recursive descent at this grammar's shape, and it makes adding operators in later versions trivial.

Every production must attach a source span (§7).

---

## 15. Build order

1. Liftoff skeleton + the `mqthy` module, with the no-libGDX rule enforced in `build.gradle`.
2. Lexer with spans. Pratt parser with spans. AST with spans.
3. `Natural`/`Integer`/`Rational` interfaces, `BigInteger`-backed.
4. `Real` nodes with smart constructors and the five simplification rules.
5. Type checker: declared vs. computed, widening, `undefined(narrowing)`.
6. Evaluator emitting the nested event stream.
7. Golden tests (§13) — **all green before any rendering code is written**.
8. Event-consuming timeline in `core`, with the beat clock and speed control.
9. Four animations: spawn, absorb, transform, idle.
10. Editor half: syntax highlighting, Run button, active-span highlight.
11. Thought bubbles: tree first, decimal on second tap.