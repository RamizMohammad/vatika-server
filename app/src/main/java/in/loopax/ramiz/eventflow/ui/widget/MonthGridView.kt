package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/**
 * A12 month grid. Each day shows up to two thin bars (brand fill = confirmed, gold outline = tentative)
 * and a small rooms count like 8/12. Today has a brand circle. Tap a day for its sheet.
 */
class MonthGridView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {

    data class DayInfo(val confirmed: Int = 0, val tentative: Int = 0, val roomsBooked: Int = 0, val roomsTotal: Int = 0)

    var month: YearMonth = YearMonth.now()
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }
    var today: LocalDate = LocalDate.now()
    var days: Map<LocalDate, DayInfo> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }
    var onDayClick: ((LocalDate) -> Unit)? = null

    private val poppins = ResourcesCompat.getFont(context, R.font.poppins_regular)
    private val poppinsMedium = ResourcesCompat.getFont(context, R.font.poppins_medium)
    private val headPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.color(R.color.ef_ink_3); textSize = context.dp(13f); textAlign = Paint.Align.CENTER; typeface = poppinsMedium
    }
    private val dayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.color(R.color.ef_ink); textSize = context.dp(15f); textAlign = Paint.Align.CENTER; typeface = poppins
        fontFeatureSettings = "tnum"
    }
    private val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.color(R.color.ef_ink_2); textSize = context.dp(11f); textAlign = Paint.Align.CENTER; typeface = poppins
        fontFeatureSettings = "tnum"
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = context.dp(1.5f) }
    private val rect = RectF()
    private val headH = context.dp(28f)
    private val cellH = context.dp(60f)

    private fun firstDow(): DayOfWeek = DayOfWeek.MONDAY
    private fun leading(): Int = (month.atDay(1).dayOfWeek.value - firstDow().value + 7) % 7
    private fun rows(): Int = (leading() + month.lengthOfMonth() + 6) / 7

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (headH + rows() * cellH).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        val cw = width / 7f
        val brand = VenueTheme.current.primary
        val gold = context.color(R.color.ef_accent)
        val locale = if (Language.isHindi()) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
        for (i in 0 until 7) {
            val dow = firstDow().plus(i.toLong())
            canvas.drawText(dow.getDisplayName(TextStyle.NARROW, locale), cw * i + cw / 2, headH * 0.7f, headPaint)
        }
        val lead = leading()
        for (d in 1..month.lengthOfMonth()) {
            val idx = lead + d - 1
            val col = idx % 7
            val row = idx / 7
            val x = cw * col
            val y = headH + cellH * row
            val date = month.atDay(d)
            val info = days[date]
            val cx = x + cw / 2
            val ty = y + context.dp(20f)
            if (date == today) {
                fill.color = brand
                canvas.drawCircle(cx, ty - context.dp(5f), context.dp(14f), fill)
                dayPaint.color = VenueTheme.current.onPrimary
            } else {
                dayPaint.color = context.color(if (date.isBefore(today)) R.color.ef_ink_3 else R.color.ef_ink)
            }
            canvas.drawText(d.toString(), cx, ty, dayPaint)

            // Up to two bars: confirmed first, then tentative.
            val bars = mutableListOf<Boolean>()
            repeat(minOf(info?.confirmed ?: 0, 2)) { bars += true }
            repeat(minOf(info?.tentative ?: 0, 2 - bars.size)) { bars += false }
            val bw = cw * 0.62f
            bars.forEachIndexed { i, confirmed ->
                val by = y + context.dp(32f) + i * context.dp(6f)
                rect.set(cx - bw / 2, by, cx + bw / 2, by + context.dp(4f))
                if (confirmed) {
                    fill.color = brand
                    canvas.drawRoundRect(rect, context.dp(2f), context.dp(2f), fill)
                } else {
                    stroke.color = gold
                    canvas.drawRoundRect(rect, context.dp(2f), context.dp(2f), stroke)
                }
            }
            if (info != null && info.roomsTotal > 0 && info.roomsBooked > 0) {
                canvas.drawText("${info.roomsBooked}/${info.roomsTotal}", cx, y + cellH - context.dp(6f), smallPaint)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.action == MotionEvent.ACTION_DOWN) return true
        if (event.action != MotionEvent.ACTION_UP) return super.onTouchEvent(event)
        if (event.y < headH) return true
        val col = (event.x / (width / 7f)).toInt().coerceIn(0, 6)
        val row = ((event.y - headH) / cellH).toInt()
        val d = row * 7 + col - leading() + 1
        if (d in 1..month.lengthOfMonth()) {
            performClick()
            onDayClick?.invoke(month.atDay(d))
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()
}
