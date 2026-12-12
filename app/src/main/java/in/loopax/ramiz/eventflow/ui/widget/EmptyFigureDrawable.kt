package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * The picture on empty, error and offline pages: EventFlow's own figure instead of a generic line icon.
 * The gold mandap emblem sits in a soft glow of the venue colour with fine gold rings and a few
 * marigold petals, and a small badge in the venue colour says what the page is about (a calendar on
 * Bookings, a ledger on Hisaab, a clipboard on Events ...).
 *
 * Make one with [of], passing the illustration the page used to show; the badge is picked from it.
 */
class EmptyFigureDrawable private constructor(private val ctx: Context, @DrawableRes private val badgeIcon: Int) : Drawable() {

    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val img = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private val badge: Drawable? = if (badgeIcon != 0) ContextCompat.getDrawable(ctx, badgeIcon)?.mutate() else null
    private var paintAlpha = 255

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val c = VenueTheme.current
        val s = minOf(b.width(), b.height()).toFloat()
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()

        // Soft glow of the venue colour.
        glow.shader = RadialGradient(
            cx, cy, s * 0.5f,
            intArrayOf(ColorUtils.setAlphaComponent(c.primary, 0x2E), ColorUtils.setAlphaComponent(c.primary, 0)),
            null, Shader.TileMode.CLAMP,
        )
        glow.alpha = paintAlpha
        canvas.drawCircle(cx, cy, s * 0.5f, glow)

        // Fine gold rings.
        ring.strokeWidth = s * 0.008f
        for ((k, r) in listOf(0.36f, 0.44f).withIndex()) {
            ring.color = ColorUtils.setAlphaComponent(c.accent, ((if (k == 0) 0x66 else 0x33) * paintAlpha / 255))
            canvas.drawCircle(cx, cy, s * r, ring)
        }

        // A few marigold petals floating on the outer ring.
        fill.color = ColorUtils.setAlphaComponent(c.accent, 0xCC * paintAlpha / 255)
        for ((deg, rad) in listOf(200f to 0.022f, 245f to 0.014f, 320f to 0.018f)) {
            val a = Math.toRadians(deg.toDouble())
            canvas.drawCircle(cx + (s * 0.44f * Math.cos(a)).toFloat(), cy + (s * 0.44f * Math.sin(a)).toFloat(), s * rad, fill)
        }

        // The gold mandap emblem.
        val e = emblem(ctx)
        if (e != null) {
            val side = s * 0.66f
            dst.set(cx - side / 2f, cy - side / 2f, cx + side / 2f, cy + side / 2f)
            img.alpha = paintAlpha
            canvas.drawBitmap(e, null, dst, img)
        }

        // The badge: what this page is about.
        if (badge != null) {
            val br = s * 0.15f
            val bx = cx + s * 0.30f
            val by = cy + s * 0.30f
            fill.color = ColorUtils.setAlphaComponent(c.onPrimary, paintAlpha)
            canvas.drawCircle(bx, by, br + s * 0.018f, fill)
            fill.color = ColorUtils.setAlphaComponent(c.primary, paintAlpha)
            canvas.drawCircle(bx, by, br, fill)
            val ir = (br * 0.62f).toInt()
            badge.setBounds(Rect((bx - ir).toInt(), (by - ir).toInt(), (bx + ir).toInt(), (by + ir).toInt()))
            badge.setTint(c.onPrimary)
            badge.alpha = paintAlpha
            badge.draw(canvas)
        }
    }

    override fun getIntrinsicWidth(): Int = (150 * ctx.resources.displayMetrics.density).toInt()

    override fun getIntrinsicHeight(): Int = intrinsicWidth

    override fun setAlpha(alpha: Int) {
        paintAlpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private var emblemBitmap: Bitmap? = null

        private fun emblem(ctx: Context): Bitmap? {
            emblemBitmap?.let { return it }
            return runCatching { BitmapFactory.decodeResource(ctx.resources, R.drawable.emblem_gold) }.getOrNull()?.also { emblemBitmap = it }
        }

        /** The figure for a page that used to show the line illustration [art]. */
        fun of(ctx: Context, @DrawableRes art: Int): EmptyFigureDrawable = EmptyFigureDrawable(ctx.applicationContext, badgeFor(art))

        @DrawableRes
        private fun badgeFor(@DrawableRes art: Int): Int = when (art) {
            R.drawable.ill_calendar -> R.drawable.ic_calendar_month
            R.drawable.ill_ledger -> R.drawable.ic_currency_rupee
            R.drawable.ill_tasks -> R.drawable.ic_task_alt
            R.drawable.ill_people -> R.drawable.ic_groups
            R.drawable.ill_enquiries -> R.drawable.ic_campaign
            R.drawable.ill_photos -> R.drawable.ic_photo_camera
            R.drawable.ill_rooms -> R.drawable.ic_bed
            R.drawable.ill_bell -> R.drawable.ic_notifications
            R.drawable.ill_no_signal -> R.drawable.ic_wifi_off
            R.drawable.ill_lock -> R.drawable.ic_lock
            R.drawable.ill_hourglass -> R.drawable.ic_schedule
            R.drawable.ill_reports -> R.drawable.ic_description
            R.drawable.ill_tent -> R.drawable.ic_celebration
            R.drawable.ill_diya -> R.drawable.ic_lightbulb
            else -> 0
        }
    }
}
