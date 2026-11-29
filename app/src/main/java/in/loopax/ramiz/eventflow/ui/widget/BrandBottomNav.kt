package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import androidx.core.content.ContextCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.ui.theme.BrandColors

/** Bottom tabs: icon with its word always shown; the active tab wears the venue colour. */
class BrandBottomNav @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = com.google.android.material.R.attr.bottomNavigationStyle,
) : BottomNavigationView(context, attrs, defStyleAttr) {

    private val binding = BrandBinding(this) { paint(it) }

    private fun paint(c: BrandColors) {
        val idle = ContextCompat.getColor(context, R.color.ef_ink_2)
        val states = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(c.primary, idle))
        itemIconTintList = states
        itemTextColor = states
        itemActiveIndicatorColor = ColorStateList.valueOf(c.primaryTint)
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
