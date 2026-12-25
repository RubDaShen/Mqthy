# Mqthy

Mqthy is a small mathematical programming language with a 2D world where the numbers themselves act out the program. The name means “math-y,” or “little math.” The `q` is there for the way it looks.

It’s a personal project with no release schedule. Its programs live in `.mqthy` files.

## The four lines

The editor opens with [the first line](assets/acceptance.mqthy). Add the other three and press **Run**.

```mqthy
val a: natural = 3;
val b: integer = -4;
val c: rational = 0.5;
val e = multiply(root(value=2, index=2), root(value=2, index=2));
```

Now imagine replacing the last line with `val e = 2;`. Every name would hold exactly the same value, with exactly the same type. What would you miss?

You’d miss the moment when the two square roots meet.

Each root arrives separately. They come together as **√2 · √2**. For one beat the figure reads **2¹**. Each square root is a power of 2, and their exponents add up to one. The figure turns again and comes down as **2**. Only then does it take the name **e** and hop over to join **a**, **b** and **c**.

The evaluator can return `2` directly. If it kept only the answer, that little **2¹** would disappear. So it keeps a record of the steps as well. In the words of the [design document](README.md#6-evaluation), **“The becoming is the whole point.”**

## What a number is

The first three lines walk up a familiar ladder, `natural ⊂ integer ⊂ rational ⊂ real`. The fourth starts with two real square roots and works its way back down to a natural number. There’s no annotation on `e`. The mathematics tells us where it belongs.

The digits in `0.5` give the fraction `5/10`, which reduces to `1/2`. Mqthy keeps √2 as a power with base `2` and exponent `1/2`. Multiplying the two roots means adding `1/2 + 1/2` exactly. No one ever has to decide how many digits of `1.41421356…` would be enough.

Every number in Mqthy has that kind of structure. It’s a symbolic expression tree built from exact fractions, sums, products and rational powers. The way a number looks on screen can change without changing what the next calculation receives.

That distinction matters even when a number gets a name. An early design considered turning a negative result positive when someone declared it `natural`. Then naming an intermediate result could quietly change the arithmetic. And what would the animation show at the moment the minus sign vanished?

```mqthy
val difference = subtract(3, 5);
val distance = abs(difference);
val rejected: natural = difference;
```

Here `difference` keeps its `-2`. The call to `abs` gives `distance` its `2`. The last line gives `rejected` the value `undefined(narrowing)`. An annotation asks whether a value fits. Taking an absolute value requires an explicit operation you can see in the source.

## What the world knows

Every figure is its glyph. It looks by leaning, travels by hopping and lands on a corner before rocking upright. You can tell where the ground is by watching the landing, even though nobody drew a floor.

When `abs(difference)` runs, a copy of `-2` steps forward. The original `difference` stays at the edge. You can see why the next line still gets a negative number.

The same idea gives mathematical failure a visible form. In `multiply(0, divide(1, 0))`, the division produces a ghost carrying the reason `division_by_zero`. The ghost absorbs the zero. The reason survives. A misspelled name is a different kind of problem. The editor can point straight at the text that needs fixing before playback begins.

Even the limits of the evaluator have names. **√(3 + 2√2) − (1 + √2)** equals zero. You can check it by expanding `(1 + √2)²`. Mqthy’s first set of rules leaves the two forms distinct. Asked to divide by that difference, it returns `undefined(sign_unknown)`. The evaluator has to prove the denominator is nonzero before it can divide.

## How the two halves stay together

The [language](mqthy/src/main/kotlin/com/rubdashen/mqthy/Evaluator.kt) works out the values and records what happened, including which part of the source produced each step. It can do all of this without opening a window. The [world](core/src/main/kotlin/com/rubdashen/mqthy/world/Timeline.kt) plays that record on its own clock.

That’s why the order of operations matters twice. In `add(1, multiply(3, 4))` you can read the order right off the page. During playback the editor lights up just the multiplication as `3` and `4` become `12`. The `1` has been standing there waiting for them.

Try the four-line program again. After it finishes, press **Left** four times. Then press **Right** once per beat.

| Beat | What to watch for |
| --- | --- |
| 14 | The two roots meet. One figure reads `√2 · √2`. |
| 15 | That figure turns to show `2¹`. |
| 16 | It becomes `2`. Its computed type is now `natural`. |
| 17 | It takes the name `e`. |

## Where the ideas live

The [design document](README.md#mqthy) begins below the libGDX setup notes. [The thesis](README.md#1-the-thesis), [the decision about absolute value](README.md#46-abs-instead-of-narrowing-casts) and [the four-line test](README.md#12-acceptance-test-for-v01) explain the choices behind Mqthy.

[An early sketch](ideas-for-the-future/the-file.txt) explores ideas beyond this first version, including π, imaginary numbers and different dimensions. One of its smallest details captures the whole approach. For one third, the sketch gives the repeating 3 a “hat.” That tiny bar says something even a screen full of threes can only suggest. The threes go on forever.
