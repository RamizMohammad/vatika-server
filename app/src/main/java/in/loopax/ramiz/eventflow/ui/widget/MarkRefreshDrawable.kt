package `in`.loopax.ramiz.eventflow.ui.widget

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * EventFlow's own pull-to-refresh picture. As the page is pulled, the mandap mark draws itself stroke by
 * stroke in the venue colour; once released, the mark is whole and a gold arc circles it until the page
 * has loaded.
 *
 * [pull] gives how far the pull has come (0..1), [busy] whether it is refreshing.
 */
class MarkRefreshDrawable(private val pull: () -> Float, private val busy: () -> Boolean) : Drawable() {

    /** The mark on a 64 x 64 grid (same drawing as ic_eventflow_mark). */
    private val mark = Path().apply {
        moveTo(14f, 56f); lineTo(14f, 31f); cubicTo(14f, 19f, 23f, 11f, 32f, 7f); cubicTo(41f, 11f, 50f, 19f, 50f, 31f); lineTo(50f, 56f)
        moveTo(24f, 30f); lineTo(24f, 50f)
        moveTo(24f, 30f); lineTo(40f, 30f)
        moveTo(24f, 40f); cubicTo(28.5f, 36.5f, 31.5f, 43.5f, 37f, 40f)
        moveTo(24f, 50f); lineTo(40f, 50f)
        moveTo(8f, 58.5f); lineTo(56f, 58.5f)
    }
    private val contours: List<Pair<Path, Float>> = run {
        val pm = PathMeasure(mark, false)
        val out = mutableListOf<Pair<Path, Float>>()
        do {
            val seg = Path()
            pm.getSegment(0f, pm.length, seg, true)
            out += seg to pm.length
        } while (pm.nextContour())
        out
    }
    private val total = contours.sumOf { it.second.toDouble() }.toFloat()

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val partial = Path()
    private val arc = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val c = VenueTheme.current
        val size = minOf(b.width(), b.height()).toFloat()
        val markSize = size * 0.50f
        val scale = markSize / 64f
        val refreshing = busy()
        val p = if (refreshing) 1f else pull().coerceIn(0f, 1f)

        canvas.save()
        canvas.translate(b.exactCenterX() - markSize / 2f, b.exactCenterY() - markSize / 2f - size * 0.02f)
        canvas.scale(scale, scale)
        stroke.color = c.primary
        stroke.strokeWidth = 4.4f
        // Draw the mark up to p of its whole length, contour by contour.
        var left = total * p
        for ((path, len) in contours) {
            if (left <= 0f) break
            if (left >= len) {
                canvas.drawPath(path, stroke)
            } else {
                partial.reset()
                PathMeasure(path, false).getSegment(0f, left, partial, true)
                canvas.drawPath(partial, stroke)
            }
            left -= len
        }
        canvas.restore()

        // Around it: a thin track, and a gold arc that grows with the pull and spins while loading.
        val r = size * 0.40f
        arc.set(b.exactCenterX() - r, b.exactCenterY() - r, b.exactCenterX() + r, b.exactCenterY() + r)
        ring.strokeWidth = size * 0.045f
        ring.color = (c.primaryTint and 0x00FFFFFF) or 0x99000000.toInt()
        canvas.drawOval(arc, ring)
        ring.color = c.accent
        if (refreshing) {
            val t = (SystemClock.uptimeMillis() % 1100L) / 1100f
            canvas.drawArc(arc, 360f * t - 90f, 100f, false, ring)
            invalidateSelf() // keep turning while the page loads
        } else if (p > 0f) {
            canvas.drawArc(arc, -90f, 360f * p, false, ring)
        }
    }

    override fun setAlpha(alpha: Int) {
        stroke.alpha = alpha
        ring.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
