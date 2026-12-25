package com.rubdashen.mqthy.world

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.SpriteBatch
import com.badlogic.gdx.graphics.glutils.HdpiUtils
import com.badlogic.gdx.graphics.glutils.ShapeRenderer
import com.badlogic.gdx.graphics.glutils.ShapeRenderer.ShapeType
import com.badlogic.gdx.math.Matrix4
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * README §9.3 — draws a [Scene]: each figure as the glyph it wears and nothing more, and
 * the marks the beats leave in the air.
 *
 * It decides nothing. Where a figure is, what it wears and how it holds itself all come
 * in as numbers; this turns the numbers into a glyph, turned about its own middle and
 * stood on whichever corner of it is lowest.
 *
 * No floor is drawn, and nothing that lies on one all the time: the owner's world has
 * no line to say where the floor is. A figure standing on nothing that shows, and
 * coming down on it corner first, is what says a floor is there.
 */
internal class StageRenderer(
    private val batch: SpriteBatch,
    private val shapes: ShapeRenderer,
    private val fonts: Fonts,
) {
    private val transform = Matrix4()
    private val ink = Color()

    /** Draws [scene] on the stage whose bottom-left corner is at [left], [bottom]. */
    fun draw(scene: Scene, staging: Staging, left: Float, bottom: Float) {
        val x = left + scene.shake
        val tone = scene.beat?.let { Palette.of(it.event) } ?: Palette.idle

        // A value falls in from above the stage and must not be seen until it is on it.
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST)
        HdpiUtils.glScissor(left.toInt(), bottom.toInt(), staging.width.toInt(), staging.height.toInt())

        // Behind the figures: what a beat leaves lying on the floor for a moment. The floor itself is not drawn.
        beginShapes(x, bottom)
        for (effect in scene.effects) if (!inFront(effect)) mark(effect, tone)
        shapes.end()

        batch.begin()
        batch.transformMatrix = transform.idt().translate(x, bottom, 0f)
        leftOut(scene.arrangement.arenaLeftOut, staging.height)
        leftOut(scene.arrangement.edgeLeftOut, staging.arenaFloor)
        for (pose in scene.poses) caption(pose)
        for (pose in scene.trails) glyph(pose, x, bottom)
        for (pose in scene.poses) glyph(pose, x, bottom)
        batch.end()

        // In front of them: light, and what it throws off.
        beginShapes(x, bottom)
        for (effect in scene.effects) if (inFront(effect)) mark(effect, tone)
        shapes.end()

        batch.begin()
        for (effect in scene.effects) if (effect is Effect.Sign) sign(effect, tone, x, bottom)
        batch.end()

        batch.transformMatrix = transform.idt()
        shapes.transformMatrix = transform
        Gdx.gl.glDisable(GL20.GL_SCISSOR_TEST)
    }

    private fun beginShapes(x: Float, bottom: Float) {
        // The batch switches blending off behind it, so it is asked for afresh each time.
        Gdx.gl.glEnable(GL20.GL_BLEND)
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA)
        shapes.transformMatrix = transform.idt().translate(x, bottom, 0f)
        shapes.begin(ShapeType.Filled)
    }

    // ------------------------------------------------------------------ the stage

    /**
     * A row too long for the stage leaves its earliest figures out (see [Staging]), and
     * says how many. It says so in the top corner of its part of the stage, [top] being
     * where that part ends: the one place a row, however long, does not reach.
     */
    private fun leftOut(count: Int, top: Float) {
        if (count == 0) return
        fonts.small.draw(batch, "$count not shown", Staging.MARGIN, top - NOTE_ROW - 6f, NOTE_ROW, Palette.muted)
    }

    // ------------------------------------------------------------------ a figure

    /**
     * What the figure is: its glyph, squashed, turned about its own middle, and stood on
     * the floor — or held [Pose.lift] off it.
     *
     * A figure is stiff, so one that is tipped stands on a corner. Its middle is put as
     * high as the middle of a box that size is when the box rests on its lowest corner,
     * which is what lets it land corner first and rock flat without ever going into the
     * floor, and what keeps its foot down when it is squashed.
     */
    private fun glyph(pose: Pose, left: Float, bottom: Float) {
        val face = fonts.figure
        val across = pose.scale * (1f + pose.squash) * maxOf(pose.flip, EDGE_ON)
        val up = pose.scale * (1f - pose.squash)
        val wide = maxOf(pose.label.length - SIDE_BEARINGS, 0f) * face.cell * across
        val tall = face.capHeight * up
        val turned = pose.turn * PI.toFloat() / 180f
        val rest = (wide * abs(sin(turned)) + tall * abs(cos(turned))) / 2f
        batch.transformMatrix = transform.idt()
            .translate(left + pose.x, bottom + pose.y + pose.lift + rest, 0f)
            .rotate(0f, 0f, 1f, pose.turn)
            .scale(across, up, 1f)
        face.drawLeaning(batch, pose.label, inkOf(pose, pose.alpha * (1f - 0.3f * pose.ghost)), pose.lean)
    }

    /** The line under it. It stays on the floor whatever the figure is doing above it. */
    private fun caption(pose: Pose) {
        val alpha = pose.alpha * pose.captionAlpha
        if (alpha <= 0.01f) return
        val x = pose.x - fonts.small.width(pose.caption) / 2f
        fonts.small.draw(batch, pose.caption, x, pose.y - Build.CAPTION_DROP, CAPTION_ROW, tint(Palette.muted, alpha))
    }

    /**
     * §9.1, §5: a value is lettered in the text colour and a citizen in its own; a ghost
     * has had the colour go out of it.
     */
    private fun inkOf(pose: Pose, alpha: Float): Color {
        ink.set(Palette.text)
        ink.lerp(Palette.accent, pose.named.coerceIn(0f, 1f))
        ink.lerp(Palette.muted, 0.85f * pose.ghost.coerceIn(0f, 1f))
        ink.a = alpha.coerceIn(0f, 1f)
        return ink
    }

    private fun tint(color: Color, alpha: Float): Color {
        ink.set(color)
        ink.a = alpha.coerceIn(0f, 1f)
        return ink
    }

    // ------------------------------------------------------------------- effects

    /** Light and what it throws off go over the figures; rings and dust lie under them. */
    private fun inFront(effect: Effect): Boolean = when (effect) {
        is Effect.Flash, is Effect.Streak -> true
        is Effect.Speck -> effect.ink != Ink.DUST
        is Effect.Ring, is Effect.Sign -> false
    }

    private fun colorOf(ink: Ink, tone: Tone): Color = when (ink) {
        Ink.BEAT -> tone.full
        Ink.LIGHT -> Color.WHITE
        Ink.DUST -> Palette.muted
    }

    private fun mark(effect: Effect, tone: Tone) {
        shapes.color = tint(colorOf(effect.ink, tone), effect.alpha)
        when (effect) {
            is Effect.Flash -> shapes.circle(effect.x, effect.y, effect.radius, ROUND)
            is Effect.Speck -> shapes.circle(effect.x, effect.y, effect.radius, SPECK)
            is Effect.Streak -> {
                val radians = effect.angle * PI.toFloat() / 180f
                val x = cos(radians) * effect.length / 2f
                val y = sin(radians) * effect.length / 2f
                shapes.rectLine(effect.x - x, effect.y - y, effect.x + x, effect.y + y, effect.thickness)
            }
            is Effect.Ring -> {
                var fromX = effect.x + effect.radius
                var fromY = effect.y
                for (step in 1..ROUND) {
                    val radians = step * 2f * PI.toFloat() / ROUND
                    val toX = effect.x + cos(radians) * effect.radius
                    val toY = effect.y + sin(radians) * effect.radius * effect.flatten
                    shapes.rectLine(fromX, fromY, toX, toY, effect.thickness)
                    fromX = toX
                    fromY = toY
                }
            }
            is Effect.Sign -> Unit // lettering, not a shape: see sign()
        }
    }

    private fun sign(effect: Effect.Sign, tone: Tone, left: Float, bottom: Float) {
        batch.transformMatrix = transform.idt()
            .translate(left + effect.x, bottom + effect.y, 0f)
            .scale(effect.scale, effect.scale, 1f)
        fonts.figure.drawCentred(batch, effect.text, tint(colorOf(effect.ink, tone), effect.alpha))
    }

    private companion object {
        /** How many sides a circle is drawn with: a speck, and anything big enough to show corners. */
        const val SPECK = 12
        const val ROUND = 48

        /** A glyph turned edge-on still has this much of its width, so that it never quite vanishes. */
        const val EDGE_ON = 0.03f

        /** How much narrower than its cells the ink of what a figure wears is: the clear space at either end, in cells. */
        const val SIDE_BEARINGS = 0.3f

        const val CAPTION_ROW = 18f
        const val NOTE_ROW = 18f
    }
}
