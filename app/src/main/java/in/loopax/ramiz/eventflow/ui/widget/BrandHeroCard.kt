package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import com.google.android.material.card.MaterialCardView
import `in`.loopax.ramiz.eventflow.ui.theme.BrandColors

/**
 * The one hero card a screen may have (money on Home, the event on the family app). Brand colour fill,
 * and every text and icon inside turns to the readable 'on brand' colour. Give a child the tag
 * "secondary" for the softer line, or "keep" to leave its colour alone.
 */
class BrandHeroCard @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.materialCardViewStyle,
) : MaterialCardView(context, attrs, defStyleAttr) {

    private val binding = BrandBinding(this) { paint(it) }
    private var colors: BrandColors? = null

    private fun paint(c: BrandColors) {
        colors = c
        setCardBackgroundColor(c.primary)
        strokeWidth = 0
        tint(this, c)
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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        binding.attach()
    }

    override fun onDetachedFromWindow() {
        binding.detach()
        super.onDetachedFromWindow()
    }
}
