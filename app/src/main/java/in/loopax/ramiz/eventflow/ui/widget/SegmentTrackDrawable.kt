package `in`.loopax.ramiz.eventflow.ui.widget

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * Background of the segmented control: the rounded track and the white pill under the chosen option.
 * [position] is the option index as a float, so the pill can slide smoothly between options.
 */
class SegmentTrackDrawable(
    trackColor: Int,
    pillColor: Int,
    edgeColor: Int,
    private val count: Int,
    private val pad: Float,
    private val trackRadius: Float,
    private val pillRadius: Float,
) : Drawable() {

    var position: Float = 0f
        set(value) {
            field = value
            invalidateSelf()
        }

    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = pillColor }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = edgeColor
        style = Paint.Style.STROKE
        strokeWidth = pad / 4f
    }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x12000000 }
    private val rect = RectF()

    override fun draw(canvas: Canvas) {
        val b = bounds
        rect.set(b)
        canvas.drawRoundRect(rect, trackRadius, trackRadius, track)
        val cell = (b.width() - pad * 2) / count
        val left = b.left + pad + cell * position
        // A faint drop under the pill so it reads as lifted.
        rect.set(left, b.top + pad + pad / 2f, left + cell, b.bottom - pad + pad / 2f)
        canvas.drawRoundRect(rect, pillRadius, pillRadius, shadow)
        rect.set(left, b.top + pad, left + cell, b.bottom - pad)
        canvas.drawRoundRect(rect, pillRadius, pillRadius, pill)
        canvas.drawRoundRect(rect, pillRadius, pillRadius, edge)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
