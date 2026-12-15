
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

Liftoff also generates `android` and `ios`. **Keep `android`** — tap-to-inspect is a long-term target (§9.5). **Delete `ios`**, which has no plan and drags a RoboVM toolchain behind it.

`mqthy` **must be Kotlin.** Sealed class hierarchies for AST and `Real` nodes are the difference between a readable evaluator and a visitor-pattern swamp, and §10.2 needs `UInt`/`ULong`. The Kotlin plugin is already applied to every non-android subproject, so Kotlin sources compile the moment they exist. The two liftoff stubs in `core` are empty — convert them to Kotlin at the same time and keep the codebase one language.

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

Simplification can narrow the computed type: `root(value=4, index=2)` is declared-or-inferred `real` but computes to `natural = 2`. Because rule 5 fires there, it is a genuine `SIMPLIFY` and gets a transform animation (§9.2).

Narrowing **without** a rule firing has no animation, and needs none. In test 18, `1/2 + 1/2` computes to `natural = 1` — but the result was always going to be `1`, no form ever changed shape, and there is nothing to morph. The narrowing is carried entirely by the `type` field on the event. Do not add a separate `NARROW` event kind for this case.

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

### 4.4.1 Lowering: surface functions vs. canonical nodes

There are **two layers**, and conflating them is the easiest way to get this wrong.

**Layer 1 — parse.** Operators become function calls. After this step `1 - 3` and `subtract(1, 3)` are the same node. Eight surface functions exist, all carrying spans.

**Layer 2 — lower.** The eight surface functions collapse into **exactly three canonical node kinds**: `Add`, `Mul`, `Pow`.

| Surface | Canonical |
|---|---|
| `add(a, b)` | `Add(a, b)` |
| `subtract(a, b)` | `Add(a, Mul(-1, b))` |
| `multiply(a, b)` | `Mul(a, b)` |
| `divide(a, b)` | `Mul(a, Pow(b, -1))` |
| `negate(a)` | `Mul(-1, a)` |
| `pow(a, n)` | `Pow(a, n)` |
| `root(value=a, index=n)` | `Pow(a, 1/n)` |
| `abs(a)` | *no node* — see below |

Lowering must preserve spans: every canonical node inherits the span of the surface call that produced it.

**Constructor rules this forces:**

**Exponents must reduce to a rational.** `Pow`'s second argument is a `rational`, not a `real`. §4.3 lets `root`/`pow` *accept* any `real` argument, and §4.4's chaining relies on that — but after evaluation the exponent must be rational, or the node is **`undefined(non_rational_exponent)`**.

This is not fussiness. `2^√2` is *transcendental* (Gelfond–Schneider), so a single irrational exponent leaves the algebraic numbers, and §4.4.1's entire sign-decidability argument — along with §11's claim that Richardson's theorem stays dormant — collapses with it. **The premise is worth more than the generality.** Test 16 is unaffected: `1/(1/3) = 3` is rational.

Give this its own reason, distinct from `not_representable_yet`. The latter's whole job is to mark expressions that gain a value when `complex` lands; transcendental exponents gain theirs when π and e land, which is separate work. One tag per migration.

**The zero guards must handle a symbolic base, not just a literal `0`.**

- `Pow(x, p)` where `p < 0` → **`undefined(division_by_zero)`** when `x` is *proven* zero. Division by zero arrives disguised as a negative exponent, and must still report the reason the programmer recognises. Covers `divide(x, 0)`, `pow(0, -2)` and `root(value=0, index=-1)` through one guard.
- `Pow(x, 0)` → `1` **only when `x` is proven non-zero.** 0⁰ has no agreed value in analysis and a language whose thesis is exactness should not quietly adopt a convention, so `Pow(0, 0)` → **`undefined(not_in_domain)`**. (If you'd rather take the combinatorial `0⁰ = 1`, this is the one line to change.)
- **If the tier stack (below) cannot settle whether `x` is zero, both guards yield `undefined(sign_unknown)`.** They must never proceed on the assumption that an undecided base is non-zero. Tier 2 proves *non*-zero cheaply, so ordinary cases cost nothing — but for a base that is exactly zero and does not canonicalize (the denesting example below), silently returning a reciprocal of zero as an ordinary real would be a **wrong answer**, not merely an incomplete one. §6 permits incompleteness and forbids wrongness. This is the one place where a missing `undefined` is unsound.
- No rule can produce `Pow(0, 0)` by accident: rule 4 would need `Pow(0, p) · Pow(0, -p)`, and the negative-exponent factor already returned `undefined` at construction, so absorption fires first.

**Negative bases: the root index decides.** For `Pow(x, p/q)` with `x < 0` and the exponent in lowest terms, `q` **odd** → a real value exists (`root(value=-8, index=3)` is `-2`); `q` **even** → `undefined(not_representable_yet)`. Only the even case is complex's seat.

⚠️ This is a **branch choice**, and it will need revisiting in v0.2. The principal cube root of −8 in complex analysis is `1 + i√3`, not `-2`. v0.1 has no complex numbers, so returning the real root is both correct here and what a programmer expects — but when `complex` lands, this rule silently changes answers unless it is deliberately preserved. Flag it in the v0.2 migration, don't rediscover it.

**`abs` is evaluated eagerly and never becomes a node.**

`abs` is the one v0.1 function with no algebraic decomposition. Adding a fourth canonical node kind would cost every rule an `Abs` case, and for what — a function whose only stated job (§4.6) is flipping the sign of integers.

The deeper reason not to: `abs` requires knowing a value's **sign**, and sign is the one thing a symbolic tree doesn't carry on its face.

But sign is **decidable** here. v0.1's values are rationals closed under `+`, `×` and rational powers — that is the field of **algebraic numbers**, where sign-testing and zero-testing both have algorithms. (Richardson's undecidability needs transcendentals; §11 defers those, so it does not bite yet.) `abs` is not blocked on theory, only on machinery.

Three-tier decision procedure, cheapest first:

1. **Structural.** Computed type `rational` or below → the sign flag already has it. A `Pow` with non-negative rational base is non-negative. This covers everything `abs` is actually for in v0.1 (§4.6), at zero cost.
2. **Numeric.** Evaluate the tree to a rational interval `[lo, hi]` at increasing precision. The moment the interval excludes zero, the sign is *proven*. `√2 - 1` settles after a few digits, because `[0.414, 0.415]` is nowhere near zero. **This is not an approximation of the answer** — it is an exact decision, after which the untouched tree is returned. `abs(subtract(root(value=2,index=2), 1))` is `√2 - 1`, not a decimal.
3. **Budget exhausted** → `undefined(sign_unknown)`.

**Interval testing is one-sided, and this is not a tuning problem.** An interval can prove a value is *non*-zero, by excluding zero. It can never prove a value *is* zero — any sound interval around zero contains zero, at every precision. So a value that is exactly zero exhausts any budget, whether it is 50 digits or 50,000. Do not tune the budget hoping to fix such a case; set it to whatever keeps the UI responsive and accept tier 3.

Completing the test requires leaving intervals behind entirely — either a symbolic rewrite that reduces the expression to literal `0` (see denesting, §11), or a **separation bound**: for an algebraic number of known degree and coefficient height there is a computable ε such that any nonzero value exceeds it, so an interval narrower than ε that still contains zero proves the value *is* zero. Computing that bound needs minimal-polynomial machinery, which is the v0.2 work that also brings `==`.

Tier 2 is free infrastructure: §9.5's tap-to-decimal needs exactly this interval evaluator. Sign determination is that same function plus a zero-exclusion check.

Tier 3 is not hypothetical. §6 declines to denest nested radicals, so `√(3+2√2) − (1+√2)` — which is exactly `0` — never canonicalizes to zero, and every interval around it straddles zero no matter the precision. **Incomplete canonicalization is the cause of `sign_unknown`**, and saying so is the honest thing for the value to do.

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
| `non_rational_exponent` | `Pow` exponent didn't reduce to a rational (§4.4.1) — reserved for π/e in a later version |
| `sign_unknown` | sign of a symbolic real not settled within the precision budget (§4.4.1) |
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

**Constructors must return a rewrite trace, not just a node.**

Canonicalizing on construction means `Mul(√2, √2)` returns `2` directly — the intermediate `Pow(2, 1)` never exists as an observable value. Left there, §12's headline is unbuildable: the evaluator would emit only `ABSORB(op: "multiply", display: "2")`, `√2` and `2` would never coexist on screen, and `SIMPLIFY` (§8.1) would be unreachable dead code.

So the constructor signature across the whole `Real` layer is:

```
Mul(a, b) → (canonicalNode, List<RewriteStep>)
```

where each `RewriteStep` carries the rule that fired, plus the form before and after. `Mul(√2, √2)` returns `2` along with `[rule 4: √2·√2 → 2¹, rule 1: 2¹ → 2]`. The evaluator emits one `SIMPLIFY` per step. **The becoming is the whole point; a constructor that discards it discards the acceptance test.**

**The v0.1 simplification rule set — exactly these five:**

1. `Pow(x, 1)` → `x`
2. `Pow(x, 0)` → `1` — **only when `x` is proven non-zero.** See §4.4.1; `Pow(0,0)` is `undefined(not_in_domain)` and an undecided base is `undefined(sign_unknown)`.
3. `Pow(Pow(x, a), b)` → `Pow(x, a·b)`
4. `Pow(a, p) · Pow(a, q)` → `Pow(a, p+q)`
5. Exact root extraction — `Pow(4, 1/2)` → `2`

Rule 4 is what makes the acceptance test pass. Rule 5 produces the best transformation animation.

**Canonicalization is incomplete by design.** Nested radical denesting is a genuinely hard algorithm and is not attempted. Two structurally distinct expressions may be mathematically equal — that is acceptable. A wrong answer is not.

**Two budgets, both owned by `mqthy`.** They are distinct and must not share a constant:

- **Step budget** — values are unbounded, so evaluation can run arbitrarily long and nothing crashes to stop it. On exhaustion → `undefined(budget_exhausted)`.
- **Precision budget** — the tier-2 interval evaluator (§4.4.1) needs a bit-depth ceiling. On exhaustion → `undefined(sign_unknown)`.

Both live in `mqthy` with defaults chosen on mathematical grounds, **not** on how the UI feels — §2 forbids this module from knowing a UI exists. `core` may pass overrides in as parameters.

**State the precision budget as a bit count, never as a tolerance.** Start at 64 bits of working precision, double on each retry, give up past 4096. Any phrasing like "distinguishable at `double` resolution" becomes a `1e-15` comparison in somebody's code, and §1 bans floating point from evaluation outright. The interval endpoints are exact rationals; the budget bounds their size, and nothing anywhere compares against an epsilon.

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

**Events are emitted at the surface layer (§4.4.1 layer 1), never the canonical layer.** `subtract(3, 5)` lowers to `Add(3, Mul(-1, 5))`, but it must emit **one** `ABSORB` with `op: "subtract"` — not a multiply-by-negative-one followed by an add. Otherwise one thing the programmer wrote becomes three beats on screen, and §9.4's "a beat is one event" stops meaning anything. The `op` field names what was written; lowering is an implementation detail of the value layer, and the world must never see it. Rewrites that happen *inside* canonicalization surface as `SIMPLIFY`, which is a different animation with different intent.

**Every rewrite is visible. There is no silent category — but "rewrite" has a precise definition.**

**`SIMPLIFY` fires if and only if one of §6's five named rules fired.** The four things constructors also do — folding rational coefficients, collapsing identities, flattening, sorting — are **not** rewrites and emit no `SIMPLIFY`. `Mul(3, 4) → 12` produces an empty trace.

This is not hiding anything, and the reason is worth stating because it decides what `RewriteStep` contains:

> **A `SIMPLIFY` is needed only when the "before" state isn't already on screen.**

For arithmetic it always is. `3` and `4` are standing right there as characters, visibly moving together; the absorb animation *is* the story of `3 · 4 → 12`. Captioning it afterward tells the viewer what they just watched. For symbolic rewriting the intermediate forms are genuinely invisible — nothing on stage reveals that `√2·√2` passes through `2¹` — so those steps need their own beat.

**`ABSORB` carries the explanation instead.** Two display-only fields, neither ever asserted in tests:

- `caption` — the arithmetic in prose: `"3 · 4 = 12"`. Step-by-step explanation, no extra beat.
- `loweredForm` — optional muted subtitle showing the scaffolding: `"10 + (−1 · 4)"` for `subtract(10, 4)`. This is where the lowered `-1` lives, shown *during* the absorb rather than as its own beat — the same trade as choosing caption over stage.

The `synthesized` bit still **styles rather than suppresses.** Every canonical node carries it alongside its span (§7):

- **synthesized** — introduced by lowering; the programmer never wrote it. Rendered in a muted register wherever it appears, so a viewer can tell Mqthy's internal form from their own algebra.
- **written** — traces back to the source. Full-weight.

Add the bit in the same commit as spans; it has the same retrofit cost if you don't.

⚠️ **The alternative, if you ever want it.** Defining the rule set as "the five rules plus literal folding" is coherent, but every arithmetic expression roughly doubles its beat count and §8.2 and §9.4 both need rewriting. Recorded, not recommended.

**Known consequence:** captions get busier. `subtract` and `divide` carry a lowered form that folds, so their `SIMPLIFY` reads `10 + (−1 · 4) → 10 + (−4)` before the absorb resolves. That is accepted; §9.4's speed control (1×/2×/8×) exists for it.

**The evaluator walks the surface AST, not the lowered tree.** This is the architectural rule that makes the two paragraphs above consistent, and it must be settled before the AST exists.

Lowering (§4.4.1 layer 2) is **not** a wholesale pass that runs before evaluation. The evaluator visits the surface node — `Subtract(10, 4)` — and to compute its value hands that node to the canonical constructors, which return `(canonicalNode, trace)` per §6. So:

- `ABSORB.op` names the **surface** function, because the surface node is still there to name it. `subtract` stays `subtract`.
- The `-1` introduced by lowering appears **inside a `SIMPLIFY` caption**, muted, never as a character on stage. That is exactly the job the `synthesized` bit was invented for.
- Every rewrite is still visible. Nothing is silent. The only thing that changed is *where* scaffolding is shown — in the caption rather than as a figure.

`subtract(10, 4)` therefore plays: `BEGIN(subtract)` · spawn `10` · spawn `4` · `SIMPLIFY` (muted, caption `10 + (−1 · 4) → 10 + (−4)`) · `ABSORB(op: "subtract")` · `END`.

⚠️ **The alternative branch, if you ever want it.** Walking the genuinely lowered tree is coherent too — the `-1` would spawn as a real character and be absorbed. But then `ABSORB.op` has nothing to hold and should be deleted from §8.1, tests 26 and 7 need rewriting, and — decisively — `root(value=2, index=2)` lowers through `1/n`, so a reciprocal character walks on stage *before* `√2` exists and §12's headline demo picks up junk beats ahead of its best moment. Recorded, not recommended.

**Absorb must not spoil the answer.** `ABSORB.display` is the **un-simplified combination** — the first rewrite step's `displayBefore` — not the final value. Two operands become one character showing `√2 · √2`; *then* the `SIMPLIFY` steps morph it. If the trace is empty (no rule fired) `display` is simply the value.

So test 5's acceptance sequence is fixed and ordered:

```
spawn √2 · spawn √2 · ABSORB(display "√2 · √2") · SIMPLIFY(→ 2¹) · SIMPLIFY(→ 2) · BIND
```

An `ABSORB` carrying `"2"` up front would announce the result before its derivation plays, which inverts the entire point of §12.

### 8.1 Event kinds

| Event | Fields | Meaning |
|---|---|---|
| `BEGIN` | `id, parentId, nodeKind, span` | entering a subexpression |
| `END` | `id` | leaving it |
| `SPAWN` | `id, valueId, display, type, span` | a literal enters the world |
| `ABSORB` | `id, operandIds[], resultId, op, display, type, caption, loweredForm, span` | operands consumed, result emerges |
| `SIMPLIFY` | `id, valueId, resultId, ruleId, caption, displayBefore, displayAfter, type, span` | rewrite in place |
| `BIND` | `id, valueId, name, declaredType, computedType, span` | value becomes a named citizen |
| `UNDEFINED` | `id, valueId, reason, span` | value became undefined |

**`type` always describes what is currently displayed, never the eventual answer.** Since `ABSORB.display` is the un-simplified form (§8), its `type` must match that form — `√2 · √2` is labelled `real`, not `natural`. The final type arrives on the last `SIMPLIFY` of the chain, which is why `SIMPLIFY` carries a `type` too. Otherwise the character is lettered `√2 · √2` and labelled with the answer's type, spoiling the derivation in the one field §3 makes most meaningful.

**`BEGIN.nodeKind` uses the surface vocabulary**, matching `ABSORB.op`. Write `"subtract"`, `"multiply"`, `"root"` — never the canonical `"Add"`, `"Mul"`, `"Pow"`. The world must learn one vocabulary, not two. (§8.2's sample predates this rule and shows canonical names; the surface names are correct.)

**A rewrite chain is one character morphing, not a relay of new characters.** Canonicalize-on-construction means intermediate forms are never constructed — in `[rule 4: √2·√2 → 2¹, rule 1: 2¹ → 2]`, the node `Pow(2,1)` has no existence, no type, no id. So an event chain cannot reference it.

Therefore, across a whole chain: `valueId` is the value that **entered**, `resultId` is the **final** canonical value, and both are identical on every step. Intermediate forms live only in `displayBefore`/`displayAfter`, which are **strings**, not values. The world instantiates one character and re-letters it as the steps play.

**`ruleId` and `caption` are two fields, deliberately.** `ruleId` is a stable identifier (`"pow_same_base"`) that golden tests assert on. `caption` is prose for the screen — `"√2 · √2 → 2¹  (same base, add exponents)"` — free to be reworded without breaking a single test. Never assert on `caption`.

### 8.2 Sample trace

For `val f = add(1, multiply(3, 4));`

```json
[
  {"kind":"BEGIN","id":1,"parentId":null,"nodeKind":"declaration","span":[1,0,30]},
  {"kind":"BEGIN","id":2,"parentId":1,"nodeKind":"add","span":[1,10,19]},
  {"kind":"SPAWN","id":3,"parentId":2,"valueId":"v1","display":"1","type":"natural","span":[1,14,1]},
  {"kind":"BEGIN","id":4,"parentId":2,"nodeKind":"multiply","span":[1,17,14]},
  {"kind":"SPAWN","id":5,"parentId":4,"valueId":"v2","display":"3","type":"natural","span":[1,26,1]},
  {"kind":"SPAWN","id":6,"parentId":4,"valueId":"v3","display":"4","type":"natural","span":[1,29,1]},
  {"kind":"ABSORB","id":7,"parentId":4,"operandIds":["v2","v3"],"resultId":"v4",
   "op":"multiply","display":"12","type":"natural","caption":"3 · 4 = 12","span":[1,17,14]},
  {"kind":"END","id":4},
  {"kind":"ABSORB","id":8,"parentId":2,"operandIds":["v1","v4"],"resultId":"v5",
   "op":"add","display":"13","type":"natural","caption":"1 + 12 = 13","span":[1,10,19]},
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

Display is separate from canonical form. **Display must be the full inverse of §4.4.1's lowering table**, not a handful of special cases — otherwise test 25 asserts `√2 - 1` while the renderer produces `√2 + (-1 · 1)`.

Raising rules, applied before rendering:

| Canonical | Displayed |
|---|---|
| `Add(a, Mul(-1, b))` | `a - b` |
| `Mul(-1, a)` | `-a` |
| `Mul(a, Pow(b, -1))` | `a / b` |
| `Pow(x, -1)` | `1 / x` |
| `Pow(x, 1/n)` | `ⁿ√x` (bare `√` when `n = 2`) |
| `Pow(x, -p/q)` | `1 / (q-th root of xᵖ)` |
| `Pow(x, 2)` | `x²` |
| `Rational(3, 4)` | `3/4` |
| `undefined(reason)` | `undefined` + reason in bubble |

Raising is a rendering pass over the canonical tree and must never mutate it. Precedence and parentheses are decided here too — the canonical tree has no notion of either.

Decimal expansion needs a digit budget and an ellipsis for reals. **Rationals are the exception**: every rational's expansion is eventually periodic with a computable period, so render it losslessly with an overline — `1/3` → `0.‾3`, `1/7` → `0.‾142857`, `1/6` → `0.1‾6`.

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

- **`==` and all comparisons.** *Not* because they are undecidable — v0.1's fragment is algebraic numbers, where algorithms exist. (Richardson's theorem only bites once π, e and the transcendental functions arrive, which are also deferred.) They are cut because doing it properly means certified zero-testing, and the honest shape is §4.4.1's tier stack: structural equality on canonical forms, numeric interval fallback, and a third answer — *unknown* — when the budget runs out. Almost no language can express that third state. It deserves to land in v0.2 as a designed feature, not now as a hack.
- **`complex`.** v0.2. It is the obvious next type and it will be tempting now. `not_representable_yet` reserves its seat.
- **Assignment / rebinding.** v0.2, with a "becoming" animation — a character transforming into another. That is a headline feature, not a leftover.
- **π, e, trig, logarithms.**
- **User-defined functions, control flow, collections, strings, I/O, comments.**
- **Karatsuba multiplication.**
- **Nested radical denesting.** §6's rule set is five rules and stays five. But record the cheap case here so it isn't lost — **quadratic denesting** has a closed form. For `√(a + b√c)` with rational `a, b, c`, let `d = a² − b²c`. If `d ≥ 0` **and** `d` is the square of a rational, then `√(a + b√c) = √x + √y` where `x = (a+√d)/2` and `y = (a−√d)/2`; otherwise it does not denest into that shape. This is roughly fifteen lines, it fires on the most common `sign_unknown` case in practice, and a nested radical unfolding on screen is a strong `SIMPLIFY` animation. A good v0.2 rule 6 — not a v0.1 one. Full generality (Landau's algorithm, Galois-theoretic) is far out of scope, and note that denesting is a *prettiness* feature: the machinery that actually decides zero is minimal polynomials, not this.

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
| 23 | `val w = pow(0, 0);` | `undefined(not_in_domain)` |
| 24 | `val x = pow(0, -2);` | `undefined(division_by_zero)` — not `not_in_domain` |
| 25 | `val y = abs(subtract(root(value=2,index=2), 1));` | `real`, `√2 - 1` — sign proven numerically, tree returned untouched |
| 26 | `val z = subtract(10, 4);` | `natural`, `6` — and emits **one** `ABSORB` with `op: "subtract"` |
| 27 | `val aa = abs(root(value=3+2*root(value=2,index=2), index=2) - (1+root(value=2,index=2)));` | `undefined(sign_unknown)` — value is exactly `0`, but §6 doesn't denest |
| 28 | `val ab = divide(1, root(value=3+2*root(value=2,index=2), index=2) - (1+root(value=2,index=2)));` | `undefined(sign_unknown)` — **not** a reciprocal of zero. Mirrors 27 for the negative-exponent guard |
| 29 | `val ac = pow(2, root(value=2, index=2));` | `undefined(non_rational_exponent)` — `2^√2` is transcendental |
| 30 | `val ad = root(value=-8, index=3);` | `integer`, `-2` — odd index, real value exists |
| 31 | test 5's event stream | **filtering out `BEGIN`/`END`**, exact order: `SPAWN`, `SPAWN`, `ABSORB(display "√2 · √2", type real)`, `SIMPLIFY(pow_same_base)`, `SIMPLIFY(pow_one, type natural)`, `BIND`. Assert on `ruleId`, never `caption` |
| 32 | test 26's event stream | exactly one `ABSORB`, `op: "subtract"`, `loweredForm: "10 + (−1 · 4)"`, and **zero** `SIMPLIFY` events — folding is not a rewrite |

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