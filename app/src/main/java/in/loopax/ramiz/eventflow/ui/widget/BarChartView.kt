package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.res.ResourcesCompat
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import java.math.BigDecimal

/**
 * A46 report preview: a quiet bar chart. One bar per label in the venue colour, or two side by side
 * (money in green, money out red) when [second] values are given. Labels under the bars; no grid.
 */
class BarChartView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    data class Item(val label: String, val value: BigDecimal, val second: BigDecimal? = null)

    var items: List<Item> = emptyList()
        set(value) {
            field = value
            contentDescription = value.joinToString(", ") { "${it.label} ${it.value.toPlainString()}" }
            invalidate()
        }

    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.color(R.color.ef_ink_3)
        textSize = context.dp(10f)
        textAlign = Paint.Align.CENTER
        typeface = ResourcesCompat.getFont(context, R.font.poppins_regular)
    }
    private val base = Paint().apply { color = context.color(R.color.ef_hairline); strokeWidth = context.dp(1f) }
    private val rect = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dp(160f).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        if (items.isEmpty()) return
        val labelH = context.dp(18f)
        val chartH = height - labelH
        val max = items.maxOf { maxOf(it.value.abs(), it.second?.abs() ?: BigDecimal.ZERO) }.toFloat().takeIf { it > 0f } ?: 1f
        val slot = width.toFloat() / items.size
        val twin = items.any { it.second != null }
        val bw = (slot * if (twin) 0.32f else 0.5f).coerceAtMost(context.dp(28f))
        val r = context.dp(3f)
        val brand = VenueTheme.current.primary
        val inColor = context.color(R.color.ef_money_received)
        val outColor = context.color(R.color.ef_money_paid_out)
        canvas.drawLine(0f, chartH, width.toFloat(), chartH, base)
        items.forEachIndexed { i, it ->
            val cx = slot * i + slot / 2
            fun draw(v: BigDecimal, left: Float, colorInt: Int) {
                val h = (v.abs().toFloat() / max) * (chartH - context.dp(6f))
                rect.set(left, chartH - h, left + bw, chartH)
                bar.color = if (v.signum() < 0) outColor else colorInt
                canvas.drawRoundRect(rect, r, r, bar)
            }
            if (twin) {
                draw(it.value, cx - bw - context.dp(1f), inColor)
                draw(it.second ?: BigDecimal.ZERO, cx + context.dp(1f), outColor)
            } else {
                draw(it.value, cx - bw / 2, brand)
            }
            // Thin out labels when there are many (days of a month).
            val step = when {
                items.size > 20 -> 5
                items.size > 12 -> 2
                else -> 1
            }
            if (i % step == 0) canvas.drawText(it.label.take(10), cx, height - context.dp(4f), label)
        }
    }
}
