package com.rubdashen.mqthy.world

import com.rubdashen.mqthy.evaluate
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §9.1 — what each figure is lettered with, and where it stands. */
class StagingTest {

    private val cell = 28f
    private val captionCell = 9f
    private val staging = Staging(width = 1280f, height = 330f, cell = cell, captionCell = captionCell)

    /** The world once [beats] beats of [source] have happened; all of them, by default. */
    private fun world(source: String, beats: Int = Int.MAX_VALUE): WorldState {
        val all = Timeline(evaluate(source).events).beats
        return WorldState.after(all, minOf(beats, all.size) - 1)
    }

    private fun spots(world: WorldState, figures: List<Figure>, staging: Staging = this.staging): List<Spot> {
        val arrangement = staging.arrange(world)
        return figures.map { checkNotNull(arrangement[it.id]) { "$it has no place on the stage" } }
    }

    private fun bodyWidth(figure: Figure, spot: Spot): Float =
        (maxOf(lettering(figure).label.length, 2) * cell + Build.ELBOW_ROOM) * spot.scale

    // --------------------------------------------------------------- lettering

    @Test
    fun `a value wears what it is, with its type underneath`() {
        val arena = world("val f = add(1, multiply(3, 4));", beats = 3).arena
        assertEquals(listOf("1 (natural)", "3 (natural)", "4 (natural)"), arena.map { lettering(it).toString() })

        val radical = world("val d = root(value=2, index=2);", beats = 3).arena.single()
        assertEquals("√2 (real)", lettering(radical).toString())
    }

    @Test
    fun `a citizen wears its name, with its value and type underneath`() {
        val citizens = world("val a = 3;\nval c: rational = 0.5;\nval m: integer = 3;").citizens
        assertEquals(
            listOf("a (3 : natural)", "c (1/2 : rational)", "m (3 : integer (a natural))"),
            citizens.map { lettering(it).toString() },
        )
    }

    @Test
    fun `a copy says whose copy it is`() {
        val copy = world("val a = 3;\nval b = add(a, 1);", beats = 3).arena.single()
        assertEquals("3 (natural · copy of a)", lettering(copy).toString())
    }

    @Test
    fun `a ghost says why it is one`() {
        val program = "val i = divide(1, 0);\nval k: natural = subtract(3, 5);\nval j = add(i, 1);"
        assertEquals("undefined (division_by_zero)", lettering(world(program, beats = 4).arena.single()).toString())
        assertEquals(
            listOf(
                "i (undefined · division_by_zero)",
                "k (undefined · narrowing)",
                "j (undefined · division_by_zero)",
            ),
            world(program).citizens.map { lettering(it).toString() },
        )
        // A copy of a ghost is a ghost that knows where it came from.
        val copy = world(program, beats = 11).arena.single()
        assertEquals("undefined (division_by_zero · copy of i)", lettering(copy).toString())
    }

    @Test
    fun `what will not fit is cut short, and says so`() {
        val big = world("val big = pow(2, 400);")
        val unnamed = lettering(world("val big = pow(2, 400);", beats = 3).arena.single())
        assertEquals(LABEL_CELLS, unnamed.label.length)
        assertTrue(unnamed.label.endsWith(ELLIPSIS))
        assertTrue(unnamed.label.startsWith("25822498780869085896559"))

        // Under a name, more of the value fits — and the type is never what gets cut.
        val named = lettering(big.citizens.single())
        assertEquals("big", named.label)
        assertTrue(named.caption.endsWith("$ELLIPSIS : natural"))
        assertEquals(VALUE_CELLS + " : natural".length, named.caption.length)

        assertEquals("abc", cut("abc", 3))
        assertEquals("ab$ELLIPSIS", cut("abcd", 3))
        assertEquals("", cut("abcd", 0))
        assertEquals("", cut("abcd", -2))
    }

    // ----------------------------------------------------------------- floors

    @Test
    fun `there are two floors, and the arena's is the higher`() {
        assertEquals(32f, staging.edgeFloor)
        assertEquals(132f, staging.arenaFloor)

        // Tall or short, a citizen and its little hops fit under the arena's captions...
        for (height in listOf(260f, 330f, 500f, 900f)) {
            val stage = Staging(1280f, height, cell, captionCell)
            val head = stage.edgeFloor + Staging.EDGE_SCALE * (Build.LEG + Build.BODY)
            assertTrue(stage.arenaFloor - Build.CAPTION_DROP >= head + Staging.HEADROOM, "at height $height")
            // ...and there is a figure and a half of sky left above the arena to fall through.
            assertTrue(height - stage.arenaFloor >= 1.5f * (Build.LEG + Build.BODY), "at height $height")
        }
        assertEquals(360f, Staging(1280f, 900f, cell, captionCell).arenaFloor)
    }

    // ---------------------------------------------------------------- the arena

    @Test
    fun `unnamed values stand in a row in the middle of the arena, in the order they came`() {
        val world = world("val f = add(1, multiply(3, 4));", beats = 3)
        val spots = spots(world, world.arena)

        assertEquals(listOf(536f, 640f, 744f), spots.map { it.x })
        assertTrue(spots.all { it.y == staging.arenaFloor && it.scale == 1f && it.captioned })
        // Centred: as far from the left wall as from the right.
        assertEquals(1280f, spots.first().x + spots.last().x, 1e-3f)
    }

    @Test
    fun `one figure alone stands in the very middle`() {
        val world = world("val f = add(1, multiply(3, 4));", beats = 1)
        assertEquals(Spot(640f, 132f, 1f, true), spots(world, world.arena).single())
        assertNull(staging.arrange(world)["nobody"])
        assertEquals(1, staging.arrange(world).size)
    }

    @Test
    fun `a wider value takes a wider place, and nobody stands on anybody`() {
        val world = world("val e = multiply(root(value=2,index=2), add(100000, root(value=2,index=2)));", beats = 7)
        assertEquals(listOf("√2", "100000", "√2"), world.arena.map { it.display })
        val spots = spots(world, world.arena)

        spots.zipWithNext().forEachIndexed { index, (left, right) ->
            val needed = (bodyWidth(world.arena[index], left) + bodyWidth(world.arena[index + 1], right)) / 2f
            assertTrue(right.x - left.x >= needed - 1e-3f, "figures $index and ${index + 1} overlap")
        }
        // The six-digit one is given more room than the two either side of it.
        assertTrue(spots[2].x - spots[1].x > 100f)
    }

    // ----------------------------------------------------------------- the edge

    @Test
    fun `named values rest on the edge, smaller, and the arena is left to the action`() {
        val world = world("val a = 3;\nval b = -4;\nval c = 0.5;\nval e = add(a, 1);", beats = 8)
        assertEquals(listOf("a", "b", "c"), world.citizens.map { it.name })
        assertEquals(listOf("3"), world.arena.map { it.display })

        val citizens = spots(world, world.citizens)
        assertTrue(citizens.all { it.y == staging.edgeFloor && it.scale == Staging.EDGE_SCALE && it.captioned })
        assertTrue(citizens.zipWithNext().all { (left, right) -> left.x < right.x })
        // The row is centred: as much stage to the left of it as to the right. Each takes
        // the room of its caption here, which is wider than its body.
        val widths = world.citizens.map { lettering(it).caption.length * captionCell + Build.CAPTION_ROOM }
        assertEquals(listOf(127f, 136f, 154f), widths)
        val left = citizens.first().x - widths.first() / 2f
        val right = citizens.last().x + widths.last() / 2f
        assertEquals(left, 1280f - right, 1e-3f)
        assertEquals(widths.sum(), right - left, 1e-3f)

        val arena = spots(world, world.arena).single()
        assertEquals(staging.arenaFloor, arena.y)
        assertEquals(1f, arena.scale)
    }

    @Test
    fun `a crowded edge loses its captions first, then everyone shrinks`() {
        val few = world((1..8).joinToString("\n") { "val x$it = $it;" })
        assertTrue(spots(few, few.citizens).all { it.captioned && it.scale == Staging.EDGE_SCALE })

        // Twelve will not fit with their captions, but do without.
        val more = world((1..12).joinToString("\n") { "val x$it = $it;" })
        val without = spots(more, more.citizens)
        assertTrue(without.none { it.captioned })
        assertTrue(without.all { it.scale == Staging.EDGE_SCALE })
        assertEquals(0, staging.arrange(more).edgeLeftOut)
        assertInside(more.citizens, without)

        // Twenty have to shrink as well — all by the same amount, and nobody left out yet.
        val many = world((1..20).joinToString("\n") { "val x$it = $it;" })
        val shrunk = spots(many, many.citizens)
        assertEquals(1, shrunk.map { it.scale }.distinct().size)
        assertTrue(shrunk.first().scale < Staging.EDGE_SCALE && shrunk.first().scale >= Staging.EDGE_LEAST)
        assertEquals(0, staging.arrange(many).edgeLeftOut)
        assertInside(many.citizens, shrunk)
    }

    @Test
    fun `when even that is not enough, the earliest are left out`() {
        val crowd = world((1..60).joinToString("\n") { "val x$it = $it;" })
        val arrangement = staging.arrange(crowd)

        assertTrue(arrangement.edgeLeftOut > 0)
        assertEquals(60 - arrangement.edgeLeftOut, arrangement.size)
        // It is the first ones that go, and the last ones that stay.
        val (gone, kept) = crowd.citizens.partition { arrangement[it.id] == null }
        assertEquals(crowd.citizens.take(arrangement.edgeLeftOut), gone)
        assertEquals("x60", kept.last().name)
        val spots = kept.map { arrangement[it.id]!! }
        assertTrue(spots.all { it.scale == Staging.EDGE_LEAST && !it.captioned })
        assertInside(kept, spots)
    }

    @Test
    fun `a crowded arena gives ground the same way`() {
        // Fifteen operands waiting on one another.
        val nested = "val deep = " + (1..14).joinToString("") { "add($it, " } + "15" + ")".repeat(14) + ";"
        val waiting = world(nested, beats = 15)
        assertEquals(15, waiting.arena.size)

        // On a very wide stage there is room for them all as they are.
        val wide = Staging(2000f, 330f, cell, captionCell).arrange(waiting)
        assertEquals(0, wide.arenaLeftOut)
        assertTrue(waiting.arena.all { wide[it.id]!!.captioned && wide[it.id]!!.scale == 1f })

        // On this one the captions go and they shrink...
        val spots = spots(waiting, waiting.arena)
        assertEquals(0, staging.arrange(waiting).arenaLeftOut)
        assertTrue(spots.none { it.captioned })
        assertEquals(1, spots.map { it.scale }.distinct().size)
        assertTrue(spots.first().scale < 1f && spots.first().scale > Staging.ARENA_LEAST)
        assertInside(waiting.arena, spots)

        // ...and on a narrow one they are as small as they get, and the earliest go.
        val squeezed = Staging(700f, 330f, cell, captionCell).arrange(waiting)
        assertEquals(3, squeezed.arenaLeftOut)
        assertEquals(Staging.ARENA_LEAST, squeezed[waiting.arena.last().id]!!.scale)
        assertNull(squeezed[waiting.arena.first().id])
        assertFalse(squeezed[waiting.arena.last().id]!!.captioned)
    }

    @Test
    fun `an empty world has nobody to place`() {
        val arrangement = staging.arrange(WorldState())
        assertEquals(0, arrangement.size)
        assertEquals(0, arrangement.arenaLeftOut)
        assertEquals(0, arrangement.edgeLeftOut)
    }

    /** Everyone's body is on the stage, clear of its sides, and clear of its neighbours. */
    private fun assertInside(figures: List<Figure>, spots: List<Spot>) {
        val first = spots.first().x - bodyWidth(figures.first(), spots.first()) / 2f
        val last = spots.last().x + bodyWidth(figures.last(), spots.last()) / 2f
        assertTrue(first >= Staging.MARGIN - 1e-2f, "the row starts at $first")
        assertTrue(last <= staging.width - Staging.MARGIN + 1e-2f, "the row ends at $last")
        spots.zipWithNext().forEachIndexed { index, (left, right) ->
            val needed = (bodyWidth(figures[index], left) + bodyWidth(figures[index + 1], right)) / 2f
            assertTrue(right.x - left.x >= needed - 1e-2f, "figures $index and ${index + 1} overlap")
        }
    }
}
