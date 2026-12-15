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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * README §9.3 — draws a [Scene]: "the variable's name (or rendered value) as a glyph
 * with limbs", and the marks the beats leave in the air.
 *
 * It decides nothing. Where a figure is, what it wears and how it holds itself all come
 * in as numbers; this turns the numbers into a body, two arms and two legs. A figure is
 * built outwards from the middle of its glyph, so that turning and squashing it carries
 * its limbs along, and its feet are the one thing that knows where the floor is.
 */
internal class StageRenderer(
    private val batch: SpriteBatch,
    private val shapes: ShapeRenderer,
    private val fonts: Fonts,
) {
    private val transform = Matrix4()
    private val ink = Color()

    // The body of the figure being drawn, measured once and used for its limbs and its glyph.
    private var middleX = 0f
    private var middleY = 0f
    private var halfWide = 0f
    private var tall = 0f
    private var cosTurn = 1f
    private var sinTurn = 0f

    /** Draws [scene] on the stage whose bottom-left corner is at [left], [bottom]. */
    fun draw(scene: Scene, staging: Staging, left: Float, bottom: Float) {
        val x = left + scene.shake
        val tone = scene.beat?.let { Palette.of(it.event) } ?: Palette.idle
        val subject = scene.beat?.subject

        // A value falls in from above the stage and must not be seen until it is on it.
        Gdx.gl.glEnable(GL20.GL_SCISSOR_TEST)
        HdpiUtils.glScissor(left.toInt(), bottom.toInt(), staging.width.toInt(), staging.height.toInt())

        // Behind the figures: the floors, and whatever lies on them. A stage with nobody on
        // it is left dark — there are floors only once there is someone to stand on them.
        beginShapes(x, bottom)
        if (scene.poses.isNotEmpty()) floors(staging)
        for (pose in scene.poses) if (pose.id == subject) spotlight(pose, staging, tone)
        for (effect in scene.effects) if (!inFront(effect)) mark(effect, tone)
        for (pose in scene.trails) limbs(pose, staging)
        for (pose in scene.poses) limbs(pose, staging)
        shapes.end()

        batch.begin()
        batch.transformMatrix = transform.idt().translate(x, bottom, 0f)
        leftOut(scene.arrangement.arenaLeftOut, staging.height)
        leftOut(scene.arrangement.edgeLeftOut, staging.arenaFloor)
        for (pose in scene.poses) caption(pose)
        for (pose in scene.trails) glyph(pose, staging, x, bottom)
        for (pose in scene.poses) glyph(pose, staging, x, bottom)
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

    private fun floors(staging: Staging) {
        val width = staging.width - 2 * Staging.MARGIN
        shapes.color = Palette.floor
        shapes.rect(Staging.MARGIN, staging.arenaFloor - 2f, width, 2f)
        shapes.color = tint(Palette.floor, 0.6f)
        shapes.rect(Staging.MARGIN, staging.edgeFloor - 1f, width, 1f)
    }

    /**
     * A row too long for the stage leaves its earliest figures out (see [Staging]), and
     * says how many. It says so in the top corner of its part of the stage, [top] being
     * where that part ends: the one place a row, however long, does not reach.
     */
    private fun leftOut(count: Int, top: Float) {
        if (count == 0) return
        fonts.small.draw(batch, "$count not shown", Staging.MARGIN, top - NOTE_ROW - 6f, NOTE_ROW, Palette.muted)
    }

    /** The floor under the figure a beat is about, lit in that beat's colour. */
    private fun spotlight(pose: Pose, staging: Staging, tone: Tone) {
        measure(pose, staging)
        // The higher it is, the smaller and fainter the pool of light under it.
        val near = 1f / (1f + pose.lift / (60f * pose.scale))
        val width = (halfWide * 2f + 26f * pose.scale) * near
        val height = 9f * pose.scale * near
        shapes.color = tint(tone.full, 0.3f * pose.alpha * near)
        shapes.ellipse(pose.x - width / 2f, pose.y - height / 2f - 1f, width, height)
    }

    // ------------------------------------------------------------------ a figure

    /** Works out where the body of [pose] is: its middle, its size, and how far round it is turned. */
    private fun measure(pose: Pose, staging: Staging) {
        val scale = pose.scale
        val cells = maxOf(pose.label.length, 1)
        halfWide = maxOf(cells * staging.cell * scale * (1f + pose.squash) * pose.flip / 2f, 5f * scale)
        tall = Build.BODY * scale * (1f - pose.squash)

        // On the floor, being squashed comes out of the legs: the knees bend and the body sinks.
        val bend = (pose.squash * 2.2f).coerceIn(0f, 0.7f) * (1f - airborne(pose))
        val legs = Build.LEG * scale * (1f - pose.ghost) * (1f - bend)
        middleX = pose.x
        middleY = pose.y + pose.lift + legs + tall / 2f

        val radians = pose.turn * PI.toFloat() / 180f
        cosTurn = cos(radians)
        sinTurn = sin(radians)
    }

    /** How far off the floor [pose] has got, from `0` standing on it to `1` clear of it. */
    private fun airborne(pose: Pose): Float = (pose.lift / (8f * pose.scale)).coerceIn(0f, 1f)

    // A point given from the middle of the body, turned with it, as a place on the stage.
    private fun acrossX(x: Float, y: Float): Float = middleX + x * cosTurn - y * sinTurn
    private fun acrossY(x: Float, y: Float): Float = middleY + x * sinTurn + y * cosTurn

    private fun limbs(pose: Pose, staging: Staging) {
        measure(pose, staging)
        val scale = pose.scale
        val thick = maxOf(1.6f, Build.LIMB * scale)
        val visible = pose.alpha * (1f - 0.3f * pose.ghost)
        shapes.color = inkOf(pose, visible)

        for (side in SIDES) {
            // An arm, from the edge of the glyph: hanging just clear of the body, up to thrown overhead.
            val raised = (if (side < 0) pose.armLeft else pose.armRight).coerceIn(-0.1f, 1.1f)
            val angle = (20f + 144f * raised) * PI.toFloat() / 180f
            val reach = Build.ARM * scale
            val shoulderX = side * (halfWide + 0.07f * Build.BODY * scale)
            val shoulderY = tall * 0.1f
            val handX = shoulderX + side * sin(angle) * reach
            val handY = shoulderY - cos(angle) * reach
            arm(shoulderX, shoulderY, handX, handY, thick)
        }

        // §5: a ghost has no legs to stand on.
        val solid = 1f - pose.ghost
        if (solid < 0.05f) return
        shapes.color = inkOf(pose, visible * solid)
        val air = airborne(pose)
        for (side in SIDES) {
            val hipX = side * minOf(halfWide * 0.55f, 0.24f * Build.BODY * scale)
            val hipY = -tall / 2f
            val fromX = acrossX(hipX, hipY)
            val fromY = acrossY(hipX, hipY)
            // A foot stays planted on the floor until the figure is clear of it, and then hangs.
            val hangX = hipX + side * 1.5f * scale
            val hangY = hipY - Build.LEG * scale * 0.82f
            val toX = Ease.lerp(pose.x + hipX + side * 2f * scale, acrossX(hangX, hangY), air)
            val toY = Ease.lerp(pose.y, acrossY(hangX, hangY), air)
            leg(fromX, fromY, toX, toY, Build.LEG * scale * 0.5f, side, thick)
        }
    }

    /** An arm and its hand: one straight limb with a round end, given from the middle of the body. */
    private fun arm(shoulderX: Float, shoulderY: Float, handX: Float, handY: Float, thick: Float) {
        val fromX = acrossX(shoulderX, shoulderY)
        val fromY = acrossY(shoulderX, shoulderY)
        val toX = acrossX(handX, handY)
        val toY = acrossY(handX, handY)
        shapes.rectLine(fromX, fromY, toX, toY, thick)
        shapes.circle(fromX, fromY, thick / 2f, JOINT)
        shapes.circle(toX, toY, thick * 0.95f, JOINT)
    }

    /**
     * A leg from hip to foot, in two halves each [half] long. When hip and foot are
     * closer than the leg is long, the knee goes out to the side to take up the slack.
     */
    private fun leg(hipX: Float, hipY: Float, footX: Float, footY: Float, half: Float, side: Int, thick: Float) {
        val dx = footX - hipX
        val dy = footY - hipY
        val distance = sqrt(dx * dx + dy * dy)
        var kneeX = (hipX + footX) / 2f
        var kneeY = (hipY + footY) / 2f
        if (distance > 0.001f && distance < 2f * half) {
            val out = sqrt(half * half - distance * distance / 4f)
            // Square to the leg, on whichever side is away from the body.
            var outX = -dy / distance
            var outY = dx / distance
            if (outX * side < 0f) {
                outX = -outX
                outY = -outY
            }
            kneeX += outX * out
            kneeY += outY * out
        }
        shapes.rectLine(hipX, hipY, kneeX, kneeY, thick)
        shapes.rectLine(kneeX, kneeY, footX, footY, thick)
        shapes.circle(hipX, hipY, thick / 2f, JOINT)
        shapes.circle(kneeX, kneeY, thick / 2f, JOINT)
        shapes.circle(footX, footY, thick * 0.95f, JOINT)
    }

    /** What the figure wears, moved, turned and squashed with its body. */
    private fun glyph(pose: Pose, staging: Staging, left: Float, bottom: Float) {
        measure(pose, staging)
        val wide = pose.scale * (1f + pose.squash) * maxOf(pose.flip, EDGE_ON)
        val high = pose.scale * (1f - pose.squash)
        batch.transformMatrix = transform.idt()
            .translate(left + middleX, bottom + middleY, 0f)
            .rotate(0f, 0f, 1f, pose.turn)
            .scale(wide, high, 1f)
        fonts.figure.drawCentred(batch, pose.label, inkOf(pose, pose.alpha * (1f - 0.3f * pose.ghost)))
    }

    /** The line under its feet. It stays on the floor whatever the figure is doing above it. */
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
            is Effect.Speck -> shapes.circle(effect.x, effect.y, effect.radius, JOINT)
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
        val SIDES = intArrayOf(-1, 1)

        /** How many sides a circle is drawn with: a small joint, and anything big enough to show corners. */
        const val JOINT = 12
        const val ROUND = 48

        /** A glyph turned edge-on still has this much of its width, so that it never quite vanishes. */
        const val EDGE_ON = 0.03f

        const val CAPTION_ROW = 18f
        const val NOTE_ROW = 18f
    }
}
