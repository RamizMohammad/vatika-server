package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import androidx.core.content.withStyledAttributes
import androidx.core.graphics.ColorUtils
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec
import com.google.android.material.progressindicator.IndeterminateDrawable
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.ui.theme.BrandColors

/**
 * A MaterialButton that wears the venue's colour (or indigo on entry screens, saffron in the worker app).
 * Use efRole="main" for the one full-width main action at the bottom of a screen.
 */
class BrandButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialButtonStyle,
) : MaterialButton(context, attrs, defStyleAttr) {

    enum class Role { MAIN, OUTLINE, TEXT }

    var role: Role = Role.MAIN
        set(value) {
            field = value
            paint(lastColors ?: return)
        }

    private var lastColors: BrandColors? = null
    private var iconBeforeLoading: android.graphics.drawable.Drawable? = null

    /** Shows a small spinner in place of the icon and ignores taps until set back to false. */
    var loading: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                iconBeforeLoading = icon
                val spec = CircularProgressIndicatorSpec(context, null).apply {
                    indicatorSize = (20 * resources.displayMetrics.density).toInt()
                    trackThickness = (2 * resources.displayMetrics.density).toInt()
                    indicatorColors = intArrayOf(currentTextColor)
                }
                icon = IndeterminateDrawable.createCircularDrawable(context, spec).also { it.start() }
                isClickable = false
            } else {
                icon = iconBeforeLoading
                isClickable = true
            }
        }
    private val binding = BrandBinding(this) { paint(it) }

    init {
        context.withStyledAttributes(attrs, R.styleable.BrandButton) {
            role = Role.entries[getInt(R.styleable.BrandButton_efRole, 0)]
        }
    }

    private fun paint(c: BrandColors) {
        lastColors = c
        when (role) {
            Role.MAIN -> {
                backgroundTintList = stateful(c.primary, ColorUtils.setAlphaComponent(c.primary, 0x66))
                setTextColor(c.onPrimary)
                iconTint = ColorStateList.valueOf(c.onPrimary)
                rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(c.onPrimary, 0x33))
            }
            Role.OUTLINE -> {
                setTextColor(c.primary)
                iconTint = ColorStateList.valueOf(c.primary)
                rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(c.primary, 0x1F))
            }
            Role.TEXT -> {
                setTextColor(c.primary)
                iconTint = ColorStateList.valueOf(c.primary)
                rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(c.primary, 0x1F))
            }
        }
    }

    private fun stateful(enabled: Int, disabled: Int) = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(disabled, enabled),
    )

    /** The main action answers with a light tap of haptic feedback, so it feels like a real button. */
    override fun performClick(): Boolean {
        if (role == Role.MAIN && !loading) performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        return super.performClick()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        binding.attach()
    }

    override fun onDetachedFromWindow() {
        binding.detach()
        super.onDetachedFromWindow()
    }
}
