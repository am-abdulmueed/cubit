package com.betapix.cubit

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils

/** Who solved it and how, as a shared clip tells it. [rank] is null for a solve that isn't off a board. */
class ClipCard(val name: String, val rank: Int?, val title: String, val mode: String, val info: String, val date: String, val rows: List<Row>, val perfect: String?) {
    class Row(val label: String, val cells: Int, val value: String)
}

/** Draws a [ClipCard] on the clip: a caption over the cube while it plays, and the run's sheet at the end. */
class ClipCardPainter(private val card: ClipCard, private val th: Theme, private val width: Int, private val height: Int) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    private fun box(c: Canvas, l: Float, t: Float, right: Float, b: Float, radius: Float, color: Int) {
        p.color = color; r.set(l, t, right, b); c.drawRoundRect(r, radius, radius, p)
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, face: android.graphics.Typeface, max: Float, align: Paint.Align = Paint.Align.LEFT) {
        p.color = color; p.typeface = face; p.textSize = size; p.textAlign = align
        c.drawText(TextUtils.ellipsize(s, TextPaint(p), max, TextUtils.TruncateAt.END).toString(), x, y, p)
    }

    /** The caption above the cube, as the replay screen words it: "Replay", then who, which cube and the mode. */
    fun caption(c: Canvas) {
        p.color = th.panel; c.drawRect(0f, 0f, width.toFloat(), HEADER.toFloat(), p)
        val max = width - 56f
        text(c, tr("Replay").caps(), 28f, 40f, 24f, th.muted, Fonts.label, max)
        // A long line shrinks to fit before anything is cut off.
        p.typeface = Fonts.body; p.textSize = 34f
        val size = (34f * max / p.measureText(card.title).coerceAtLeast(1f)).coerceIn(24f, 34f)
        text(c, card.title, 28f, 80f, size, th.text, Fonts.body, max)
        text(c, card.mode, 28f, 112f, 24f, th.accent, Fonts.label, max)
    }

    /** When row [row]'s flaps start turning, in ms from the sheet's arrival. */
    private fun startOf(row: Int) = 350L + row * 260L

    /** Steps the flap in cell [i] takes to reach [ch] from blank, as FlapView does. */
    private fun steps(ch: Char) = if (ch == ' ') 0 else FlapView.ABC.indexOf(ch).coerceIn(1, 4)

    private fun padded(row: ClipCard.Row) = row.value.take(row.cells).padStart(row.cells)

    /** The clacks of the sheet's flaps, throttled like [Sfx.flap]. [at] is when the sheet arrives in the clip. */
    fun sounds(at: Long): List<ClipSound> {
        val times = card.rows.flatMapIndexed { row, it ->
            padded(it).flatMapIndexed { i, ch -> (1..steps(ch)).map { k -> startOf(row) + i * 70L + k * FlapView.FLIP } }
        }.sorted()
        val res = intArrayOf(R.raw.sfx_flap_1, R.raw.sfx_flap_2, R.raw.sfx_flap_3, R.raw.sfx_flap_4, R.raw.sfx_flap_5)
        var last = -100L; var n = 0
        return times.mapNotNull { t -> if (t - last < 70) null else { last = t; ClipSound(res[n++ % res.size], at + t, 0.35f) } }
    }

    /** One split-flap tile [ms] after it started turning towards [ch]. */
    private fun tile(c: Canvas, x: Float, y: Float, ch: Char, ms: Long, back: Int, ink: Int) {
        val w = 30f; val h = 48f; val mid = y + h / 2
        box(c, x, y, x + w, y + h, 6f, back)
        val n = steps(ch)
        val k = if (ms < 0) -1 else (ms / FlapView.FLIP).toInt()
        val to = FlapView.ABC.indexOf(ch)
        val shown = when { k < 0 -> ' '; k >= n -> ch; k == 0 -> ' '; else -> FlapView.ABC[to - n + k] }
        c.save()
        // A flap in mid-turn is squashed towards the hinge.
        if (k in 0 until n) { val f = (ms % FlapView.FLIP) / FlapView.FLIP.toFloat(); c.scale(1f, kotlin.math.abs(1f - 2 * f).coerceAtLeast(0.08f), x, mid) }
        text(c, shown.toString(), x + w / 2, mid + 14f, 40f, ink, Fonts.display, w * 2, Paint.Align.CENTER)
        c.restore()
        box(c, x, mid - 1f, x + w, mid + 1f, 0f, 0x6E000000)
    }

    /** The run's sheet over the end of the clip, [ms] after it arrives. */
    fun sheet(c: Canvas, ms: Long) {
        c.drawColor(Color.argb((150 * (ms / 300f).coerceIn(0f, 1f)).toInt(), 0, 0, 0))
        val tall = 210f + card.rows.size * 68f + (if (card.perfect != null) 52f else 0f) + 100f
        val rise = (ms / 320f).coerceIn(0f, 1f)
        val top = height - tall - 24f + (1 - rise) * (1 - rise) * (tall + 24f)
        val left = 24f; val right = width - 24f
        box(c, left, top, right, top + tall, 24f, th.panel)
        val x = left + 40f; val end = right - 40f
        text(c, card.name, x, top + 76f, 56f, th.text, Fonts.display, end - x - 130f)
        card.rank?.let { rank ->
            val s = "#${rank.coerceAtMost(99)}".padStart(3)
            val gold = rank <= 3
            s.forEachIndexed { i, ch -> tile(c, end - (3 - i) * 35f + 5f, top + 34f, ch, ms - 200L - i * 70L, if (gold) th.accent else th.tile, if (gold) th.onAccent else th.text) }
        }
        text(c, card.info, x, top + 120f, 26f, th.accent, Fonts.label, end - x)
        text(c, card.date, x, top + 158f, 24f, th.muted, Fonts.body, end - x)
        var y = top + 182f
        card.rows.forEachIndexed { row, it ->
            text(c, it.label.caps(), x, y + 34f, 28f, th.muted, Fonts.label, 300f)
            val value = padded(it)
            value.forEachIndexed { i, ch -> tile(c, end - (value.length - i) * 35f + 5f, y, ch, ms - startOf(row) - i * 70L, th.tile, th.text) }
            y += 68f
        }
        card.perfect?.let { text(c, it.caps(), x, y + 30f, 28f, th.accent, Fonts.label, end - x); y += 52f }
        val mid = width / 2f
        text(c, "Can you beat this?", mid, y + 48f, 38f, th.text, Fonts.display, end - x, Paint.Align.CENTER)
        text(c, Links.WEB.removePrefix("https://"), mid, y + 82f, 24f, th.accent, Fonts.label, end - x, Paint.Align.CENTER)
    }

    companion object {
        /** Height of the caption's strip above the cube. */
        const val HEADER = 128
    }
}
