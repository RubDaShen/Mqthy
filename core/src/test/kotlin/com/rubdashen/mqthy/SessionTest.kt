package com.rubdashen.mqthy

import com.badlogic.gdx.Input.Keys
import com.badlogic.gdx.utils.Clipboard
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** README §12 — "type four lines, press Run, and watch", with no window: who has the keyboard, and what Run does. */
class SessionTest {

    private val sample = "val f = add(1, multiply(3, 4));"

    /** A clipboard that is only a string, so that nothing here touches the real one. */
    private class Scrap(var held: String? = null) : Clipboard {
        override fun hasContents(): Boolean = !held.isNullOrEmpty()
        override fun getContents(): String? = held
        override fun setContents(content: String?) {
            held = content
        }
    }

    private val scrap = Scrap()

    /** A session as it is when the window opens: the text on its page, and nothing run. */
    private fun opened(text: String = sample) = Session(text, scrap)

    /** A session whose text has been run: the keyboard is on the world, if that left anything to watch. */
    private fun session(text: String = sample) = opened(text).also { it.run() }

    private fun Session.press(keycode: Int, control: Boolean = false, shift: Boolean = false): Boolean {
        val handled = keyDown(keycode, control, shift)
        keyUp(keycode)
        return handled
    }

    private fun Session.type(text: String) = text.forEach { keyTyped(it, control = false) }

    /** The same, with the keyboard back in the editor and the caret at the end of the text. */
    private fun editing(text: String = sample): Session = session(text).also {
        it.pointAt(it.buffer.text.length, extend = false)
    }

    // ----------------------------------------------------------------- starting

    @Test
    fun `it starts with the text on its page and nothing run`() {
        val session = opened()
        assertEquals(sample, session.buffer.text)
        assertEquals(0, session.buffer.caret)

        // The world is empty, and time going by does not change that: only Run does.
        assertEquals("", session.run.source)
        assertTrue(session.run.timeline.beats.isEmpty())
        assertFalse(session.run.timeline.isPlaying)
        assertTrue(session.edited)
        session.pass(5f, control = false, shift = false)
        assertEquals("", session.run.source)

        // An empty page is as it was run, there being nothing on it to run.
        assertFalse(opened("").edited)
    }

    @Test
    fun `it starts with the keyboard in the editor`() {
        val session = opened()
        assertTrue(session.editing)
        session.type("x")
        assertEquals("x$sample", session.buffer.text)
        // The playback keys are not playback's yet: a space is a space.
        assertFalse(session.press(Keys.SPACE))
        session.type(" ")
        assertEquals("x $sample", session.buffer.text)
    }

    @Test
    fun `the first press of Run plays what is on the page`() {
        val session = opened()
        session.run()
        assertEquals(sample, session.run.source)
        assertFalse(session.edited)
        assertEquals(6, session.run.timeline.beats.size)
        assertEquals(0.0, session.run.timeline.position)
        assertTrue(session.run.timeline.isPlaying)
        // There is something to watch now, so the keyboard goes to the world.
        assertFalse(session.editing)
    }

    @Test
    fun `text that is not a program is not looked at until it is run`() {
        val session = opened("val f = ;")
        assertNull(session.run.error)
        assertEquals(0, session.buffer.caret)

        session.run()
        assertNotNull(session.run.error)
        assertTrue(session.editing)
        assertEquals(8, session.buffer.caret)
    }

    // ----------------------------------------------------------------- watching

    @Test
    fun `while watching, keys are the playback controls`() {
        val session = session()
        val timeline = session.run.timeline

        assertTrue(session.press(Keys.SPACE))
        assertFalse(timeline.isPlaying)

        session.press(Keys.RIGHT)
        session.pass(0.5f, control = false, shift = false)
        assertEquals(1.0, timeline.position)

        session.press(Keys.END)
        assertTrue(timeline.isFinished)
        session.press(Keys.LEFT)
        assertEquals(5.0, timeline.position)
        session.press(Keys.HOME)
        assertEquals(0.0, timeline.position)

        session.press(Keys.NUM_8)
        assertEquals(8, timeline.speed)
        session.press(Keys.NUMPAD_2)
        assertEquals(2, timeline.speed)
        session.press(Keys.S)
        assertEquals(8, timeline.speed)

        // A key that is not a control is not handled, and a speed that is not on offer is not taken.
        assertFalse(session.press(Keys.NUM_5))
        assertFalse(session.press(Keys.Q))
        assertEquals(8, timeline.speed)
    }

    @Test
    fun `while watching, typing does not reach the text`() {
        val session = session()
        session.type("hello")
        session.press(Keys.BACKSPACE)
        session.press(Keys.ENTER)
        assertEquals(sample, session.buffer.text)
        assertFalse(session.edited)
    }

    @Test
    fun `time passing plays the timeline`() {
        val session = session()
        session.pass(1.25f, control = false, shift = false)
        assertEquals(2.5, session.run.timeline.position, 1e-6)
    }

    // --------------------------------------------------------- whose keyboard it is

    @Test
    fun `E, tab or a click in the editor hands the keyboard to the editor`() {
        for (key in listOf(Keys.E, Keys.TAB)) {
            val session = session()
            assertTrue(session.press(key))
            assertTrue(session.editing)
            // Entering the editor is not an edit.
            assertEquals(sample, session.buffer.text)
        }

        val clicked = session()
        clicked.pointAt(4, extend = false)
        assertTrue(clicked.editing)
        assertEquals(4, clicked.buffer.caret)
    }

    @Test
    fun `the key that opens the editor does not type its own letter`() {
        // A real keyboard sends the key going down, then the character, then the key coming up.
        val session = session()
        session.keyDown(Keys.E, control = false, shift = false)
        assertTrue(session.editing)
        assertFalse(session.keyTyped('e', control = false))
        // Held, it would repeat; none of that is text either.
        assertFalse(session.keyTyped('e', control = false))
        session.keyUp(Keys.E)
        assertEquals(sample, session.buffer.text)

        // From then on, an `e` is an `e`.
        session.keyDown(Keys.E, control = false, shift = false)
        assertTrue(session.keyTyped('e', control = false))
        session.keyUp(Keys.E)
        assertEquals("e$sample", session.buffer.text)
    }

    @Test
    fun `with nothing to watch, the keyboard stays in the editor`() {
        // An empty page: there is nothing to do but type.
        val empty = session("")
        assertNull(empty.run.error)
        assertTrue(empty.editing)
        empty.type("val a = 3;")
        assertEquals("val a = 3;", empty.buffer.text)

        // Running it gives something to watch, and the keyboard goes there.
        empty.run()
        assertFalse(empty.editing)

        // Emptied and run again, there is nothing once more.
        empty.pointAt(0, extend = false)
        empty.press(Keys.A, control = true)
        empty.press(Keys.BACKSPACE)
        empty.run()
        assertTrue(empty.editing)
        assertTrue(empty.run.timeline.beats.isEmpty())
    }

    @Test
    fun `escape, or a click on the world, hands the keyboard back`() {
        val session = editing()
        assertTrue(session.press(Keys.ESCAPE))
        assertFalse(session.editing)

        val clicked = editing()
        clicked.leaveEditor()
        assertFalse(clicked.editing)
        // And the keys are playback's again.
        clicked.press(Keys.SPACE)
        assertFalse(clicked.run.timeline.isPlaying)
        assertEquals(sample, clicked.buffer.text)
    }

    // ------------------------------------------------------------------ editing

    @Test
    fun `while editing, keys are text and do not touch playback`() {
        val session = editing("")
        session.type("val a = 3;")
        session.press(Keys.ENTER)
        session.type("val b = 82;")
        assertEquals("val a = 3;\nval b = 82;", session.buffer.text)

        // Space, digits, arrows, home and end are all the editor's now.
        val timeline = session.run.timeline
        assertEquals(1, timeline.speed)
        session.press(Keys.SPACE)
        session.press(Keys.HOME)
        session.press(Keys.LEFT)
        session.press(Keys.NUM_8)
        assertEquals(1, timeline.speed)
        assertEquals(0.0, timeline.position)
        assertTrue(session.edited)
    }

    @Test
    fun `characters that are not text are not typed`() {
        val session = editing("")
        // What a keyboard sends along with enter, backspace, tab, delete and escape.
        for (code in listOf(8, 9, 10, 13, 27, 127, 0)) assertFalse(session.keyTyped(Char(code), control = false))
        // With control held, a letter is a command and not a letter.
        assertFalse(session.keyTyped('c', control = true))
        assertEquals("", session.buffer.text)

        assertTrue(session.keyTyped(' ', control = false))
        assertTrue(session.keyTyped('√', control = false))
        assertEquals(" √", session.buffer.text)
    }

    @Test
    fun `the editing keys`() {
        val session = editing("ab\ncd")
        session.press(Keys.HOME)
        assertEquals(3, session.buffer.caret)
        session.press(Keys.UP)
        assertEquals(0, session.buffer.caret)
        session.press(Keys.END)
        assertEquals(2, session.buffer.caret)
        session.press(Keys.RIGHT)
        session.press(Keys.DOWN)
        assertEquals(5, session.buffer.caret)
        session.press(Keys.LEFT)
        session.press(Keys.BACKSPACE)
        assertEquals("ab\nd", session.buffer.text)
        session.press(Keys.FORWARD_DEL)
        assertEquals("ab\n", session.buffer.text)
        session.press(Keys.TAB)
        assertEquals("ab\n  ", session.buffer.text)
        session.press(Keys.NUMPAD_ENTER)
        assertEquals("ab\n  \n  ", session.buffer.text)
    }

    @Test
    fun `the arrows, home and end go by the rows of the page, as wide as the screen last laid it out`() {
        val long = "val e = multiply(root(value=2, index=2), root(value=2, index=2));"
        val session = editing(long)
        session.press(Keys.HOME, control = true)
        session.press(Keys.RIGHT)

        // Until the screen says how wide the page is, a line is one row.
        session.press(Keys.DOWN)
        assertEquals(long.length, session.buffer.caret)

        // Twenty-eight columns: `val e = `, `multiply(root(value=2, `, and so on.
        session.columns = 28
        session.press(Keys.HOME, control = true)
        session.press(Keys.RIGHT)
        session.press(Keys.DOWN)
        assertEquals(9, session.buffer.caret)
        session.press(Keys.END)
        assertEquals(30, session.buffer.caret)
        session.press(Keys.HOME)
        assertEquals(8, session.buffer.caret)
        session.press(Keys.UP)
        assertEquals(0, session.buffer.caret)

        // Held down, a key goes on going by rows.
        session.keyDown(Keys.DOWN, control = false, shift = false)
        session.pass(Session.REPEAT_AFTER + Session.REPEAT_EVERY / 2, control = false, shift = false)
        session.keyUp(Keys.DOWN)
        assertEquals(31, session.buffer.caret)
    }

    @Test
    fun `with control, the arrows go by words and home and end go to the ends of the text`() {
        val session = editing("val a = add(1, 2);\nval b = 3;")
        session.press(Keys.HOME, control = true)
        assertEquals(0, session.buffer.caret)
        session.press(Keys.RIGHT, control = true)
        assertEquals(3, session.buffer.caret)
        session.press(Keys.END, control = true)
        assertEquals(session.buffer.text.length, session.buffer.caret)
        session.press(Keys.LEFT, control = true)
        assertEquals("3;", session.buffer.text.substring(session.buffer.caret))
    }

    @Test
    fun `with shift, moving selects`() {
        val session = editing("val a = 3;")
        session.press(Keys.HOME)
        session.press(Keys.RIGHT, shift = true)
        session.press(Keys.RIGHT, shift = true)
        session.press(Keys.RIGHT, shift = true)
        assertEquals("val", session.buffer.selected())
        session.press(Keys.END, shift = true)
        assertEquals("val a = 3;", session.buffer.selected())
        // Back a word: to the start of the `3`, the semicolon being no word.
        session.press(Keys.LEFT, control = true, shift = true)
        assertEquals("val a = ", session.buffer.selected())

        // A shift-click stretches the selection to where it lands; a plain one starts afresh.
        session.pointAt(4, extend = true)
        assertEquals("val ", session.buffer.selected())
        session.pointAt(6, extend = false)
        assertFalse(session.buffer.hasSelection)
    }

    @Test
    fun `cut, copy and paste go through the clipboard`() {
        val session = editing("val a = 3;")
        session.press(Keys.A, control = true)
        session.press(Keys.C, control = true)
        assertEquals("val a = 3;", scrap.held)
        assertEquals("val a = 3;", session.buffer.text)

        session.press(Keys.END)
        session.press(Keys.ENTER)
        session.press(Keys.V, control = true)
        assertEquals("val a = 3;\nval a = 3;", session.buffer.text)

        session.press(Keys.HOME, shift = true)
        session.press(Keys.X, control = true)
        assertEquals("val a = 3;\n", session.buffer.text)
        assertEquals("val a = 3;", scrap.held)

        // With nothing selected, copying and cutting leave the clipboard as it was.
        scrap.held = "kept"
        session.press(Keys.C, control = true)
        session.press(Keys.X, control = true)
        assertEquals("kept", scrap.held)

        // An empty clipboard pastes nothing, and what is pasted is cleaned like any text.
        scrap.held = null
        session.press(Keys.V, control = true)
        assertEquals("val a = 3;\n", session.buffer.text)
        scrap.held = "x" + Char(13) + Char(10) + Char(9) + "y"
        session.press(Keys.V, control = true)
        assertEquals("val a = 3;\nx\n  y", session.buffer.text)
    }

    @Test
    fun `undo and redo`() {
        val session = editing("")
        session.type("val a")
        assertTrue(session.press(Keys.Z, control = true))
        assertEquals("val", session.buffer.text)
        session.press(Keys.Y, control = true)
        assertEquals("val a", session.buffer.text)
        session.press(Keys.Z, control = true)
        session.press(Keys.Z, control = true, shift = true)
        assertEquals("val a", session.buffer.text)
    }

    @Test
    fun `a letter without control is not a command`() {
        val session = editing("abc")
        session.press(Keys.A, control = true)
        // The key going down means nothing by itself; the character that follows is what is typed.
        assertFalse(session.press(Keys.Z))
        assertFalse(session.press(Keys.V))
        assertEquals("abc", session.buffer.text)
        assertFalse(session.press(Keys.Q, control = true))
    }

    // --------------------------------------------------------------- held keys

    @Test
    fun `a key held down in the editor repeats, after a pause and then steadily`() {
        val session = editing("x".repeat(100))
        fun length() = session.buffer.text.length

        session.keyDown(Keys.BACKSPACE, control = false, shift = false)
        assertEquals(99, length())

        // Nothing more until it has been held a while...
        session.pass(0.39f, control = false, shift = false)
        assertEquals(99, length())
        // ...then one press, and one more for every so often after that.
        session.pass(0.02f, control = false, shift = false)
        assertEquals(98, length())
        session.pass(Session.REPEAT_EVERY * 10, control = false, shift = false)
        assertEquals(88, length())

        // Let go, and it stops.
        session.keyUp(Keys.BACKSPACE)
        session.pass(5f, control = false, shift = false)
        assertEquals(88, length())
    }

    @Test
    fun `however the time is cut up, a held key is pressed the same number of times`() {
        fun erasedBy(frames: List<Float>): Int {
            val session = editing("x".repeat(400))
            session.keyDown(Keys.BACKSPACE, control = false, shift = false)
            frames.forEach { session.pass(it, control = false, shift = false) }
            return 400 - session.buffer.text.length
        }
        val once = erasedBy(listOf(2f))
        assertEquals(1 + 1 + ((2f - Session.REPEAT_AFTER) / Session.REPEAT_EVERY).toInt(), once)
        // Give or take the one press that rounding the frames can move across the end.
        assertTrue(kotlin.math.abs(once - erasedBy(List(120) { 2f / 120 })) <= 1)
        assertTrue(kotlin.math.abs(once - erasedBy(List(7) { 2f / 7 })) <= 1)
    }

    @Test
    fun `only the keys that should repeat do, and only in the editor`() {
        // Escape is an editing key, and does not repeat: the keyboard does not flicker between the halves.
        val session = editing("abc")
        session.keyDown(Keys.ESCAPE, control = false, shift = false)
        session.pass(3f, control = false, shift = false)
        assertFalse(session.editing)

        // An arrow held when the keyboard leaves the editor stops repeating there.
        val leaving = editing("abcdef")
        leaving.keyDown(Keys.LEFT, control = false, shift = false)
        leaving.leaveEditor()
        leaving.pass(3f, control = false, shift = false)
        assertEquals(5, leaving.buffer.caret)
        // And does not start again when it comes back, without being pressed again.
        leaving.pointAt(5, extend = false)
        leaving.pass(3f, control = false, shift = false)
        assertEquals(5, leaving.buffer.caret)

        // A playback key held while watching does not repeat at all.
        val watching = session()
        watching.keyDown(Keys.SPACE, control = false, shift = false)
        watching.pass(3f, control = false, shift = false)
        assertFalse(watching.run.timeline.isPlaying)
    }

    // --------------------------------------------------------------------- Run

    @Test
    fun `typing does not run anything`() {
        val session = editing()
        val run = session.run
        session.press(Keys.ENTER)
        session.type("val g = 2;")
        assertSame(run, session.run)
        assertTrue(session.edited)
        assertEquals(sample, session.run.source)
    }

    @Test
    fun `Run evaluates the text as it is now, and plays it from the top`() {
        val session = editing()
        session.run.timeline.speed = 2
        session.pass(1f, control = false, shift = false)
        session.press(Keys.ENTER)
        session.type("val g = 2;")
        val before = session.run

        session.run()
        assertNotSame(before, session.run)
        assertEquals(session.buffer.text, session.run.source)
        assertFalse(session.edited)
        assertEquals(8, session.run.timeline.beats.size)
        assertEquals(0.0, session.run.timeline.position)
        assertTrue(session.run.timeline.isPlaying)
        // §9.4: nothing of the old run survives but the speed it was left at.
        assertEquals(2, session.run.timeline.speed)
        // There is something to watch, so the keyboard goes to the world.
        assertFalse(session.editing)
    }

    @Test
    fun `control and enter, F5, and R while watching are all the Run button`() {
        val fromEditor = editing()
        fromEditor.type(" ")
        assertTrue(fromEditor.press(Keys.ENTER, control = true))
        assertFalse(fromEditor.edited)
        // It was Run, not a new line.
        assertEquals("$sample ", fromEditor.buffer.text)

        val numpad = editing()
        numpad.type(" ")
        numpad.press(Keys.NUMPAD_ENTER, control = true)
        assertFalse(numpad.edited)

        val function = editing()
        function.type(" ")
        function.press(Keys.F5)
        assertFalse(function.edited)

        val watching = session()
        watching.pass(1f, control = false, shift = false)
        val before = watching.run
        assertTrue(watching.press(Keys.R))
        assertNotSame(before, watching.run)
        assertEquals(0.0, watching.run.timeline.position)

        // In the editor an R is a letter.
        val letter = editing("")
        letter.press(Keys.R)
        letter.type("r")
        assertTrue(letter.edited)
        assertEquals("r", letter.buffer.text)
    }

    @Test
    fun `the R that runs does not type itself when the run fails`() {
        // Watching a program that will not compile: R runs it, fails, and the keyboard goes
        // to the editor — while the R key is still down, and its letter still to come.
        val session = session("val f = ;")
        assertTrue(session.editing)
        session.leaveEditor()

        session.keyDown(Keys.R, control = false, shift = false)
        assertTrue(session.editing)
        assertFalse(session.keyTyped('r', control = false))
        session.keyUp(Keys.R)
        assertEquals("val f = ;", session.buffer.text)
    }

    @Test
    fun `text that is not a program leaves the keyboard in the editor, with the caret on the mistake`() {
        val session = editing("val a = 3;\nval b = sqroot(a);")
        session.press(Keys.HOME, control = true)
        session.run()

        assertNotNull(session.run.error)
        assertTrue(session.editing)
        assertEquals(1, session.buffer.lineOf(session.buffer.caret))
        assertEquals(8, session.buffer.columnOf(session.buffer.caret))
        assertFalse(session.buffer.hasSelection)
        assertTrue(session.run.timeline.beats.isEmpty())

        // Put right and run again, and it plays.
        session.press(Keys.RIGHT, control = true, shift = true)
        session.type("abs")
        session.run()
        assertNull(session.run.error)
        assertFalse(session.editing)
        assertEquals("val a = 3;\nval b = abs(a);", session.buffer.text)
    }

    @Test
    fun `another program replaces the text, and waits to be run`() {
        val session = session()
        session.run.timeline.speed = 8
        session.pass(0.1f, control = false, shift = false)
        assertFalse(session.editing)

        session.open("val g = 2;" + Char(13) + Char(10))
        assertEquals("val g = 2;" + Char(10), session.buffer.text)
        assertEquals(0, session.buffer.caret)
        assertFalse(session.buffer.canUndo)

        // The world is cleared of the program before it, and nothing of this one is run.
        assertEquals("", session.run.source)
        assertTrue(session.run.timeline.beats.isEmpty())
        assertTrue(session.edited)
        assertTrue(session.editing)

        // The speed is a setting of the controls, and stays as it was left.
        session.run()
        assertEquals("val g = 2;" + Char(10), session.run.source)
        assertEquals(8, session.run.timeline.speed)
        assertFalse(session.editing)
    }

    // ------------------------------------------------------------------- the zoom

    @Test
    fun `the page starts at the size it was drawn at, or at the size it was given`() {
        assertEquals(1f, opened().zoom)
        assertEquals(0.5f, Session(sample, scrap, zoom = 0.5f).zoom)
        // A size from outside the range is brought into it; one that is not a number is not taken.
        assertEquals(0.3f, Session(sample, scrap, zoom = 0.01f).zoom)
        assertEquals(1.5f, Session(sample, scrap, zoom = 9f).zoom)
        assertEquals(1f, Session(sample, scrap, zoom = Float.NaN).zoom)
    }

    @Test
    fun `minus and plus step through the sizes, and stop at the ends`() {
        val session = opened()
        assertTrue(session.zoomOut())
        assertEquals(0.9f, session.zoom)
        repeat(10) { session.zoomOut() }
        assertEquals(0.3f, session.zoom)
        assertFalse(session.canZoomOut)
        assertFalse(session.zoomOut())
        assertEquals(0.3f, session.zoom)
        assertTrue(session.canZoomIn)

        val sizes = mutableListOf(session.zoom)
        while (session.zoomIn()) sizes += session.zoom
        assertEquals(Session.ZOOMS, sizes)
        assertFalse(session.canZoomIn)
        assertTrue(session.canZoomOut)

        assertTrue(session.zoomReset())
        assertEquals(1f, session.zoom)
        assertFalse(session.zoomReset())
    }

    @Test
    fun `a size between two steps goes to the next one either way`() {
        val bigger = Session(sample, scrap, zoom = 0.75f)
        assertTrue(bigger.zoomIn())
        assertEquals(0.8f, bigger.zoom)
        val smaller = Session(sample, scrap, zoom = 0.75f)
        assertTrue(smaller.zoomOut())
        assertEquals(0.7f, smaller.zoom)

        // A hair off a step is that step, read back from a file or not: either way from
        // it is a whole step, and not the hair back to the step itself.
        val over = Session(sample, scrap, zoom = 0.5004f)
        over.zoomIn()
        assertEquals(0.6f, over.zoom)
        val overDown = Session(sample, scrap, zoom = 0.5004f)
        overDown.zoomOut()
        assertEquals(0.4f, overDown.zoom)
        val under = Session(sample, scrap, zoom = 0.4996f)
        under.zoomOut()
        assertEquals(0.4f, under.zoom)
        val underUp = Session(sample, scrap, zoom = 0.4996f)
        underUp.zoomIn()
        assertEquals(0.6f, underUp.zoom)
        // At the end of the range, a hair inside it is the end.
        assertFalse(Session(sample, scrap, zoom = 1.4996f).canZoomIn)
        assertFalse(Session(sample, scrap, zoom = 0.3004f).canZoomOut)
    }

    @Test
    fun `control with plus, minus or nought is the zoom, whoever has the keyboard`() {
        for (each in listOf(editing(), session())) {
            val keyboard = if (each.editing) "editing" else "watching"
            assertTrue(each.press(Keys.MINUS, control = true), keyboard)
            assertEquals(0.9f, each.zoom, keyboard)
            each.press(Keys.NUMPAD_SUBTRACT, control = true)
            assertEquals(0.8f, each.zoom, keyboard)
            each.press(Keys.EQUALS, control = true)
            each.press(Keys.NUMPAD_ADD, control = true)
            each.press(Keys.PLUS, control = true)
            assertEquals(1.1f, each.zoom, keyboard)
            each.press(Keys.NUM_0, control = true)
            assertEquals(1f, each.zoom, keyboard)
            each.press(Keys.MINUS, control = true)
            each.press(Keys.NUMPAD_0, control = true)
            assertEquals(1f, each.zoom, keyboard)

            // At the end of the range the key still means the zoom, and is still taken.
            repeat(12) { each.press(Keys.MINUS, control = true) }
            assertTrue(each.press(Keys.MINUS, control = true), keyboard)
            assertEquals(0.3f, each.zoom, keyboard)
            // And the keyboard is where it was.
            assertEquals(keyboard == "editing", each.editing)
        }
    }

    @Test
    fun `without control, those keys are what they always were`() {
        val typing = editing("")
        assertFalse(typing.press(Keys.MINUS))
        typing.type("-=0")
        assertEquals("-=0", typing.buffer.text)
        assertEquals(1f, typing.zoom)

        // While watching, a nought is no speed, and nothing else.
        val watching = session()
        assertFalse(watching.press(Keys.NUM_0))
        assertEquals(1f, watching.zoom)
        assertEquals(1, watching.run.timeline.speed)

        // And a zoom key, with control, touches neither the text nor the playback.
        watching.pass(0.3f, control = false, shift = false)
        val position = watching.run.timeline.position
        watching.press(Keys.MINUS, control = true)
        assertEquals(sample, watching.buffer.text)
        assertEquals(position, watching.run.timeline.position)
        assertTrue(watching.run.timeline.isPlaying)
    }

    // ------------------------------------------------------------------ the panel

    @Test
    fun `the panel starts open, and its close button closes it`() {
        val session = opened()
        assertTrue(session.panelOpen)
        session.closePanel()
        assertFalse(session.panelOpen)

        // With nowhere to type, the keyboard is not the editor's: nothing reaches the text.
        assertFalse(session.editing)
        session.type("x")
        session.press(Keys.BACKSPACE)
        session.press(Keys.ENTER)
        scrap.held = "pasted"
        session.press(Keys.V, control = true)
        assertEquals(sample, session.buffer.text)

        // And closing it is all that has been done.
        assertEquals("", session.run.source)
        assertEquals(0, session.buffer.caret)
        assertEquals(1f, session.zoom)
    }

    @Test
    fun `closing the panel while typing stops a held key`() {
        val session = editing("x".repeat(100))
        session.keyDown(Keys.LEFT, control = false, shift = false)
        assertEquals(99, session.buffer.caret)
        session.closePanel()
        session.pass(2f, control = false, shift = false)
        assertEquals(99, session.buffer.caret)
        // Nor does it start up again when the panel is back.
        session.pointAt(99, extend = false)
        session.pass(2f, control = false, shift = false)
        assertEquals(99, session.buffer.caret)
    }

    @Test
    fun `closing and opening the panel do not disturb what is playing`() {
        val session = session()
        session.pass(0.5f, control = false, shift = false)
        val position = session.run.timeline.position
        assertTrue(position > 0.0)

        session.closePanel()
        assertFalse(session.panelOpen)
        assertEquals(position, session.run.timeline.position)
        assertTrue(session.run.timeline.isPlaying)
        // The keys are playback's, as they are whenever the world has the keyboard.
        assertTrue(session.press(Keys.SPACE))
        assertFalse(session.run.timeline.isPlaying)

        // Brought back while there is something to watch, the panel does not take the keyboard.
        session.openPanel()
        assertTrue(session.panelOpen)
        assertFalse(session.editing)
        assertEquals(position, session.run.timeline.position)
        assertTrue(session.press(Keys.SPACE))
        assertTrue(session.run.timeline.isPlaying)
        assertEquals(sample, session.buffer.text)
    }

    @Test
    fun `brought back with nothing to watch, the panel has the keyboard`() {
        val session = opened()
        session.closePanel()
        session.openPanel()
        assertTrue(session.panelOpen)
        assertTrue(session.editing)
        session.type("x")
        assertEquals("x$sample", session.buffer.text)

        // Opening a panel that is open is nothing: whoever had the keyboard has it still.
        val watching = session()
        watching.openPanel()
        assertTrue(watching.panelOpen)
        assertFalse(watching.editing)
    }

    @Test
    fun `whatever gives the editor the keyboard brings the panel back`() {
        // The keys that go to the editor.
        for (key in listOf(Keys.E, Keys.TAB)) {
            val session = session()
            session.closePanel()
            assertTrue(session.press(key))
            assertTrue(session.panelOpen, "key $key")
            assertTrue(session.editing, "key $key")
        }

        // A run that fails: the mistake is on the page, and the page is to be seen.
        val failing = opened("val f = ;")
        failing.closePanel()
        failing.run()
        assertNotNull(failing.run.error)
        assertTrue(failing.panelOpen)
        assertTrue(failing.editing)
        assertEquals(8, failing.buffer.caret)

        // A run of nothing, which leaves nothing to watch.
        val empty = opened("")
        empty.closePanel()
        empty.press(Keys.F5)
        assertTrue(empty.panelOpen)
        assertTrue(empty.editing)

        // Another program being opened.
        val another = session()
        another.closePanel()
        another.open("val g = 2;")
        assertTrue(another.panelOpen)
        assertTrue(another.editing)
    }

    @Test
    fun `what leaves the keyboard with the world leaves a closed panel closed`() {
        val session = opened()
        session.closePanel()

        // A run that gives something to watch is watched on the whole window.
        session.press(Keys.F5)
        assertEquals(6, session.run.timeline.beats.size)
        assertFalse(session.panelOpen)
        assertFalse(session.editing)
        // So is running it again, from the key that does that while watching.
        session.press(Keys.END)
        assertTrue(session.press(Keys.R))
        assertEquals(0.0, session.run.timeline.position)
        assertFalse(session.panelOpen)

        // The zoom is the page's, and changing it does not show the page.
        assertTrue(session.press(Keys.MINUS, control = true))
        assertEquals(0.9f, session.zoom)
        assertFalse(session.panelOpen)

        // Nor does a click on the world, nor time going by.
        session.leaveEditor()
        session.pass(1f, control = false, shift = false)
        assertFalse(session.panelOpen)
        assertFalse(session.editing)
    }

    @Test
    fun `escape, or a click on the world, gives up the keyboard and leaves the panel where it is`() {
        val session = editing()
        assertTrue(session.press(Keys.ESCAPE))
        assertFalse(session.editing)
        assertTrue(session.panelOpen)

        val clicked = editing()
        clicked.leaveEditor()
        assertFalse(clicked.editing)
        assertTrue(clicked.panelOpen)
    }
}
