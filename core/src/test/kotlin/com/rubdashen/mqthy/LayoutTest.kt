package com.rubdashen.mqthy

import com.rubdashen.mqthy.world.ELLIPSIS
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/** Where everything on the screen is: the world, and the code panel over the left of it, at any size of window. */
class LayoutTest {

    private val file = "acceptance.mqthy"

    /**
     * A layout for a window of this size. The cells are those of the screen's typeface at
     * the three sizes the picture has it in — 32, 22 and 16 pixels wide — shrunk with the
     * window as the faces themselves are, and the page's with the zoom as well.
     */
    private fun layout(
        width: Float = Scale.DRAWN_WIDTH,
        height: Float = Scale.DRAWN_HEIGHT,
        lines: Int = 4,
        name: String = file,
        problem: String? = null,
        zoom: Float = 1f,
        open: Boolean = true,
    ): Layout {
        val scale = Scale(width, height)
        fun cell(drawn: Float, unit: Float = scale.unit) = maxOf(1f, kotlin.math.round(drawn * unit))
        return Layout(scale, zoom, open, lines, name, problem, cell(32f, scale.zoomed(zoom).unit), cell(22f), cell(16f))
    }

    private fun assertBox(x: Float, y: Float, width: Float, height: Float, box: Box) {
        assertEquals(listOf(x, y, width, height), listOf(box.x, box.y, box.width, box.height), "box $box")
    }

    /** Every edge of [box] is on a whole pixel. */
    private fun assertWhole(box: Box, what: String) {
        for (edge in listOf(box.x, box.y, box.width, box.height)) {
            assertEquals(kotlin.math.round(edge), edge, "$what: $box")
        }
    }

    private fun assertInside(inner: Box, outer: Box, what: String) {
        assertTrue(
            inner.x >= outer.x && inner.y >= outer.y && inner.right <= outer.right && inner.top <= outer.top,
            "$what: $inner is not inside $outer",
        )
    }

    // ------------------------------------------------------------------ the scale

    @Test
    fun `the picture is shown at the largest scale at which all of it fits`() {
        assertEquals(1f, Scale(1839f, 1157f).unit)
        assertEquals(2f, Scale(3678f, 2314f).unit)
        // A wider window than the picture is filled from top to bottom, and has room to spare at the sides.
        assertEquals(720f / 1157f, Scale(1280f, 720f).unit)
        assertEquals(1f, Scale(5000f, 1157f).unit)
        // A taller one is filled from side to side.
        assertEquals(0.5f, Scale(919.5f, 4000f).unit)
    }

    @Test
    fun `lengths come out in whole pixels, and never as nothing`() {
        val scale = Scale(1280f, 720f)
        assertEquals(71f, scale.of(114f))
        assertEquals(44f, scale.of(70f))
        assertEquals(2f, scale.of(4f))
        assertEquals(1f, scale.of(0.1f))

        // The three faces, at this window and at the picture's own size.
        assertEquals(listOf(33, 23, 16), listOf(scale.code, scale.name, scale.note))
        val drawn = Scale(1839f, 1157f)
        assertEquals(listOf(53, 36, 26), listOf(drawn.code, drawn.name, drawn.note))
    }

    @Test
    fun `a window with no size is still laid out`() {
        // A minimised window says it is nothing by nothing. Nothing of that is drawn, but nothing may fail either.
        val scale = Scale(0f, 0f)
        assertEquals(0.2f, scale.unit)
        assertTrue(scale.code >= 1 && scale.name >= 1 && scale.note >= 1)

        for (open in listOf(true, false)) {
            val nothing = Layout(scale, 1f, open, 1, file, "line 1: something", 1f, 1f, 1f)
            assertEquals(1, nothing.page.rows)
            assertTrue(nothing.page.columns >= 1)
            assertTrue(nothing.page.box.height >= 0f)
            assertTrue(nothing.panel.height >= 0f)
            assertTrue(nothing.world.width >= 0f)
            assertTrue(nothing.page.rule.height >= 0f)
        }
    }

    // ------------------------------------------------------------- as it was drawn

    @Test
    fun `at the size it was drawn at, everything is where the picture has it`() {
        val layout = layout()
        assertEquals(1f, layout.unit)

        // The panel: 18 in from the left, 21 down from the top, 22 up from the bottom, and 959 wide.
        assertBox(18f, 22f, 959f, 1114f, layout.panel)
        // The world is played beside it.
        assertBox(977f, 0f, 862f, 1157f, layout.world)

        // The bar, 114 tall across the top of the panel; its rounded ends 29 wide, and the
        // panel's bottom corners 29 tall.
        assertBox(18f, 1022f, 959f, 114f, layout.bar)
        assertEquals(29f, layout.corner)
        assertEquals(29f, layout.foot)

        // The holder: 26 in, 82 tall and in the middle of the bar, and 465 wide for this name.
        assertBox(44f, 1038f, 465f, 82f, layout.holder)
        assertBox(68f, 1057f, 44f, 44f, layout.icon)
        assertEquals(136f, layout.nameX)
        assertEquals(file, layout.name)
        assertEquals(18f, layout.cap)

        // The buttons, 73 across and in the middle of the bar: the one that closes the
        // panel 15 in from the end of it; 17 before that, Run; 62 before Run, plus; and 13
        // before plus, minus.
        assertBox(889f, 1042f, 73f, 73f, layout.close)
        assertBox(799f, 1042f, 73f, 73f, layout.run)
        assertBox(664f, 1042f, 73f, 73f, layout.plus)
        assertBox(578f, 1042f, 73f, 73f, layout.minus)
        // Between the holder and minus there is room to spare, as the picture has it.
        assertEquals(69f, layout.minus.x - layout.holder.right)

        // The page: all the rest of the panel.
        val page = layout.page
        assertBox(18f, 22f, 959f, 1000f, page.box)
        assertNull(layout.notice)
        assertEquals(70f, page.line)
        assertEquals(1, page.digits)
        assertEquals(36f, page.numbersLeft)
        // The rule stops 6 short of the bottom of the page, which is the panel's rounded bottom.
        assertBox(93f, 28f, 4f, 994f, page.rule)
        assertEquals(121f, page.textLeft)
        assertEquals(1017f, page.textTop)
        assertEquals(14, page.rows)
        assertEquals(26, page.columns)
        assertEquals(32f, page.cell)
    }

    @Test
    fun `the default window, 1280 by 720`() {
        val layout = layout(1280f, 720f)
        assertBox(11f, 14f, 597f, 693f, layout.panel)
        assertBox(608f, 0f, 672f, 720f, layout.world)
        assertBox(11f, 636f, 597f, 71f, layout.bar)
        assertEquals(51f, layout.holder.height)
        assertEquals(45f, layout.run.width)
        assertEquals(44f, layout.page.line)
        assertEquals(13, layout.page.rows)
        assertEquals(26, layout.page.columns)
    }

    // ----------------------------------------------------------- the panel, the world

    @Test
    fun `the panel is as wide as it was drawn, and a wider window gives the rest to the world`() {
        // In the picture's own shape, the panel and its margin are a little over half the window.
        val drawn = layout()
        assertEquals(977f, drawn.world.x)
        // Twice as wide a window, at the same height: the panel is where it was, and the world has all that is new.
        val wide = layout(3678f, 1157f)
        assertEquals(drawn.panel.toString(), wide.panel.toString())
        assertBox(977f, 0f, 2701f, 1157f, wide.world)
        // A taller window is filled from side to side: the panel is taller, and no wider.
        val tall = layout(1839f, 2000f)
        assertBox(18f, 22f, 959f, 1957f, tall.panel)
        assertEquals(drawn.world.x, tall.world.x)
    }

    @Test
    fun `with the panel open the world is beside it, and with it closed the world is the whole window`() {
        for ((width, height) in listOf(1839f to 1157f, 1280f to 720f, 720f to 600f, 1717f to 1081f)) {
            val open = layout(width, height, open = true)
            val closed = layout(width, height, open = false)
            val at = "$width by $height"
            assertTrue(open.open)
            assertFalse(closed.open)

            // Open: from the panel's right edge to the window's, top to bottom.
            assertBox(open.panel.right, 0f, width - open.panel.right, height, open.world)
            assertFalse(open.world.holds(open.panel.right - 1f, height / 2f), at)
            assertTrue(open.world.holds(open.panel.right, height / 2f), at)
            // Closed: everything.
            assertBox(0f, 0f, width, height, closed.world)

            // Nothing else is moved by it: the panel is where it would be, for when it comes back.
            assertEquals(open.panel.toString(), closed.panel.toString(), at)
            assertEquals(open.page.box.toString(), closed.page.box.toString(), at)
            assertEquals(open.mathy.toString(), closed.mathy.toString(), at)
            assertEquals(open.drawings, closed.drawings, at)
        }
    }

    @Test
    fun `the button of a closed panel is in the top corner of the window, and bigger than the bar's`() {
        val layout = layout(open = false)
        // 111 across, 32 in from the left and 28 down from the top.
        assertBox(32f, 1018f, 111f, 111f, layout.mathy)
        assertTrue(layout.mathy.width > layout.run.width)
        assertTrue(layout.mathy.holds(87f, 1073f))
        assertFalse(layout.mathy.holds(20f, 1073f))

        // At the size of the second picture, 1717 by 1081, it is where that picture has it.
        val second = layout(1717f, 1081f, open = false)
        assertBox(30f, 951f, 104f, 104f, second.mathy)
    }

    @Test
    fun `a box holds its bottom and left edges and not its top and right`() {
        val box = Box(10f, 20f, 30f, 40f)
        assertEquals(40f, box.right)
        assertEquals(60f, box.top)
        assertTrue(box.holds(10f, 20f))
        assertTrue(box.holds(39.9f, 59.9f))
        assertFalse(box.holds(40f, 30f))
        assertFalse(box.holds(20f, 60f))
        assertFalse(box.holds(9.9f, 30f))
        assertFalse(box.holds(20f, 19.9f))
        assertEquals("10,20 30x40", box.toString())
    }

    // --------------------------------------------------------------------- the bar

    @Test
    fun `the holder is as wide as the name it holds`() {
        val short = layout(name = "a.mqthy")
        val long = layout(name = "acceptance.mqthy")
        // One cell of the name's type, 22 wide, for each character more.
        assertEquals(9 * 22f, long.holder.width - short.holder.width)
        assertEquals("acceptance.mqthy", long.name)

        // Everything inside it stays where it was.
        assertEquals(short.holder.x, long.holder.x)
        assertEquals(short.icon.x, long.icon.x)
        assertEquals(short.nameX, long.nameX)

        // With no name at all, it holds the icon and nothing more.
        val bare = layout(name = "")
        assertEquals("", bare.name)
        assertInside(bare.icon, bare.holder, "the icon")
    }

    @Test
    fun `a name too long for the bar is cut short before the buttons`() {
        val name = "a-very-long-name-for-a-program-of-four-lines.mqthy"
        val layout = layout(name = name)
        assertTrue(layout.name.length < name.length)
        assertTrue(layout.name.endsWith(ELLIPSIS))
        assertEquals(name.take(layout.name.length - 1), layout.name.dropLast(1))

        // The holder stops short of the minus button, and one character more would not have.
        val gap = layout.minus.x - layout.holder.right
        assertTrue(gap >= 24f, "gap $gap")
        assertTrue(gap < 24f + 22f, "gap $gap")

        // The panel being as wide as it was drawn in any window, so is the room for the name.
        assertEquals(layout.name, layout(3678f, 1157f, name = name).name)
    }

    @Test
    fun `each button is drawn so that its face is where a click counts`() {
        for ((width, height) in listOf(1839f to 1157f, 1280f to 720f, 720f to 600f, 1920f to 1080f)) {
            val layout = layout(width, height)
            val buttons = listOf(
                Triple(layout.run, layout.runDrawing, Atlas.RUN to Atlas.RUN_FACE),
                Triple(layout.plus, layout.plusDrawing, Atlas.PLUS to Atlas.ROUND_FACE),
                Triple(layout.minus, layout.minusDrawing, Atlas.MINUS to Atlas.ROUND_FACE),
                Triple(layout.close, layout.closeDrawing, Atlas.CLOSE to Atlas.DISC_FACE),
                Triple(layout.mathy, layout.mathyDrawing, Atlas.MATHY to Atlas.DISC_FACE),
            )
            for ((face, drawing, regions) in buttons) {
                val (region, inside) = regions
                val each = drawing.width / region.width
                val at = "$width: $face in $drawing"

                // The drawing keeps its shape, and the face inside it is the box that is clicked, to within a pixel.
                assertTrue(abs(drawing.height - region.height * each) <= 1f, "$at: shape")
                assertTrue(abs(drawing.x + inside.x * each - face.x) <= 1f, "$at: left")
                assertTrue(abs(drawing.top - inside.y * each - face.top) <= 1f, "$at: top")
                assertTrue(abs(inside.width * each - face.width) <= 1f, "$at: size")
                assertEquals(face.width, face.height, at)
            }
            // The four in the bar are the same size, level with each other, and in the middle of the bar up and down.
            val inBar = listOf(layout.minus, layout.plus, layout.run, layout.close)
            assertEquals(1, inBar.map { it.width }.distinct().size)
            assertEquals(1, inBar.map { it.y }.distinct().size)
            val above = layout.bar.top - layout.run.top
            val below = layout.run.y - layout.bar.y
            assertTrue(abs(above - below) <= 1f, "$width: $above above, $below below")
        }
    }

    @Test
    fun `the buttons of the bar keep their distances at any scale`() {
        for (width in listOf(720f, 1280f, 1607f, 1839f, 1920f)) {
            val layout = layout(width, width * 0.63f)
            fun drawn(length: Float) = maxOf(1f, kotlin.math.round(length * layout.unit))
            // 13 between minus and plus, 62 before Run, 17 before the one that closes, and
            // 15 from that to the end of the bar: at whatever scale the picture is shown.
            assertEquals(drawn(13f), layout.plus.x - layout.minus.right, "$width")
            assertEquals(drawn(62f), layout.run.x - layout.plus.right, "$width")
            assertEquals(drawn(17f), layout.close.x - layout.run.right, "$width")
            assertEquals(drawn(15f), layout.bar.right - layout.close.right, "$width")
            // The zoom buttons stand well apart from the two that act at once.
            assertTrue(layout.run.x - layout.plus.right > 3 * (layout.plus.x - layout.minus.right), "$width")
        }
    }

    @Test
    fun `the drawings are wanted at the sizes the layout draws them at`() {
        val layout = layout()
        assertEquals(
            Sizes(
                icon = 44, run = 77, roundWidth = 78, roundHeight = 78, closeWidth = 78, closeHeight = 78,
                mathyWidth = 119, mathyHeight = 119, cap = 18, holder = 82, corner = 29, bar = 114, foot = 29,
            ),
            layout.drawings,
        )
        // Each is the size of the box it is drawn in.
        val sizes = layout.drawings
        fun size(box: Box) = box.toString().substringAfter(' ')
        assertEquals("${sizes.run}x${sizes.run}", size(layout.runDrawing))
        assertEquals("${sizes.roundWidth}x${sizes.roundHeight}", size(layout.plusDrawing))
        assertEquals("${sizes.roundWidth}x${sizes.roundHeight}", size(layout.minusDrawing))
        assertEquals("${sizes.closeWidth}x${sizes.closeHeight}", size(layout.closeDrawing))
        assertEquals("${sizes.mathyWidth}x${sizes.mathyHeight}", size(layout.mathyDrawing))
        assertEquals("${sizes.icon}x${sizes.icon}", size(layout.icon))
        // A smaller window wants them smaller.
        assertTrue(layout(1280f, 720f).drawings.bar < sizes.bar)
    }

    // -------------------------------------------------------------------- the page

    @Test
    fun `the line numbers take as many columns as the longest of them has digits`() {
        val few = layout(lines = 9).page
        val more = layout(lines = 10).page
        val many = layout(lines = 100).page
        assertEquals(listOf(1, 2, 3), listOf(few.digits, more.digits, many.digits))

        // The rule and the text move over by a cell for each digit, and a column is lost for each.
        assertEquals(32f, more.rule.x - few.rule.x)
        assertEquals(32f, more.textLeft - few.textLeft)
        assertEquals(64f, many.textLeft - few.textLeft)
        assertEquals(few.columns - 1, more.columns)
        assertEquals(few.columns - 2, many.columns)
        // The numbers themselves start where they did.
        assertEquals(few.numbersLeft, many.numbersLeft)

        // An empty page still has a first line to number.
        assertEquals(1, layout(lines = 0).page.digits)
    }

    @Test
    fun `only whole lines and whole columns count as in view`() {
        val page = layout().page
        // Fourteen lines of 70 fit between the top of the text and 6 above the bottom of
        // the page, and a fifteenth would not.
        assertTrue(page.textTop - page.rows * page.line >= page.box.y + 6f)
        assertTrue(page.textTop - (page.rows + 1) * page.line < page.box.y + 6f)
        // The last column ends a margin short of the panel's edge, and one more would not.
        assertTrue(page.textLeft + page.columns * page.cell <= page.box.right - 12f)
        assertTrue(page.textLeft + (page.columns + 1) * page.cell > page.box.right - 12f)

        // The margin is the text's own: where the text would run right up to the edge
        // without it, there is a column the fewer for it. With five digits to its line
        // numbers the text starts 249 in, 728 from the edge of the panel: which is
        // twenty-three columns of 32 exactly less 8, and so only twenty-two.
        val tight = layout(lines = 10_000).page
        assertEquals(249f, tight.textLeft)
        assertEquals(977f, tight.box.right)
        assertEquals(22, tight.columns)
    }

    @Test
    fun `the text stops short of the page's rounded bottom, and so does the rule`() {
        val page = layout().page
        assertEquals(page.box.y + 6f, page.rule.y)
        assertEquals(page.box.top, page.rule.top)
        // A page 1000 tall, less 5 at its top and 6 at its bottom, is 989 for lines of 70.
        assertEquals(14, page.rows)
        // One line's height more, and there is a line more: the 6 is all that is kept back.
        assertEquals(15, layout(1839f, 1157f + 61f).page.rows)
        assertEquals(14, layout(1839f, 1157f + 60f).page.rows)
    }

    // ------------------------------------------------------------------- the zoom

    @Test
    fun `at half the zoom, the page is laid out at half the size`() {
        val half = layout(zoom = 0.5f).page
        // A line of 35, numbers 9 in from the panel's edge, a rule 12 after a digit of 16
        // and 2 wide, the text 12 after it.
        assertEquals(35f, half.line)
        assertEquals(27f, half.numbersLeft)
        assertBox(27f + 16f + 12f, 25f, 2f, 997f, half.rule)
        assertEquals(57f + 12f, half.textLeft)
        // 2.5 from the top, which on whole pixels is 2.
        assertEquals(1020f, half.textTop)
        assertEquals(16f, half.cell)
        // And so twice as many lines and columns, near enough.
        assertEquals(28, half.rows)
        assertEquals(56, half.columns)
    }

    @Test
    fun `the zoom changes the page and nothing else`() {
        val drawn = layout()
        for (zoom in Session.ZOOMS) {
            val zoomed = layout(zoom = zoom)
            for ((one, other) in listOf(
                drawn.panel to zoomed.panel, drawn.bar to zoomed.bar, drawn.holder to zoomed.holder,
                drawn.icon to zoomed.icon, drawn.run to zoomed.run, drawn.plus to zoomed.plus,
                drawn.minus to zoomed.minus, drawn.close to zoomed.close, drawn.mathy to zoomed.mathy,
                drawn.page.box to zoomed.page.box, drawn.world to zoomed.world,
            )) {
                assertEquals(one.toString(), other.toString(), "at $zoom")
            }
            assertEquals(drawn.name, zoomed.name)
            assertEquals(drawn.drawings, zoomed.drawings)
        }
    }

    @Test
    fun `the bigger the zoom, the bigger the lines and the fewer of them`() {
        val pages = Session.ZOOMS.map { layout(1280f, 720f, zoom = it).page }
        pages.zipWithNext { smaller, bigger ->
            assertTrue(bigger.line >= smaller.line)
            assertTrue(bigger.cell >= smaller.cell)
            assertTrue(bigger.textLeft >= smaller.textLeft)
            assertTrue(bigger.rows <= smaller.rows)
            assertTrue(bigger.columns <= smaller.columns)
        }
        // From the smallest to the biggest, the lines are five times as tall.
        assertEquals(13f, pages.first().line)
        assertEquals(65f, pages.last().line)
    }

    // ------------------------------------------------------------- what is wrong

    @Test
    fun `nothing wrong, nothing said`() {
        val layout = layout()
        assertNull(layout.notice)
        assertTrue(layout.noticeLines.isEmpty())
        assertEquals(layout.panel.y, layout.page.box.y)
    }

    @Test
    fun `what is wrong is said along the bottom of the panel, and the page makes room for it`() {
        val problem = "line 1: 'complex' is not a type. Expected one of: natural, integer, rational, real"
        val layout = layout(problem = problem)
        val notice = checkNotNull(layout.notice)

        // 919 pixels between the margins, 16 to a character: 57 columns, so two lines.
        assertEquals(
            listOf("line 1: 'complex' is not a type. Expected one of:", "natural, integer, rational, real"),
            layout.noticeLines,
        )
        // Two lines of 38, with 14 above and below, from the bottom of the panel up.
        assertBox(18f, 22f, 959f, 2 * 38f + 2 * 14f, notice)
        assertEquals(38f, layout.noticeX)
        assertEquals(38f, layout.noteLine)
        assertEquals(notice.top - 14f, layout.noticeTop)

        // The page ends where it begins, and shows fewer lines for it.
        assertEquals(notice.top, layout.page.box.y)
        assertEquals(layout.bar.y, layout.page.box.top)
        assertEquals(layout.page.box.y + 6f, layout.page.rule.y)
        assertEquals(12, layout.page.rows)
    }

    @Test
    fun `what is wrong is told in lines no wider than the space between its margins`() {
        // 959 wide, less 20 at each side, in characters of 16: 57 to a line, and not one more.
        val full = "x".repeat(57)
        assertEquals(listOf(full), layout(problem = full).noticeLines)
        assertEquals(listOf(full, "y"), layout(problem = "$full y").noticeLines)
        assertEquals(listOf(full, "x"), layout(problem = full + "x").noticeLines)
        assertEquals(listOf("x".repeat(55) + " y"), layout(problem = "x".repeat(55) + " y").noticeLines)
    }

    @Test
    fun `a problem that takes four lines is told whole, and a longer one trails off on the fourth`() {
        // Words of 56 characters, which go one to a line of 57.
        val word = "w".repeat(56)
        val four = layout(problem = List(4) { word }.joinToString(" "))
        assertEquals(List(4) { word }, four.noticeLines)

        // A fifth line there is no room for: the fourth says there was more.
        val five = layout(problem = List(4) { word }.joinToString(" ") + " abc")
        assertEquals(List(3) { word } + (word + ELLIPSIS), five.noticeLines)

        // A fourth line with room to spare goes on into what would have been the fifth,
        // for as long as the room lasts.
        val spare = layout(problem = List(3) { word }.joinToString(" ") + " ab " + "v".repeat(56))
        assertEquals(List(3) { word } + ("ab " + "v".repeat(53) + ELLIPSIS), spare.noticeLines)
        for (line in spare.noticeLines) assertTrue(line.length <= 57, "'$line'")

        // However much more there was to say, the notice is four lines tall.
        assertEquals(4 * 38f + 2 * 14f, checkNotNull(spare.notice).height)
    }

    @Test
    fun `in a small window a problem is told smaller, and still in a few lines`() {
        val problem = (1..80).joinToString(" ") { "word$it" }
        val layout = layout(720f, 600f, problem = problem)
        assertEquals(4, layout.noticeLines.size)
        assertTrue(layout.noticeLines.last().endsWith(ELLIPSIS))
        // Lines of 15 with 5 above and below, where the picture has 38 and 14.
        assertEquals(4 * 15f + 2 * 5f, checkNotNull(layout.notice).height)
        val columns = ((layout.panel.width - 2 * 8f) / 6f).toInt()
        for (line in layout.noticeLines) assertTrue(line.length <= columns, "'$line' is longer than $columns")

        // One that fits in four is told whole.
        val fits = layout(720f, 600f, problem = (1..12).joinToString(" ") { "word$it" })
        assertFalse(fits.noticeLines.last().endsWith(ELLIPSIS))
        assertEquals((1..12).joinToString(" ") { "word$it" }, fits.noticeLines.joinToString(" "))
    }

    // ------------------------------------------------------------------ at any size

    @Test
    fun `at every size of window, everything is on whole pixels and inside what holds it`() {
        val problems = listOf(null, "line 3: expected ';', found end of text")
        val zooms = listOf(0.3f, 1f, 1.5f)
        for (width in 720..2600 step 97) for (height in 600..1500 step 113) for (problem in problems) {
            val zoom = zooms[(width + height) % zooms.size]
            val open = (width / 97 + height / 113) % 3 != 0
            val layout = layout(width.toFloat(), height.toFloat(), lines = 12, problem = problem, zoom = zoom, open = open)
            val at = "$width by $height at $zoom"
            val page = layout.page
            val window = Box(0f, 0f, width.toFloat(), height.toFloat())

            val boxes = mapOf(
                "panel" to layout.panel, "world" to layout.world, "bar" to layout.bar, "holder" to layout.holder,
                "icon" to layout.icon, "run" to layout.run, "plus" to layout.plus, "minus" to layout.minus,
                "close" to layout.close, "mathy" to layout.mathy, "run drawing" to layout.runDrawing,
                "plus drawing" to layout.plusDrawing, "minus drawing" to layout.minusDrawing,
                "close drawing" to layout.closeDrawing, "mathy drawing" to layout.mathyDrawing,
                "page" to page.box, "rule" to page.rule,
            ) + listOfNotNull(layout.notice?.let { "notice" to it })
            for ((name, box) in boxes) assertWhole(box, "$at: $name")
            val edges = listOf(
                layout.nameX, layout.cap, layout.corner, layout.foot,
                page.textLeft, page.textTop, page.line, page.numbersLeft,
            )
            for (edge in edges) assertEquals(kotlin.math.round(edge), edge, at)

            // The panel is in the window, with some of the world showing on every side of it;
            // and so is the button that opens it.
            assertInside(layout.panel, window, "$at: the panel")
            assertTrue(layout.panel.x > 0f && layout.panel.y > 0f && layout.panel.top < height, at)
            assertTrue(layout.panel.right < width, at)
            assertInside(layout.mathy, window, "$at: the opener")
            assertInside(layout.world, window, "$at: the world")

            // The panel, from the top: the bar, the page, and what is wrong.
            assertEquals(layout.panel.top, layout.bar.top, at)
            assertEquals(layout.bar.y, page.box.top, at)
            assertEquals(layout.notice?.top ?: layout.panel.y, page.box.y, at)
            assertEquals(layout.panel.y, (layout.notice ?: page.box).y, at)
            for (part in listOf(layout.bar, page.box) + listOfNotNull(layout.notice)) {
                assertEquals(layout.panel.x, part.x, at)
                assertEquals(layout.panel.width, part.width, at)
            }

            // In the bar: the holder, with the icon and the name in it; a gap; minus and plus;
            // a gap; Run and the one that closes the panel.
            assertInside(layout.holder, layout.bar, "$at: the holder")
            assertInside(layout.icon, layout.holder, "$at: the icon")
            for (button in listOf(layout.minus, layout.plus, layout.run, layout.close)) {
                assertInside(button, layout.bar, "$at: $button")
            }
            assertTrue(layout.nameX >= layout.icon.right, at)
            val nameCell = maxOf(1f, kotlin.math.round(22f * layout.unit))
            assertTrue(layout.nameX + layout.name.length * nameCell <= layout.holder.right, at)
            assertTrue(layout.holder.right < layout.minus.x, at)
            assertTrue(layout.minus.right < layout.plus.x, at)
            assertTrue(layout.plus.right < layout.run.x, at)
            assertTrue(layout.run.right < layout.close.x, at)
            assertTrue(layout.close.right < layout.bar.right, at)
            assertTrue(layout.holder.width >= 2 * layout.cap, at)
            // The holder and the last button are clear of the bar's rounded ends.
            assertTrue(layout.holder.x >= layout.bar.x + layout.corner / 2f, at)
            assertTrue(layout.bar.width >= 2 * layout.corner, at)

            // On the page: numbers, rule, text, in that order and all inside it.
            assertInside(page.rule, page.box, "$at: the rule")
            assertTrue(page.numbersLeft + page.digits * page.cell <= page.rule.x, at)
            assertTrue(page.rule.right <= page.textLeft, at)
            assertTrue(page.textLeft + page.columns * page.cell < page.box.right, at)
            assertTrue(page.textTop <= page.box.top, at)
            assertTrue(page.textTop - page.rows * page.line >= page.box.y, at)
            assertTrue(page.rows >= 1 && page.columns >= 1, at)
        }
    }

    // ----------------------------------------------------------------------- wrap

    @Test
    fun `words are kept whole, and lines are as full as they can be`() {
        assertEquals(listOf("the quick", "brown fox"), wrap("the quick brown fox", 9))
        assertEquals(listOf("the quick", "brown fox"), wrap("the quick brown fox", 12))
        assertEquals(listOf("the quick brown", "fox"), wrap("the quick brown fox", 15))
        assertEquals(listOf("the quick brown fox"), wrap("the quick brown fox", 19))
        assertEquals(listOf("the", "quick", "brown", "fox"), wrap("the quick brown fox", 5))
    }

    @Test
    fun `a word longer than a line is broken where the line ends`() {
        assertEquals(listOf("abcd", "efgh", "ij"), wrap("abcdefghij", 4))
        assertEquals(listOf("to", "abcd", "efgh", "ij k"), wrap("to abcdefghij k", 4))
        // What is left of it shares its line with what comes next, if that fits.
        assertEquals(listOf("abc", "d e"), wrap("abcd e", 3))
    }

    @Test
    fun `spaces are not kept, and nothing is nothing`() {
        assertEquals(listOf("a b"), wrap("  a   b  ", 10))
        assertTrue(wrap("", 10).isEmpty())
        assertTrue(wrap("   ", 10).isEmpty())
        // With no room at all there is nothing to be said.
        assertTrue(wrap("a b", 0).isEmpty())
        assertTrue(wrap("a b", -3).isEmpty())
        assertEquals(listOf("a", "b"), wrap("a b", 1))
    }

    @Test
    fun `whatever the text and the width, no line is too long and no word is lost`() {
        val random = java.util.Random(1_618_033_988L)
        repeat(2_000) {
            val words = List(random.nextInt(12)) { "x".repeat(1 + random.nextInt(14)) + it }
            val columns = 1 + random.nextInt(20)
            val lines = wrap(words.joinToString(" "), columns)
            for (line in lines) {
                assertTrue(line.isNotEmpty() && line.length <= columns, "'$line' in $columns")
                assertFalse(line.startsWith(" ") || line.endsWith(" "), "'$line'")
            }
            // Taking the spaces out of both, nothing has gone and nothing has moved.
            assertEquals(words.joinToString(""), lines.joinToString("").replace(" ", ""))
        }
    }
}
