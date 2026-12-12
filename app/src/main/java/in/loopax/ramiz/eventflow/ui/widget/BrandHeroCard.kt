package `in`.loopax.ramiz.eventflow.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.card.MaterialCardView
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.ui.motion.Motion
import `in`.loopax.ramiz.eventflow.ui.theme.BrandColors

/**
 * The one hero card a screen may have (money on Home, the event on the family app). It wears the venue
 * colour as a rich diagonal gradient with a soft light in the top corner, fine concentric rings in the
 * bottom corner (like ripples on water, or a mandala) and a brand-coloured shadow. A slow sheen of light
 * passes over it once when it first appears.
 *
 * Every text and icon inside turns to the readable 'on brand' colour. Give a child the tag "secondary"
 * for the softer line, or "keep" to leave its colour alone.
 */
class BrandHeroCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle,
) : MaterialCardView(context, attrs, defStyleAttr) {

    private val binding = BrandBinding(this) { paint(it) }
    private var colors: BrandColors? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1f)
    }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val box = RectF()

    /** 0..1 while the sheen passes, -1 when it is not showing. */
    private var sheenAt = -1f
    private var sheenAnim: ValueAnimator? = null
    private var sheenPlayed = false

    private fun paint(c: BrandColors) {
        colors = c
        setCardBackgroundColor(c.primary)
        strokeWidth = 0
        cardElevation = context.dp(6f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // The shadow takes the brand colour, so the card glows rather than sits on grey.
            outlineSpotShadowColor = c.primary
            outlineAmbientShadowColor = ColorUtils.setAlphaComponent(c.primary, 0x80)
        }
        buildShaders()
        tint(this, c)
        invalidate()
    }

    private fun tint(group: ViewGroup, c: BrandColors) {
        for (i in 0 until group.childCount) {
            val v: View = group.getChildAt(i)
            if (v.tag == "keep") continue
            val color = if (v.tag == "secondary") ColorUtils.setAlphaComponent(c.onPrimary, 0xCC) else c.onPrimary
            when (v) {
                is BrandButton -> Unit
                is TextView -> v.setTextColor(color)
                is ImageView -> v.imageTintList = ColorStateList.valueOf(color)
                is ViewGroup -> tint(v, c)
            }
        }
    }

    /** Call after adding views in code so they get the on-brand colour too. */
    fun repaint() {
        colors?.let { paint(it) }
    }

    /** Pass the sheen of light over the card again (for example after the amounts change). */
    fun shine(delayMs: Long = 0) {
        if (!Motion.enabled || width == 0) return
        sheenAnim?.cancel()
        sheenAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            startDelay = delayMs
            duration = 1300
            interpolator = Motion.EASE
            addUpdateListener {
                sheenAt = it.animatedValue as Float
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    sheenAt = -1f
                    invalidate()
                }
            })
            start()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        buildShaders()
        if (!sheenPlayed && w > 0 && h > 0 && isShown) {
            sheenPlayed = true
            shine(delayMs = 500)
        }
    }

    private fun buildShaders() {
        val c = colors ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val light = ColorUtils.blendARGB(c.primary, Color.WHITE, 0.16f)
        val deep = ColorUtils.blendARGB(c.primary, Color.BLACK, 0.30f)
        fill.shader = LinearGradient(0f, 0f, w, h, intArrayOf(light, c.primary, deep), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        val white = Color.WHITE
        glow.shader = RadialGradient(
            w * 0.9f, -h * 0.15f, maxOf(w, h) * 0.8f,
            intArrayOf(ColorUtils.setAlphaComponent(white, 0x40), ColorUtils.setAlphaComponent(white, 0x00)),
            null, Shader.TileMode.CLAMP,
        )
        box.set(0f, 0f, w, h)
        clip.reset()
        clip.addRoundRect(box, radius, radius, Path.Direction.CW)
    }

    override fun dispatchDraw(canvas: Canvas) {
        val c = colors
        if (c != null && width > 0 && height > 0 && fill.shader != null) {
            val w = width.toFloat()
            val h = height.toFloat()
            val save = canvas.save()
            canvas.clipPath(clip)
            canvas.drawRect(box, fill)

            // Fine concentric rings from the bottom-right corner, fading as they grow.
            val cx = w * 0.98f
            val cy = h * 1.05f
            val maxR = maxOf(w, h) * 0.95f
            val step = context.dp(20f)
            var r = context.dp(34f)
            while (r < maxR) {
                val fade = 1f - r / maxR
                ring.color = ColorUtils.setAlphaComponent(c.onPrimary, (0x48 * fade).toInt().coerceIn(6, 0x48))
                canvas.drawCircle(cx, cy, r, ring)
                r += step
            }
            // A soft light from the top-right.
            canvas.drawRect(box, glow)

            // The passing sheen: a narrow diagonal band of light.
            if (sheenAt >= 0f) {
                val x = -w * 0.4f + w * 1.8f * sheenAt
                val band = w * 0.22f
                sheen.shader = LinearGradient(
                    x - band, 0f, x + band, h * 0.35f,
                    intArrayOf(0x00FFFFFF, 0x33FFFFFF, 0x00FFFFFF),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(box, sheen)
            }
            canvas.restoreToCount(save)
        }
        super.dispatchDraw(canvas)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        binding.attach()
    }

    override fun onDetachedFromWindow() {
        sheenAnim?.cancel()
        sheenAnim = null
        binding.detach()
        super.onDetachedFromWindow()
    }
}
