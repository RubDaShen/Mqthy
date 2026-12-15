package com.rubdashen.mqthy

import com.badlogic.gdx.Input
import com.badlogic.gdx.utils.Clipboard
import com.rubdashen.mqthy.editor.TextBuffer
import com.rubdashen.mqthy.world.Run

/**
 * README §12 — "type four lines, press Run, and watch": the typing, the pressing and the
 * watching, and which of them the keyboard is for at the moment.
 *
 * There are two halves and one keyboard. While **editing**, keys are text, and go to the
 * [buffer]. While **watching**, they are the playback controls (§9.4), and go to the
 * [run]'s timeline. Clicking in a half gives it the keyboard; so does Escape, and so does
 * pressing Run.
 *
 * Pressing Run is the only thing that evaluates anything. Opening a program does not: it
 * waits on its page, and the world stays empty until Run is pressed. Typing changes the
 * text and nothing else: the world goes on showing the program as it was last run, which
 * is what [edited] is for knowing.
 *
 * It also keeps how big the page is shown ([zoom]), which the minus and plus buttons
 * change, and so do the keys that every editor has for that; and whether the code panel
 * is there at all ([panelOpen]), which its close button and the button that brings it
 * back change.
 *
 * None of this needs a window. It is told what keys went down and where the mouse was
 * pointing, in terms of the text and the timeline, and the screen is what works those out
 * from pixels.
 */
internal class Session(text: String, var clipboard: Clipboard, zoom: Float = 1f) {

    /** What is in the editor: the text as it is now. */
    val buffer = TextBuffer(text)

    /**
     * What is in the world: the text as it was when Run was last pressed, and what came
     * of it. Until it has been pressed, that is no text at all, and nothing came of it.
     */
    var run = Run(NOTHING_YET)
        private set

    /** The text is not the text that was last run: it has been changed since, or has yet to be run at all. */
    val edited: Boolean get() = buffer.text != run.source

    /**
     * The code panel is on the screen. Closed, there is only the world to watch — and
     * nowhere to type, so the keyboard cannot be the editor's until the panel is back.
     */
    var panelOpen = true
        private set

    /**
     * Keys are text, going to the editor; otherwise they are the playback controls. They
     * start in the editor, there being nothing to watch yet. Whatever gives the editor
     * the keyboard brings the panel back with it, if it was closed.
     */
    var editing = true
        private set(value) {
            field = value
            if (value) panelOpen = true
        }

    // An editing key that is being held down, to be repeated after a moment and then steadily.
    private var held = NOTHING
    private var heldFor = 0f

    // A key that went down while watching, whose letter must not be typed if it is still
    // down when the keyboard has gone over to the editor.
    private var silenced = NOTHING

    /**
     * How many characters a row of the page holds, as it was last laid out: a line longer
     * than that is wrapped onto more rows, and moving up and down is by those rows. The
     * screen says, every time it lays the page out.
     */
    var columns: Int = TextBuffer.UNWRAPPED

    /**
     * How big the page's type is, against the size the interface was designed at: `1` as
     * it was drawn, which is big enough for a phone, and less for a desk where the window
     * is close by. It is one of [ZOOMS], unless it was given as something else.
     */
    var zoom: Float = if (zoom.isNaN()) 1f else zoom.coerceIn(ZOOMS.first(), ZOOMS.last())
        private set

    // -------------------------------------------------------------------- the keyboard

    /** A key going down, with [control] or [shift] held or not. `true` if it meant something. */
    fun keyDown(keycode: Int, control: Boolean, shift: Boolean): Boolean {
        // The Run button, from the keyboard, in either half.
        if (keycode == Input.Keys.F5 || (control && keycode in ENTER)) {
            run()
            return true
        }
        // And the minus and plus buttons, from the keys every editor has for them.
        if (control && keycode in ZOOM_KEYS) {
            when (keycode) {
                in BIGGER -> zoomIn()
                in SMALLER -> zoomOut()
                else -> zoomReset()
            }
            return true
        }
        if (!editing) {
            // Whatever this key goes on to do, the letter on it is not text — not even
            // when what it does is hand the keyboard to the editor.
            silenced = keycode
            return watch(keycode)
        }
        val handled = edit(keycode, control, shift)
        if (handled && keycode in REPEATED) {
            held = keycode
            heldFor = 0f
        }
        return handled
    }

    fun keyUp(keycode: Int) {
        if (keycode == held) held = NOTHING
        if (keycode == silenced) silenced = NOTHING
    }

    /** A character arriving from the keyboard. It is text only while editing, and only if it is a character at all. */
    fun keyTyped(character: Char, control: Boolean): Boolean {
        // Enter, backspace and the like arrive as keys; with control held, a letter is a command.
        if (!editing || silenced != NOTHING || control || character < ' ' || character == DELETE) return false
        buffer.insert(character.toString())
        return true
    }

    /**
     * Time going by: playback moves on, and a key held down in the editor goes on being
     * pressed — after a pause, and then steadily.
     */
    fun pass(seconds: Float, control: Boolean, shift: Boolean) {
        run.timeline.update(seconds)
        if (held == NOTHING || !editing) {
            held = NOTHING
            return
        }
        val before = heldFor
        heldFor += seconds
        for (press in 0 until pressesBy(heldFor) - pressesBy(before)) edit(held, control, shift)
    }

    /** How many times a key held for [time] seconds has been pressed again by its being held. */
    private fun pressesBy(time: Float): Int =
        if (time < REPEAT_AFTER) 0 else 1 + ((time - REPEAT_AFTER) / REPEAT_EVERY).toInt()

    /** A key while watching: the playback controls (§9.4), and the way back into the editor. */
    private fun watch(keycode: Int): Boolean {
        val timeline = run.timeline
        when (keycode) {
            Input.Keys.SPACE -> timeline.toggle()
            Input.Keys.RIGHT -> timeline.stepForward()
            Input.Keys.LEFT -> timeline.stepBack()
            Input.Keys.HOME -> timeline.seek(0)
            Input.Keys.END -> timeline.seek(timeline.beats.size)
            Input.Keys.S -> timeline.cycleSpeed()
            Input.Keys.R -> run()
            Input.Keys.E, Input.Keys.TAB -> editing = true
            else -> timeline.speed = speedFor(keycode) ?: return false
        }
        return true
    }

    /** A key while editing that is not a character: moving, erasing, the clipboard, undoing. */
    private fun edit(keycode: Int, control: Boolean, shift: Boolean): Boolean {
        when (keycode) {
            Input.Keys.ESCAPE -> editing = false
            Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER -> buffer.newline()
            Input.Keys.TAB -> buffer.insert(TextBuffer.INDENT)
            Input.Keys.BACKSPACE -> buffer.backspace()
            Input.Keys.FORWARD_DEL -> buffer.delete()
            Input.Keys.LEFT -> if (control) buffer.wordLeft(shift) else buffer.left(shift)
            Input.Keys.RIGHT -> if (control) buffer.wordRight(shift) else buffer.right(shift)
            Input.Keys.UP -> buffer.up(shift, columns)
            Input.Keys.DOWN -> buffer.down(shift, columns)
            Input.Keys.HOME -> if (control) buffer.top(shift) else buffer.home(shift, columns)
            Input.Keys.END -> if (control) buffer.bottom(shift) else buffer.end(shift, columns)
            else -> return control && command(keycode, shift)
        }
        return true
    }

    /** A letter with control held. */
    private fun command(keycode: Int, shift: Boolean): Boolean {
        when (keycode) {
            Input.Keys.A -> buffer.selectAll()
            Input.Keys.C -> if (buffer.hasSelection) clipboard.contents = buffer.selected()
            Input.Keys.X -> if (buffer.hasSelection) clipboard.contents = buffer.cut()
            Input.Keys.V -> clipboard.contents?.let { buffer.insert(it) }
            Input.Keys.Z -> if (shift) buffer.redo() else buffer.undo()
            Input.Keys.Y -> buffer.redo()
            else -> return false
        }
        return true
    }

    /** The speed a number key asks for: `1`, `2` and `8` are the speeds they name. */
    private fun speedFor(keycode: Int): Int? {
        val digit = when (keycode) {
            in Input.Keys.NUM_0..Input.Keys.NUM_9 -> keycode - Input.Keys.NUM_0
            in Input.Keys.NUMPAD_0..Input.Keys.NUMPAD_9 -> keycode - Input.Keys.NUMPAD_0
            else -> return null
        }
        return digit.takeIf { it in run.timeline.config.speeds }
    }

    // ----------------------------------------------------------------------- the mouse

    /** The mouse going down in the editor, at [offset] in the text: the keyboard goes there with it. */
    fun pointAt(offset: Int, extend: Boolean) {
        editing = true
        buffer.moveTo(offset, select = extend)
    }

    /** The mouse going down in the world. */
    fun leaveEditor() {
        editing = false
    }

    // ----------------------------------------------------------------------- the panel

    /** The panel's close button: the panel goes, and the keyboard is the world's. */
    fun closePanel() {
        editing = false
        panelOpen = false
    }

    /**
     * The button that brings the panel back. The keyboard stays with the world while
     * there is something there to watch, and goes to the editor when there is not.
     */
    fun openPanel() {
        panelOpen = true
        if (run.timeline.beats.isEmpty()) editing = true
    }

    // ------------------------------------------------------------------------ the zoom

    /** There is a bigger size, or a smaller one, to go to. */
    val canZoomIn: Boolean get() = ZOOMS.last() > zoom + CLOSE
    val canZoomOut: Boolean get() = ZOOMS.first() < zoom - CLOSE

    /** The plus button: the page one size bigger. `false` when it is as big as it goes. */
    fun zoomIn(): Boolean {
        zoom = ZOOMS.firstOrNull { it > zoom + CLOSE } ?: return false
        return true
    }

    /** The minus button: the page one size smaller. `false` when it is as small as it goes. */
    fun zoomOut(): Boolean {
        zoom = ZOOMS.lastOrNull { it < zoom - CLOSE } ?: return false
        return true
    }

    /** Back to the size it was drawn at. `false` when it is that already. */
    fun zoomReset(): Boolean {
        if (zoom == 1f) return false
        zoom = 1f
        return true
    }

    // ----------------------------------------------------------------------------- Run

    /**
     * The Run button (§9.4's re-run policy): the running timeline is dropped, the world
     * cleared, and the text as it is now plays from zero.
     *
     * If it is not a program, there is nothing to watch, and the keyboard goes to the
     * editor with the caret on the mistake.
     */
    fun run() {
        run = run.again(buffer.text)
        settle()
    }

    /**
     * After a run, the keyboard goes where it is wanted: to the world, when there is
     * something there to watch; and otherwise to the editor — on the mistake, if it was a
     * mistake that left nothing to watch.
     */
    private fun settle() {
        val error = run.error
        editing = run.timeline.beats.isEmpty()
        if (error != null) buffer.moveTo(error.span.offset, select = false)
    }

    /**
     * Puts another program in the editor. Like the first, it waits there to be run: the
     * world is cleared of the program before it, and the keyboard is the editor's.
     */
    fun open(text: String) {
        buffer.replaceAll(text)
        run = run.again(NOTHING_YET)
        editing = true
    }

    companion object {
        /** How long a key is held before it starts repeating, and how often it repeats, in seconds. */
        const val REPEAT_AFTER = 0.4f
        const val REPEAT_EVERY = 0.035f

        /**
         * The sizes the page can be shown at, smallest first. Each press of the minus or
         * plus button is one step along them; `1` is the size the interface was drawn at.
         */
        val ZOOMS = listOf(0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 1f, 1.1f, 1.25f, 1.5f)

        /** Two sizes nearer than this are the same size: a zoom read back from a file may be a hair off. */
        private const val CLOSE = 0.001f

        // Control and one of these: bigger, smaller, and as drawn. The keypad's are the same
        // on every keyboard; the others are where an American keyboard has them.
        private val BIGGER = setOf(Input.Keys.EQUALS, Input.Keys.PLUS, Input.Keys.NUMPAD_ADD)
        private val SMALLER = setOf(Input.Keys.MINUS, Input.Keys.NUMPAD_SUBTRACT)
        private val AS_DRAWN = setOf(Input.Keys.NUM_0, Input.Keys.NUMPAD_0)
        private val ZOOM_KEYS = BIGGER + SMALLER + AS_DRAWN

        /** What has been run before Run is first pressed. */
        private const val NOTHING_YET = ""

        private const val NOTHING = -1
        private val DELETE = Char(127)
        private val ENTER = setOf(Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER)

        /** The editing keys that go on working while they are held down. */
        private val REPEATED = setOf(
            Input.Keys.LEFT, Input.Keys.RIGHT, Input.Keys.UP, Input.Keys.DOWN,
            Input.Keys.BACKSPACE, Input.Keys.FORWARD_DEL, Input.Keys.ENTER, Input.Keys.NUMPAD_ENTER,
        )
    }
}
