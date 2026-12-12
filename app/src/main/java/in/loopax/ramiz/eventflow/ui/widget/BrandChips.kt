package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import com.google.android.material.chip.Chip
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.ui.theme.BrandColors

/**
 * Chips wear the venue's own colour when chosen (the theme can only hold one fixed colour, so the
 * activity repaints chips on screen with [paintAll] after each layout; cheap, and a chip already in the
 * current colour is skipped).
 */
object BrandChips {

    fun paintAll(root: View, c: BrandColors) {
        if (root is Chip) {
            paint(root, c)
            return
        }
        if (root is ViewGroup) for (i in 0 until root.childCount) paintAll(root.getChildAt(i), c)
    }

    fun paint(chip: Chip, c: BrandColors) {
        if (chip.getTag(R.id.ef_brand_chip) == c.primary) return
        chip.setTag(R.id.ef_brand_chip, c.primary)
        val ctx = chip.context
        val checked = intArrayOf(android.R.attr.state_checked)
        fun states(on: Int, off: Int) = ColorStateList(arrayOf(checked, intArrayOf()), intArrayOf(on, off))
        val ink2 = ContextCompat.getColor(ctx, R.color.ef_ink_2)
        chip.chipBackgroundColor = states(c.primary, ContextCompat.getColor(ctx, R.color.ef_surface))
        chip.chipStrokeColor = states(c.primary, ContextCompat.getColor(ctx, R.color.ef_hairline))
        chip.setTextColor(states(c.onPrimary, ink2))
        chip.chipIconTint = states(c.onPrimary, ink2)
        chip.checkedIconTint = ColorStateList.valueOf(c.onPrimary)
    }
}
