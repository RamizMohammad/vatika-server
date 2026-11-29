package `in`.loopax.ramiz.eventflow.feature.admin

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.core.view.isVisible
import coil.load
import coil.transform.CircleCropTransformation
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.databinding.ItemRowBinding
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * Adds a calm row (item_row.xml) to a list container, with a hairline between rows.
 * [tone] colours the icon circle: null = venue brand, or a status/money colour resource.
 */
fun ViewGroup.addRow(
    @DrawableRes icon: Int?,
    title: CharSequence,
    line: CharSequence? = null,
    end: CharSequence? = null,
    endColor: Int? = null,
    endLine: CharSequence? = null,
    chevron: Boolean = true,
    action: CharSequence? = null,
    onAction: (() -> Unit)? = null,
    tone: Int? = null,
    photo: String? = null,
    onClick: (() -> Unit)? = null,
): ItemRowBinding {
    val ctx = context
    if (childCount > 0) {
        addView(View(ctx).apply { setBackgroundColor(ctx.color(R.color.ef_hairline)) }, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
    }
    val r = ItemRowBinding.inflate(LayoutInflater.from(ctx), this, false)
    val brand = VenueTheme.current
    r.iconBox.isVisible = icon != null
    if (icon != null) {
        r.icon.setImageResource(icon)
        val fg = tone?.let { ctx.color(it) } ?: brand.primary
        r.icon.imageTintList = ColorStateList.valueOf(fg)
        r.iconBox.backgroundTintList = ColorStateList.valueOf(if (tone == null) brand.primaryTint else (fg and 0x00FFFFFF) or 0x1F000000)
    }
    if (photo != null) {
        // A person's round photo fills the circle; the icon shows until (or if) it loads.
        r.iconBox.isVisible = true
        r.icon.layoutParams = r.icon.layoutParams.apply { width = ViewGroup.LayoutParams.MATCH_PARENT; height = ViewGroup.LayoutParams.MATCH_PARENT }
        r.icon.load(photo) {
            transformations(CircleCropTransformation())
            placeholder(R.drawable.ic_person)
            error(R.drawable.ic_person)
            listener(
                onSuccess = { _, _ -> r.icon.imageTintList = null },
                onError = { _, _ ->
                    r.icon.layoutParams = r.icon.layoutParams.apply { width = ctx.dpInt(22); height = ctx.dpInt(22) }
                },
            )
        }
    }
    r.title.text = title
    r.line.text = line
    r.line.isVisible = !line.isNullOrBlank()
    r.end.text = end
    r.end.isVisible = !end.isNullOrBlank()
    endColor?.let { r.end.setTextColor(ctx.color(it)) }
    r.endLine.text = endLine
    r.endLine.isVisible = !endLine.isNullOrBlank()
    r.chevron.isVisible = chevron && onClick != null && action == null
    r.rowAction.isVisible = action != null
    if (action != null) {
        r.rowAction.text = action
        r.rowAction.setTextColor(brand.primary)
        r.rowAction.setOnClickListener { onAction?.invoke() }
    }
    if (onClick != null) r.root.setOnClickListener { onClick() } else {
        r.root.isClickable = false
        r.root.background = null
    }
    // Rows are rebuilt from data each time; never let them save or restore view state.
    r.root.isSaveFromParentEnabled = false
    addView(r.root)
    return r
}
