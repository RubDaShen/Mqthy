package com.rubdashen.mqthy

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputProcessor
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.utils.Clipboard
import java.io.File
import java.util.zip.Deflater

/**
 * Works the screen from a list of steps instead of from the keyboard, the mouse and the
 * clock, and saves pictures of what was drawn.
 *
 * It exists so that what a given beat looks like — or what the editor looks like after a
 * given key — can be checked without anyone sitting at the window: the steps set the
 * time exactly, so the same script always draws the same frames. Nothing uses it unless
 * the `mqthy.script` system property names a file:
 *
 *     java -Dmqthy.script=steps.txt -Dmqthy.shots=out -jar mqthy-1.0.0.jar
 *
 * One step to a line and one step to a frame; `#` starts a comment.
 *
 *     advance 0.5           this frame lasts exactly that many seconds
 *     wait 2                let that much real time go by, at the real frame rate
 *     stall 1.5             hold everything up for that long, as a busy machine would
 *     press Space           a key goes down and comes up, under the name libGDX gives it
 *     press Ctrl+Shift+Left the same, with those held
 *     hold Backspace        a key goes down and stays down, until `release Backspace`
 *     type val a = 3;       the characters, as if typed
 *     clipboard some text   cut, copy and paste use a clipboard of the script's own, holding that
 *     click 640 100         the mouse button, at that point of the window, counted from its top-left
 *     drag 60 70 300 70     the button down at the first point, and up at the second
 *     move 640 100          the mouse, without the button
 *     scroll 3              the wheel, that many notches down
 *     load other.mqthy      put another program in the editor, to wait there for Run
 *     size 900 600          resize the window
 *     shot name             save this frame as name.png, and the screen in words as name.txt
 *     exit                  close the window
 *
 * While steps remain, the clock is the script's: time moves only on `advance` and `wait`.
 * When they run out, the keyboard and the real clock take over again.
 */
internal class Script(text: String, private val shots: FileHandle) {

    private class Step(val line: Int, val verb: String, val argument: String)

    private val steps = ArrayDeque(parse(text))
    private var waiting = 0f
    private var shot: String? = null

    /**
     * Carries out the next step, and returns how long this frame is to last — or `null`
     * for however long it really took, which is what `wait` asks for and what happens
     * once the steps have run out.
     */
    fun before(screen: MqthyScreen, delta: Float): Float? {
        if (waiting > 0f) {
            waiting -= delta
            return null
        }
        val step = steps.removeFirstOrNull() ?: return null
        try {
            when (step.verb) {
                "advance" -> return step.argument.toFloat()
                "wait" -> waiting = step.argument.toFloat()
                "stall" -> {
                    Thread.sleep((step.argument.toFloat() * 1000).toLong())
                    // The frame that follows is the one that took too long; let it be seen as it was.
                    waiting = Float.MIN_VALUE
                }
                "press" -> press(step.argument, screen)
                "hold" -> processor().keyDown(code(step.argument))
                "release" -> processor().keyUp(code(step.argument))
                "type" -> step.argument.forEach { processor().keyTyped(it) }
                "clipboard" -> screen.clipboard = Scrap(step.argument)
                "click" -> numbers(step, 2).let { (x, y) -> drag(x, y, x, y) }
                "drag" -> numbers(step, 4).let { (fromX, fromY, toX, toY) -> drag(fromX, fromY, toX, toY) }
                "move" -> numbers(step, 2).let { (x, y) -> processor().mouseMoved(x, y) }
                "scroll" -> processor().scrolled(0f, step.argument.toFloat())
                "load" -> screen.open(Gdx.files.absolute(File(step.argument).absolutePath))
                "size" -> numbers(step, 2).let { (width, height) -> Gdx.graphics.setWindowedMode(width, height) }
                "shot" -> shot = step.argument
                "exit" -> Gdx.app.exit()
            }
        } catch (problem: RuntimeException) {
            throw IllegalArgumentException("script line ${step.line}: cannot ${step.verb} '${step.argument}'", problem)
        }
        return 0f
    }

    /** Once the frame is drawn: saves it, if this frame's step asked for that. */
    fun after(screen: MqthyScreen) {
        val name = shot ?: return
        shot = null

        val width = Gdx.graphics.backBufferWidth
        val height = Gdx.graphics.backBufferHeight
        val pixmap = Pixmap.createFromFrameBuffer(0, 0, width, height)
        // The window's own alpha is of no interest, and a picture with holes in it could
        // pass a blank frame off as a drawn one.
        val pixels = pixmap.pixels
        for (index in 3 until width * height * 4 step 4) pixels.put(index, OPAQUE)
        PixmapIO.writePNG(shots.child("$name.png"), pixmap, Deflater.DEFAULT_COMPRESSION, true)
        pixmap.dispose()

        shots.child("$name.txt").writeString(screen.describe(), false, "UTF-8")
    }

    private fun processor(): InputProcessor = requireNotNull(Gdx.input.inputProcessor) { "nothing is listening" }

    /** `Ctrl+Shift+Left`: the last word is the key, and the ones before it are held while it is pressed. */
    private fun press(keys: String, screen: MqthyScreen) {
        val names = keys.split('+').map { it.trim() }
        val held = names.dropLast(1).map { it.lowercase() }
        require(held.all { it in MODIFIERS }) { "only $MODIFIERS can be held, not $held" }
        val code = code(names.last())

        screen.scriptedControl = "ctrl" in held
        screen.scriptedShift = "shift" in held
        try {
            processor().keyDown(code)
            processor().keyUp(code)
        } finally {
            screen.scriptedControl = false
            screen.scriptedShift = false
        }
    }

    private fun code(key: String): Int {
        val code = KEYS[key.lowercase()] ?: Input.Keys.valueOf(key)
        require(code >= 0) { "no key is called '$key'" }
        return code
    }

    /** A clipboard of the script's own, so that what it cuts and pastes leaves the system's alone. */
    private class Scrap(private var held: String) : Clipboard {
        override fun hasContents(): Boolean = held.isNotEmpty()
        override fun getContents(): String = held
        override fun setContents(content: String) {
            held = content
        }
    }

    private fun drag(fromX: Int, fromY: Int, toX: Int, toY: Int) {
        val processor = processor()
        processor.mouseMoved(fromX, fromY)
        processor.touchDown(fromX, fromY, 0, Input.Buttons.LEFT)
        if (fromX != toX || fromY != toY) processor.touchDragged(toX, toY, 0)
        processor.touchUp(toX, toY, 0, Input.Buttons.LEFT)
    }

    private fun numbers(step: Step, count: Int): List<Int> {
        val numbers = step.argument.split(' ').filter { it.isNotEmpty() }.map { it.toInt() }
        require(numbers.size == count) { "${step.verb} takes $count numbers" }
        return numbers
    }

    private fun parse(text: String): List<Step> = text.lines().mapIndexedNotNull { index, raw ->
        val line = raw.substringBefore('#').trim()
        if (line.isEmpty()) return@mapIndexedNotNull null
        val verb = line.substringBefore(' ')
        require(verb in VERBS) { "script line ${index + 1}: '$verb' is not a step; the steps are $VERBS" }
        Step(index + 1, verb, line.substringAfter(' ', "").trim())
    }

    companion object {
        private val VERBS = listOf(
            "advance", "wait", "stall", "press", "hold", "release", "type", "clipboard",
            "click", "drag", "move", "scroll", "load", "size", "shot", "exit",
        )
        private val MODIFIERS = listOf("ctrl", "shift")
        private const val OPAQUE: Byte = -1

        // libGDX calls backspace "Delete" and the delete key "Forward Delete". These are
        // the names on the keys — and names for the keys whose own names are signs, which a
        // step cannot hold down along with another key: `Ctrl++` reads as nothing at all.
        private val KEYS = mapOf(
            "backspace" to Input.Keys.BACKSPACE,
            "delete" to Input.Keys.FORWARD_DEL,
            "enter" to Input.Keys.ENTER,
            "esc" to Input.Keys.ESCAPE,
            "escape" to Input.Keys.ESCAPE,
            "minus" to Input.Keys.MINUS,
            "plus" to Input.Keys.PLUS,
            "equals" to Input.Keys.EQUALS,
        )

        /** The script `-Dmqthy.script=<file>` asks for, if it asks for one. */
        fun requested(): Script? {
            val path = System.getProperty("mqthy.script") ?: return null
            val file = Gdx.files.absolute(File(path).absolutePath)
            val shots = System.getProperty("mqthy.shots")?.let { Gdx.files.absolute(File(it).absolutePath) }
            return Script(file.readString("UTF-8"), shots ?: file.parent())
        }
    }
}
