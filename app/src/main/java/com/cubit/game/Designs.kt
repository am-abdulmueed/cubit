package com.betapix.cubit

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.cos
import kotlin.math.sin

/** The designs sold in the shop: a board pattern, an arrow finish and what bursts out when an arrow gets free. */
enum class Design(val kind: Int, val style: Int, val title: String, val about: String, val price: Int, val color: Int = 0) {
    CLASSIC_BOARD(0, 0, "Classic board", "The clean original.", 0),
    GRID(0, 1, "Circuit grid", "Fine cyan lines, with bubbles to match.", 400, 0xFF35E0FF.toInt()),
    STRIPES(0, 2, "Gold stripes", "Slanted gold bands, with gold bubbles.", 600, 0xFFFFC533.toInt()),
    CHECKER(0, 3, "Violet checker", "A modern checked board, with violet bubbles.", 800, 0xFFA66BFF.toInt()),
    CLASSIC_ARROW(1, 0, "Classic arrows", "The clean original.", 0),
    NEON(1, 1, "Neon glow", "A soft halo round every arrow.", 500),
    OUTLINE(1, 2, "Bold outline", "A white rim that stands out on any board.", 500),
    BUBBLES(2, 0, "Bubbles", "The original pop.", 0),
    STARS(2, 1, "Stars", "Freed arrows burst into stars.", 300),
    SQUARES(2, 2, "Pixels", "A blocky, retro burst.", 300),
    RINGS(2, 3, "Rings", "Hollow ripples when an arrow gets away.", 450);

    companion object {
        val KINDS = listOf("Boards", "Arrows", "Free animation")

        /** One particle of [style] at ([x], [y]), [r] big. Shared by the game and the shop's preview. */
        fun pop(c: Canvas, p: Paint, style: Int, x: Float, y: Float, r: Float) {
            when (style) {
                1 -> {
                    val path = Path()
                    for (i in 0 until 10) {
                        val a = i * Math.PI.toFloat() / 5 - 1.5708f; val d = r * if (i % 2 == 0) 1.8f else 0.7f
                        if (i == 0) path.moveTo(x + d * cos(a), y + d * sin(a)) else path.lineTo(x + d * cos(a), y + d * sin(a))
                    }
                    path.close(); c.drawPath(path, p)
                }
                2 -> c.drawRect(x - r, y - r, x + r, y + r, p)
                3 -> { val was = p.style; p.style = Paint.Style.STROKE; p.strokeWidth = r * 0.5f; c.drawCircle(x, y, r * 1.3f, p); p.style = was }
                else -> c.drawCircle(x, y, r, p)
            }
        }
    }
}

/** A small moving picture of a design: a little cube in the theme's colours, an arrow leaving its top, and the burst. */
class DesignPreview(ctx: Context, private val d: Design, private val face: Int, private val ink: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val m = android.graphics.Matrix()
    private val path = Path()

    private fun shade(c: Int, k: Float) = android.graphics.Color.rgb((android.graphics.Color.red(c) * k).toInt().coerceAtMost(255),
        (android.graphics.Color.green(c) * k).toInt().coerceAtMost(255), (android.graphics.Color.blue(c) * k).toInt().coerceAtMost(255))

    /** Draws on one side of the cube as a flat 100×100 square: corner (ox, oy), edges (ux, uy) and (vx, vy). */
    private fun side(c: Canvas, ox: Float, oy: Float, ux: Float, uy: Float, vx: Float, vy: Float, k: Float, draw: () -> Unit) {
        m.setValues(floatArrayOf(ux / 100, vx / 100, ox, uy / 100, vy / 100, oy, 0f, 0f, 1f))
        c.save(); c.concat(m)
        p.style = Paint.Style.FILL; p.color = shade(face, k); c.drawRoundRect(1f, 1f, 99f, 99f, 7f, 7f, p)
        pattern(c); draw()
        c.restore()
    }

    private fun pattern(c: Canvas) {
        if (d.kind != 0 || d.style == 0) return
        p.color = d.color; p.alpha = 120
        if (d.style == 3) {
            p.style = Paint.Style.FILL; p.alpha = 90
            for (i in 0 until 16) if ((i / 4 + i % 4) % 2 == 0) c.drawRect(i % 4 * 25f, i / 4 * 25f, i % 4 * 25f + 25f, i / 4 * 25f + 25f, p)
            return
        }
        p.style = Paint.Style.STROKE; p.strokeWidth = if (d.style == 2) 9f else 2f
        c.save(); c.clipRect(1f, 1f, 99f, 99f)
        for (i in 1..3) {
            val x = i * 25f
            if (d.style == 1) { c.drawLine(x, 0f, x, 100f, p); c.drawLine(0f, x, 100f, x, p) }
            else c.drawLine(x * 2 - 100f, 100f, x * 2, 0f, p)
        }
        c.restore()
    }

    /** An arrow pointing right with its head at ([x], [y]), in the finish being previewed. */
    private fun arrow(c: Canvas, x: Float, y: Float, long: Float) {
        path.reset(); path.moveTo(x - long, y); path.lineTo(x, y); path.moveTo(x - 13f, y - 13f); path.lineTo(x, y); path.lineTo(x - 13f, y + 13f)
        p.style = Paint.Style.STROKE
        if (d == Design.NEON) { p.color = ink; p.alpha = 45; p.strokeWidth = 30f; c.drawPath(path, p); p.alpha = 80; p.strokeWidth = 19f; c.drawPath(path, p) }
        if (d == Design.OUTLINE) { p.color = android.graphics.Color.WHITE; p.strokeWidth = 18f; c.drawPath(path, p) }
        p.color = if (d == Design.OUTLINE) shade(face, 0.35f) else ink; p.strokeWidth = 8f; c.drawPath(path, p)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val t = (System.currentTimeMillis() % 2000) / 2000f
        val r = minOf(w, h) * 0.43f; val dx = r * 0.866f
        val x = w / 2; val y = h / 2
        // The arrow waits, then shoots off the top face.
        val go = ((t - 0.3f) / 0.4f).coerceIn(0f, 1f)
        side(c, x - dx, y - r / 2, dx, r / 2, 0f, r, 0.85f) { arrow(c, 72f, 50f, 44f) }
        side(c, x, y, dx, -r / 2, 0f, r, 0.65f) { arrow(c, 70f, 62f, 40f) }
        side(c, x - dx, y - r / 2, dx, -r / 2, dx, r / 2, 1.2f) {
            c.save(); c.clipRect(0f, 0f, 100f, 100f); if (t < 0.85f) arrow(c, 68f + go * go * 110f, 50f, 40f); c.restore()
        }
        val pop = ((t - 0.5f) / 0.45f).coerceIn(0f, 1f)
        if (pop > 0f && pop < 1f) {
            p.style = Paint.Style.FILL; p.color = if (d.color != 0) d.color else ink; p.alpha = (255 * (1 - pop)).toInt()
            for (i in 0 until 7) {
                val a = i * 0.9f; val far = r * (0.15f + 0.55f * pop)
                Design.pop(c, p, if (d.kind == 2) d.style else 0, x + dx * 0.4f + cos(a) * far, y - r * 0.55f + sin(a) * far, r * 0.09f * (1.3f - pop * 0.6f))
            }
        }
        postInvalidateDelayed(32)
    }
}
