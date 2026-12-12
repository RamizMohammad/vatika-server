package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.ColorUtils
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * The page ground: warm ivory with two very soft pools of light at the top, one in the venue colour
 * (top right) and one in the accent gold (upper left). Only the top of a long page is lit, so lists stay
 * calm. The light fades in from nothing over the first ~96dp, so there is no seam under the top bar.
 * Follows the current venue colours.
 */
class AuraDrawable(context: Context) : Drawable() {

    private val base = Paint().apply { color = context.color(R.color.ef_background) }
    private val fadeIn = 96f * context.resources.displayMetrics.density
    private val brandGlow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val accentGlow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var builtFor = 0
    private var builtWidth = -1

    private fun build() {
        val c = VenueTheme.current
        val b = bounds
        val w = b.width().toFloat()
        if (w <= 0f) return
        val brand = RadialGradient(
            b.left + w * 0.95f, b.top + w * 0.12f, w * 0.95f,
            intArrayOf(ColorUtils.setAlphaComponent(c.primary, 0x22), ColorUtils.setAlphaComponent(c.primary, 0)),
            null, Shader.TileMode.CLAMP,
        )
        val accent = RadialGradient(
            b.left + w * 0.02f, b.top + w * 0.34f, w * 0.75f,
            intArrayOf(ColorUtils.setAlphaComponent(c.accent, 0x1E), ColorUtils.setAlphaComponent(c.accent, 0)),
            null, Shader.TileMode.CLAMP,
        )
        brandGlow.shader = ComposeShader(brand, ramp(), PorterDuff.Mode.DST_IN)
        accentGlow.shader = ComposeShader(accent, ramp(), PorterDuff.Mode.DST_IN)
        builtFor = key()
        builtWidth = b.width()
    }

    /** Transparent at the top edge, opaque from [fadeIn] down: masks the glows so they rise softly. */
    private fun ramp(): LinearGradient = LinearGradient(
        0f, bounds.top.toFloat(), 0f, bounds.top + fadeIn,
        0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP,
    )

    private fun key(): Int {
        val c = VenueTheme.current
        return c.primary * 31 + c.accent
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        build()
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (key() != builtFor || b.width() != builtWidth) build()
        canvas.drawRect(b, base)
        val w = b.width().toFloat()
        // The glows are only as tall as they need to be.
        val bottom = minOf(b.bottom.toFloat(), b.top + w * 1.2f)
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), bottom, accentGlow)
        canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), bottom, brandGlow)
    }

    override fun setAlpha(alpha: Int) = Unit

    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
