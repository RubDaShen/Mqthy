# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## What this is

Mqthy is a small mathematical programming language paired with a libGDX desktop app. Every value is an exact symbolic expression tree over rationals, never a `Float` or `Double`. In the app, running a program plays back as animated characters. Source files use the `.mqthy` extension.

`README.md` is the design spec, from the `# Mqthy` heading down. Everything above that heading is gdx-liftoff boilerplate. The code cites the spec by section (`§6`, `§8.1`). The owner revises the spec between sessions, so re-read the section that governs a change before making it.

## Commands

Run from the repo root: `./gradlew` in Git Bash, `./gradlew.bat` in PowerShell. `gradle.properties` turns the Gradle daemon off and sets logging to `quiet`. Every call therefore starts a fresh JVM, which takes about 10 to 30 seconds even for one test, and prints little besides test results.

```sh
./gradlew :mqthy:test :core:test      # both suites, headless
./gradlew :mqthy:check                # language tests plus verifyNoLibGdx
./gradlew :mqthy:test --tests "com.rubdashen.mqthy.GoldenTest"                                       # one class
./gradlew :core:test --tests "com.rubdashen.mqthy.world.TimelineTest.half a second moves on one beat"  # one method, by its full backtick name
./gradlew lwjgl3:run                  # the app; working directory is assets/
./gradlew lwjgl3:jar                  # runnable jar at lwjgl3/build/libs/mqthy-1.0.0.jar
```

- Don't run a bare `./gradlew test` or `build`. Both also compile and test `:android`, which is slow and needs the Android SDK.
- Test tasks never go UP-TO-DATE. They print one line per test, then a summary like `N tests: … passed, … failed`. Filter out the `PASSED` lines to see only failures.
- No linter or formatter is configured. `.editorconfig` sets 4-space indents for Kotlin and LF line endings.

## Architecture

The modules that matter:

- `mqthy`: the language
- `core`: the world and the editor
- `lwjgl3`: the desktop launcher

`android` is kept for a long-term goal and is otherwise untouched. `ios/` is no longer in `settings.gradle`, and README §2 says to delete it, so don't edit it. `core/bin/` and `lwjgl3/bin/` are stale IDE output that still contains copies of deleted sources. The real code is under `*/src/`.

### The one-way rule

Dependencies go `core → mqthy` and never the other way. `:mqthy` must never have libGDX on its classpath. The `verifyNoLibGdx` task in `mqthy/build.gradle` enforces this, so the language stays headless and its tests stay fast. Put world and animation code in `core`. The budgets in `Limits` belong to `mqthy`, with defaults chosen on mathematical grounds; `core` may only pass overrides.

### Language: `mqthy/src/main/kotlin/com/rubdashen/mqthy/`

The entry point is `evaluate(source)` in `Evaluator.kt`. It runs these stages in order:

1. `Lexer`
2. Pratt `Parser`, which turns operators into the eight surface calls and `-x` into `negate`
3. the surface AST in `Ast.kt`, with a `Span` on every node
4. `TypeChecker.check`, which finds name errors
5. `Evaluator`
6. the result, `Evaluation(events, names)`

README §5 sets the error rule: a problem with the text throws `MqthyCompileError`, while a mathematical failure is a value (`Undefined` with a reason). Evaluation never throws for a mathematical failure.

- **Surface and canonical layers.** The evaluator walks the *surface* AST and hands each call to `Algebra.apply`. That method lowers the call to the three canonical node kinds (`Add`, `Mul`, `Pow`) over `Rational`. It returns an `Outcome` with four parts:
  - the canonical value
  - the rewrite trace
  - the un-simplified `combination`
  - the `loweredForm`

  Events come from the surface layer, so `ABSORB.op` is `subtract` and never Add or Mul (§8).
- **Canonical form on construction.** `Algebra` is the only code that builds `Real` trees. A `SIMPLIFY` event fires only for the five rules of `Rule` in `Rewrite.kt`. Folding, flattening and sorting are not rewrites and emit nothing. `abs` never becomes a node; it is evaluated immediately.
- **Extra canonical steps.** The KDoc on `Algebra` describes three steps that README §6 does not list:
  - a rational times a sum is that sum, scaled
  - inside a product, a sum is held as its primitive part
  - a power spreads over a product where that is valid

  Each was added to fix a `SoundnessTest` failure, so don't remove them. Before changing canonicalisation, temporarily raise `ROUNDS` and vary `SEED` in `SoundnessTest`, then restore both. 60,000 rounds take about 15 seconds.
- **Sign.** `SignOracle` in `Sign.kt` first tries the tree's structure. Then it evaluates exact rational intervals, doubling the bits each time from 64 up to 4096. If the sign is still unknown, the result is `undefined(sign_unknown)`. No code compares against an epsilon.
- **Number tower.** The chain is `Natural` → `Integer` → `Rational` → `Real` (`Value.kt`):
  - `Natural` is a sealed interface, and `BigNatural` is the only file that knows `BigInteger` is underneath.
  - `Integer` stores sign and magnitude. It **shadows `java.lang.Integer`** in this package.
  - `Rational` is always kept reduced.
- **Display** is a separate pass over the canonical tree (`Notation.kt`, §9.6). It never changes the tree.
- **Syntax colours.** `highlight(source)` colours editor text using `Lexer.scan`, the lenient twin of `tokenize`. Don't write a second tokenizer in `core`.
- **Inspecting a program.** There is no CLI. From a test, `evaluate(src).events.toJson()` prints the event stream in the shape of §8.2. `Workbench`, in the test sources, runs a single expression straight through `Algebra`.

### World and editor: `core/src/main/kotlin/com/rubdashen/mqthy/`

Logic files import no libGDX and are unit-tested without a window. Drawing happens only in `MqthyScreen`, `EditorPanel`, `StageRenderer`, `Sprites` and `Fonts`.

- **`world/Run`** is one press of Run. It calls `evaluate` and holds either the `MqthyCompileError` or a `Timeline`. `again()` implements the re-run rule of §9.4. `worldAfter(n)` rebuilds the world from the beats, via `WorldState.after`, instead of updating it in place. That is why stepping back and scrubbing cost nothing.
- **`Timeline`** is the beat clock: 0.5 seconds per beat, at speeds 1, 2 and 8. Every event except `BEGIN` and `END` is a beat. Position `k` means exactly `k` beats have played.
- **`Choreographer.scene(run, staging, ambient)`** computes every `Pose` from scratch each frame, from the timeline position and an ambient clock. Beat `i` is drawn between `worldAfter(i)` and `worldAfter(i+1)`. **Nothing carries over from one frame to the next.** Don't add timers or per-frame state, because that would break pause, step, scrub and repeatable frame capture. `StageRenderer` only reads the poses.
- **How a figure carries itself** follows the owner's reference: the letter `e` in Alan Becker's *Animation vs. Math*. A figure is its glyph and nothing else. It has no limbs, and no floor is drawn under it.
  - It moves by hopping and stays rigid. A hop never squashes it; squash is only for breathing and for the crouch of a rewrite.
  - A hop that goes somewhere tips it back, leading edge up. That is `Pose.turn`, which is positive anticlockwise, so positive when going right. A short hop, or one the figure is only shoved into, stays upright.
  - It looks at something by bending its top that way. That is `Pose.lean`, drawn by `Face.drawLeaning`.
  - The angles and distances were measured from the owner's reference frames. They are the constants at the end of `Choreography.kt`. `Build.BODY` is the one number that sets how big figures are.
- **`Session`** holds the app's state without needing a window:
  - the `TextBuffer`
  - the current `Run`
  - the zoom
  - whether keys go to the editor (*editing*) or to playback (*watching*)

  Only Run evaluates anything: the button, F5 or Ctrl+Enter. `TextBuffer` and `editor/Wrapping` are the pure text model. `MqthyScreen` does layout and drawing, and converts mouse positions into `Session` calls. The editor opens with the text of `assets/acceptance.mqthy`.
- **`Layout.kt`** gives every interface size in the pixels of the owner's mock-up, multiplied by one scale factor (`unit`). `LayoutTest` pins the mock-up's numbers, so check interface changes against it.
- **Sprites** are cut from fixed regions (`Atlas`) of `assets/textures/mqthy-sprites.png`. They are shrunk on the CPU by `Raster`, which averages areas weighted by alpha, and drawn 1:1. GPU mipmaps would bleed across the 3 px gaps between sprites. All text uses `assets/fonts/fira-code.ttf`; the DejaVu font files are unused.

### Seeing the app without anyone at the window

`Script.kt` drives the screen from a file of steps on a fixed, repeatable clock. Each `shot` step saves `name.png` and `name.txt`; the text file holds the output of `MqthyScreen.describe()`.

```sh
./gradlew lwjgl3:jar
java -Dmqthy.hidden=1 -Dmqthy.script=C:/path/steps.txt -Dmqthy.shots=C:/path/out -jar lwjgl3/build/libs/mqthy-1.0.0.jar
```

- The KDoc in `Script.kt` lists every step.
- `-Dmqthy.hidden` keeps the window off the screen, so it cannot take the keyboard from whoever is working. Leave it out to watch the script play.
- Run it from a directory that has no `acceptance.mqthy` of its own. libGDX looks for the opening program in the working directory before it looks in the jar.
- Nothing plays until a `press F5` step.
- To judge motion, take twelve or more shots per beat (`advance 0.041667` between them) and tile them into a contact sheet with ffmpeg.
- A script uses its own clipboard and leaves the saved zoom setting alone.
- Read the PNGs afterwards. A blank frame means the run failed.
- Never test input with a tool that types into whichever window has focus, such as SendKeys. That window may be the owner's editor.

## Working in this repo

- Write KDoc that explains *why* and cites README sections, as the existing code does. Kotlin only (README §2), targeting JVM 11.
- Avoid backslash escapes in Kotlin string and char literals. Build special characters from code points instead, such as `Char(10)` or `Char(92)`, and `Char(0x00F1)` for test probes. Tool parameters in this environment decode backslash sequences, which has corrupted files before.
- Tests assert on stable ids such as `Rule.id` and `UndefinedReason`, never on captions or other prose. `GoldenTest` covers README §13, and comments mark where its rows 31 and 32 intentionally differ from the README's table.
- The code is ahead of the README where the owner settled things in conversation:
  - `UndefinedReason.TYPE_UNKNOWN`
  - `Event.Spawn.name`, set when a name is referenced
  - how `UNDEFINED` events and absorbs into an undefined operand ("ghosts") are emitted, documented in `Event.kt`
  - figures without limbs, and a world with no floor line; §9.3 still says "a glyph with limbs"

  Don't change these to match the README. When code and README disagree anywhere else, ask the owner.
- README §11 lists what v0.1 leaves out. Don't add any of it unasked: comparisons and `==`, complex numbers, rebinding, π/e/trig/logs, user-defined functions, control flow, strings, comments, and denesting radicals.
- How the world looks (staging, figures, animation style) and how the interface is laid out are the owner's decisions. Follow their mock-ups and sprite coordinates exactly, keep visual changes minimal, and say where you deviated.
