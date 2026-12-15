package com.rubdashen.mqthy

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.Preferences
import com.badlogic.gdx.ScreenAdapter
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Cursor.SystemCursor
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.utils.Clipboard
import com.badlogic.gdx.utils.GdxRuntimeException
import com.badlogic.gdx.utils.ScreenUtils
import com.badlogic.gdx.utils.viewport.ScreenViewport
import com.rubdashen.mqthy.editor.EditorPanel
import com.rubdashen.mqthy.world.Choreographer
import com.rubdashen.mqthy.world.Fonts
import com.rubdashen.mqthy.world.Palette
import com.rubdashen.mqthy.world.Scene
import com.rubdashen.mqthy.world.StageRenderer
import com.rubdashen.mqthy.world.Staging
import java.util.Locale
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * README §12 — "type four lines, press Run, and watch `√2 · √2` become `2` on screen."
 *
 * The whole of Mqthy, on one screen. The world, where the four lines are watched, is the
 * whole window. Over the left of it is the code panel, where they are typed: the name of
 * their file, the buttons that make the page smaller and bigger, the Run button, the
 * button that closes the panel, and the page. There is nothing else — unless something
 * is wrong, and then there are a few lines under the page to say what. With the panel
 * closed there is only the world, and one round button that brings the panel back.
 *
 * What happens is the [Session]'s business — what a key means, what Run does, whose turn
 * the keyboard is. This is the part that has a window: it lays the screen out, draws it,
 * and turns a key or a point under the mouse into something the session understands.
 */
internal class MqthyScreen(private var program: FileHandle, private val script: Script? = null) : ScreenAdapter() {

    private val viewport = ScreenViewport()
    private val batch = SpriteBatch()
    private val shapes = ShapeRenderer()
    private val fonts = Fonts()
    private val sprites = Sprites()
    private val stage = StageRenderer(batch, shapes, fonts)
    private val editor = EditorPanel(batch, sprites, fonts)

    /** The path of the program's file, when it could not be read at all. */
    private var unreadable: String? = null

    /** That path, for as long as it is why the page is empty: once something is typed, it is beside the point. */
    private val missing: String? get() = unreadable.takeIf { buffer.text.isEmpty() }

    /**
     * Where the zoom is kept from one time the app is opened to the next. Not while a
     * [Script] is working the screen: what it does is neither to depend on what was kept,
     * nor to change it.
     */
    private val preferences: Preferences? = if (script == null) Gdx.app.getPreferences(PREFERENCES) else null

    private val session = Session(read(), Gdx.app.clipboard, preferences?.getFloat(ZOOM, 1f) ?: 1f)

    /** The zoom as it was last kept. */
    private var zoomKept = session.zoom

    // What the drawing below is of, by the names it is easiest read by.
    private val buffer get() = session.buffer
    private val run get() = session.run
    private val editing get() = session.editing
    private val edited get() = session.edited

    /**
     * Seconds since the window opened. Playback can be paused; this cannot, and it is
     * what the figures breathe to (§9.2: idle) and the caret blinks to.
     */
    private var clock = 0f

    /** The world as it was last drawn, and where everything on the screen was. */
    private var scene: Scene? = null
    private var layout = Layout(Scale(0f, 0f), 1f, true, 1, "", null, 1f, 1f, 1f)

    /**
     * Where cut and copied text goes. The system's, unless a [Script] has put its own
     * here so as to leave that one alone.
     */
    var clipboard: Clipboard
        get() = session.clipboard
        set(value) {
            session.clipboard = value
        }

    /** A [Script] holds these down for the length of one of its key presses. */
    var scriptedControl = false
    var scriptedShift = false

    private val control: Boolean
        get() = scriptedControl || CONTROL.any { Gdx.input.isKeyPressed(it) }
    private val shift: Boolean
        get() = scriptedShift || SHIFT.any { Gdx.input.isKeyPressed(it) }

    /** The buttons: those in the panel's bar, and the one that brings a closed panel back. */
    private enum class Button { RUN, PLUS, MINUS, CLOSE, OPEN }

    // What the mouse is doing: stretching a selection, or holding a button down.
    private var selecting = false
    private var pressing: Button? = null
    private var mouseX = 0f
    private var mouseY = 0f
    private var cursor = SystemCursor.Arrow

    private val controls = object : InputAdapter() {
        override fun keyDown(keycode: Int): Boolean = session.keyDown(keycode, control, shift)

        override fun keyUp(keycode: Int): Boolean {
            session.keyUp(keycode)
            return false
        }

        override fun keyTyped(character: Char): Boolean = session.keyTyped(character, control)

        override fun touchDown(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
            if (button != Input.Buttons.LEFT) return false
            point(screenX, screenY)
            press()
            return true
        }

        override fun touchDragged(screenX: Int, screenY: Int, pointer: Int): Boolean {
            point(screenX, screenY)
            if (selecting) session.pointAt(editor.offsetAt(mouseX, mouseY, buffer), extend = true)
            return selecting
        }

        override fun touchUp(screenX: Int, screenY: Int, pointer: Int, button: Int): Boolean {
            selecting = false
            pressing = null
            return false
        }

        override fun mouseMoved(screenX: Int, screenY: Int): Boolean {
            point(screenX, screenY)
            return false
        }

        override fun scrolled(amountX: Float, amountY: Float): Boolean {
            if (!onPage()) return false
            when {
                // With control held, the wheel is the minus and plus buttons: towards you, smaller.
                control && amountY > 0f -> session.zoomOut()
                control && amountY < 0f -> session.zoomIn()
                else -> editor.scroll(round(amountY * WHEEL).toInt(), buffer)
            }
            return true
        }
    }

    /** Where the mouse is, from the bottom-left as everything here is drawn. */
    private fun point(screenX: Int, screenY: Int) {
        mouseX = screenX.toFloat()
        mouseY = viewport.worldHeight - screenY
    }

    /**
     * The cursor that goes with where the mouse is. It is looked to every frame and not
     * only when the mouse moves: a panel can open or close under a mouse that is still.
     */
    private fun aim() {
        val wanted = when {
            buttonAt(mouseX, mouseY) != null -> SystemCursor.Hand
            onPage() -> SystemCursor.Ibeam
            else -> SystemCursor.Arrow
        }
        if (wanted != cursor) {
            cursor = wanted
            Gdx.graphics.setSystemCursor(wanted)
        }
    }

    private fun buttonAt(x: Float, y: Float): Button? = when {
        !layout.open -> Button.OPEN.takeIf { layout.mathy.holds(x, y) }
        layout.run.holds(x, y) -> Button.RUN
        layout.plus.holds(x, y) -> Button.PLUS
        layout.minus.holds(x, y) -> Button.MINUS
        layout.close.holds(x, y) -> Button.CLOSE
        else -> null
    }

    /** The mouse is over the page — which it cannot be while the panel is closed. */
    private fun onPage(): Boolean = layout.open && layout.page.box.holds(mouseX, mouseY)

    /** The mouse button going down, wherever the mouse is. */
    private fun press() {
        val button = buttonAt(mouseX, mouseY)
        when {
            button != null -> {
                pressing = button
                when (button) {
                    Button.RUN -> session.run()
                    Button.PLUS -> session.zoomIn()
                    Button.MINUS -> session.zoomOut()
                    Button.CLOSE -> session.closePanel()
                    Button.OPEN -> session.openPanel()
                }
            }
            onPage() -> {
                selecting = true
                session.pointAt(editor.offsetAt(mouseX, mouseY, buffer), extend = shift)
            }
            // Anywhere that is not the panel is the world.
            !(layout.open && layout.panel.holds(mouseX, mouseY)) -> session.leaveEditor()
        }
    }

    private fun read(): String {
        unreadable = null
        return try {
            program.readString("UTF-8")
        } catch (problem: GdxRuntimeException) {
            unreadable = program.path()
            ""
        }
    }

    /** Puts another program on the page, to wait there for Run. */
    fun open(file: FileHandle) {
        program = file
        session.open(read())
    }

    /** The screen in words, for a [Script] to save beside its picture. */
    fun describe(): String = buildString {
        val newline = Char(10)
        val page = layout.page
        append("program: ").append(program.name()).append(" | ").append(if (edited) "not run as it is" else "run as it is")
        append(" | ").append(Gdx.graphics.framesPerSecond).append(" frames a second").append(newline)
        append("window: ").append(Gdx.graphics.width).append('x').append(Gdx.graphics.height)
        append(" | unit ").append(String.format(Locale.ROOT, "%.3f", layout.unit))
        append(" | type ").append(listOf(fonts.code.size, fonts.name.size, fonts.note.size).joinToString(", "))
        append(" | zoom ").append((session.zoom * 100).roundToInt()).append('%')
        append(" | mouse at ").append(mouseX.toInt()).append(", ").append(mouseY.toInt())
        pressing?.let { append(", holding ").append(it.name.lowercase()).append(" down") }
        append(newline)
        append("layout: panel ").append(if (layout.open) "open" else "closed").append(' ').append(layout.panel)
        append(" | bar ").append(layout.bar).append(" | holder ").append(layout.holder)
        append(" | name ").append(layout.name).append(" | minus ").append(layout.minus)
        append(" | plus ").append(layout.plus).append(" | run ").append(layout.run)
        append(" | close ").append(layout.close).append(" | opener ").append(layout.mathy)
        append(" | page ").append(page.box).append(" | world ").append(layout.world).append(newline)
        append("editor: ").append(if (editing) "editing" else "watching")
        append(" | caret ").append(buffer.lineOf(buffer.caret) + 1).append(':').append(buffer.columnOf(buffer.caret))
        if (buffer.hasSelection) append(" | selected ${buffer.selectionStart}..${buffer.selectionEnd}")
        append(" | from row ").append(editor.view.firstRow + 1)
        append(" | ").append(page.rows).append(" rows of ").append(page.columns).append(" columns")
        append(" | text from ").append(page.textLeft.toInt()).append(", ").append(page.textTop.toInt())
        append(" | cell ").append(page.cell.toInt()).append('x').append(page.line.toInt()).append(newline)
        for (line in 0 until buffer.lineCount) append("  | ").append(buffer.line(line)).append(newline)
        for (line in layout.noticeLines) append("problem: ").append(line).append(newline)
        append(run.describe())
        append(scene?.describe() ?: "")
    }

    override fun show() {
        Gdx.input.inputProcessor = controls
    }

    override fun hide() {
        if (Gdx.input.inputProcessor === controls) Gdx.input.inputProcessor = null
    }

    override fun resize(width: Int, height: Int) {
        // A minimised window reports no size at all; there is nothing to lay out until it is back.
        if (width <= 0 || height <= 0) return
        viewport.update(width, height, true)
    }

    override fun render(delta: Float) {
        // A frame that took far too long — the window was being dragged, the machine was
        // busy — holds playback up for a moment. It must not skip beats nobody got to see.
        val elapsed = script?.before(this, delta) ?: minOf(delta, LONGEST_FRAME)
        clock += elapsed
        session.pass(elapsed, control, shift)
        keepZoom()
        draw()
        script?.after(this)
    }

    /** Keeps the zoom, if it has changed, for the next time the app is opened. */
    private fun keepZoom() {
        val preferences = preferences ?: return
        if (session.zoom == zoomKept) return
        zoomKept = session.zoom
        preferences.putFloat(ZOOM, zoomKept)
        preferences.flush()
    }

    override fun dispose() {
        batch.dispose()
        shapes.dispose()
        fonts.dispose()
        sprites.dispose()
    }

    // ------------------------------------------------------------------------ drawing

    private fun draw() {
        ScreenUtils.clear(Palette.world)
        viewport.apply()
        batch.projectionMatrix = viewport.camera.combined
        shapes.projectionMatrix = viewport.camera.combined

        layout = layout()
        aim()
        drawWorld(layout.world)
        if (layout.open) {
            drawPanel(layout)
            // A beat is lit up on the page only while the text there is the text that was run.
            editor.draw(layout.page, buffer, run.takeUnless { edited }, run.timeline.shown, editing, clock)
            drawBar(layout)
            drawNotice(layout)
        } else {
            drawOpener(layout)
        }
    }

    /**
     * Where everything is, for the window as it is now — with the faces and the drawings
     * made to measure for it, which they are only when the window or the zoom has changed.
     */
    private fun layout(): Layout {
        val scale = Scale(viewport.worldWidth, viewport.worldHeight)
        val zoom = session.zoom
        // The faces first, because the layout counts in their characters; then the
        // drawings, at the sizes the layout gives them.
        fonts.fit(scale.zoomed(zoom).code, scale.name, scale.note)
        val layout = Layout(
            scale, zoom, session.panelOpen, buffer.lineCount, program.name(), problem(),
            fonts.code.cell, fonts.name.cell, fonts.note.cell,
        )
        sprites.fit(layout.drawings)
        // How wide a row of the page is, for the keys that move the caret up and down by rows.
        session.columns = layout.page.columns
        return layout
    }

    /**
     * The panel itself, with nothing on it yet: the bar across its top, the page under
     * that, and along the bottom — when something is wrong — the band that says what.
     * Its four corners are drawings, and what is between them is filled in.
     */
    private fun drawPanel(layout: Layout) {
        val bar = layout.bar
        val notice = layout.notice
        batch.begin()
        batch.draw(sprites.tabLeft, bar.x, bar.y)
        sprites.fill(batch, bar.x + layout.corner, bar.y, bar.width - 2 * layout.corner, bar.height, Palette.bar)
        batch.draw(sprites.tabRight, bar.right - layout.corner, bar.y)

        // The bottom of the panel is the page's, unless what is wrong has taken it.
        if (notice == null) {
            rounded(layout.page.box, layout.foot, sprites.pageLeft, sprites.pageRight, Palette.page)
        } else {
            sprites.fill(batch, layout.page.box, Palette.page)
            rounded(notice, sprites.turned.toFloat(), sprites.barLeft, sprites.barRight, Palette.bar)
        }
        batch.end()
    }

    /** A [box] of one [color] with its two bottom corners rounded off: [foot] is how tall the corners' drawings are. */
    private fun rounded(box: Box, foot: Float, left: TextureRegion, right: TextureRegion, color: Color) {
        val corner = layout.corner
        sprites.fill(batch, box.x, box.y + foot, box.width, box.height - foot, color)
        batch.draw(left, box.x, box.y)
        sprites.fill(batch, box.x + corner, box.y, box.width - 2 * corner, foot, color)
        batch.draw(right, box.right - corner, box.y)
    }

    /** What is on the bar: the file's name in its holder, and the buttons. */
    private fun drawBar(layout: Layout) {
        val holder = layout.holder
        val icon = layout.icon
        batch.begin()

        // The holder's two ends are drawn as they are, and its middle stretched between them.
        batch.draw(sprites.holderLeft, holder.x, holder.y)
        batch.draw(sprites.holderMiddle, holder.x + layout.cap, holder.y, holder.width - 2 * layout.cap, holder.height)
        batch.draw(sprites.holderRight, holder.right - layout.cap, holder.y)
        batch.draw(sprites.icon, icon.x, icon.y)
        fonts.name.drawSmall(batch, layout.name, layout.nameX, holder.y, holder.height, Palette.text)

        drawButton(Button.MINUS, sprites.minus, layout.minusDrawing, available = session.canZoomOut)
        drawButton(Button.PLUS, sprites.plus, layout.plusDrawing, available = session.canZoomIn)
        drawButton(Button.RUN, sprites.run, layout.runDrawing, available = true)
        drawButton(Button.CLOSE, sprites.close, layout.closeDrawing, available = true)
        batch.color = Color.WHITE
        batch.end()
    }

    /** With the panel closed, the one thing over the world: the button that brings the panel back. */
    private fun drawOpener(layout: Layout) {
        batch.begin()
        drawButton(Button.OPEN, sprites.mathy, layout.mathyDrawing, available = true)
        batch.color = Color.WHITE
        batch.end()
    }

    /** A button: dimmed while it is held down, and faded when there is nothing it could do. */
    private fun drawButton(button: Button, drawing: TextureRegion, box: Box, available: Boolean) {
        batch.color = when {
            !available -> Palette.unavailable
            pressing == button -> Palette.pressed
            else -> Color.WHITE
        }
        batch.draw(drawing, box.x, box.y)
    }

    /**
     * What is wrong, if anything is: why the page is empty, or why the last run played
     * nothing. It is the one thing a mistake cannot be found without.
     */
    private fun problem(): String? {
        missing?.let { return "cannot read $it" }
        val error = run.error ?: return null
        return "line ${error.span.line}: ${error.message}"
    }

    /** What is wrong, lettered on its band along the bottom of the panel. */
    private fun drawNotice(layout: Layout) {
        if (layout.notice == null) return
        // Once the text has been changed, what is said is about the text as it was: it
        // stays to be read while the mistake is put right, but no longer in red.
        val ink = if (edited && missing == null) Palette.muted else Palette.undefined.full
        batch.begin()
        layout.noticeLines.forEachIndexed { index, line ->
            val bottom = layout.noticeTop - (index + 1) * layout.noteLine
            fonts.note.draw(batch, line, layout.noticeX, bottom, layout.noteLine, ink)
        }
        batch.end()
    }

    /** §9.1, §9.2 — the world: the cast, wherever this instant of playback puts them. */
    private fun drawWorld(box: Box) {
        scene = null
        if (box.width < 2 * Staging.MARGIN + NARROWEST_STAGE || box.height < LOWEST_STAGE) return
        val staging = Staging(box.width, box.height, fonts.figure.cell, fonts.small.cell)
        scene = Choreographer.scene(run, staging, clock).also { stage.draw(it, staging, box.x, box.y) }
    }

    private companion object {
        /** The most time one frame may move playback on by, in seconds. */
        const val LONGEST_FRAME = 0.1f

        /** How many lines one notch of the mouse wheel moves the page. */
        const val WHEEL = 3f

        /** Where the zoom is kept: the app's preferences, under this name. */
        const val PREFERENCES = "mqthy"
        const val ZOOM = "zoom"

        /** The least the stage can be: two floors, a figure standing on each, and some sky to fall from. */
        const val LOWEST_STAGE = 260f
        const val NARROWEST_STAGE = 200f

        /** The keys that count as control (on a Mac, command) and as shift. */
        val CONTROL = listOf(Input.Keys.CONTROL_LEFT, Input.Keys.CONTROL_RIGHT, Input.Keys.SYM)
        val SHIFT = listOf(Input.Keys.SHIFT_LEFT, Input.Keys.SHIFT_RIGHT)
    }
}
