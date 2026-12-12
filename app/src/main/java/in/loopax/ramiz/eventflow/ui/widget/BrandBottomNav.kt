package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MenuInflater
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.annotation.MenuRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.motion.Motion
import `in`.loopax.ramiz.eventflow.ui.theme.BrandColors
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * Bottom tabs as a floating glass pill. The open tab is a venue-coloured capsule with its icon AND its
 * name ("Home"); the other tabs are calm icons that share the rest of the bar. When the tab changes, the
 * capsule glides and grows into place. Slides in and out with [reveal].
 *
 * Tabs come from a menu resource ([setMenu]); [onSelect] gets the tapped tab's id and [select] marks the
 * open one (the activity calls it from the navigation listener).
 */
class BrandBottomNav @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    private class Tab(val id: Int, val title: CharSequence, val box: LinearLayout, val icon: ImageView, val label: TextView)

    private val binding = BrandBinding(this) { colors = it; paint(animate = false) }
    private var colors: BrandColors = VenueTheme.current
    private val tabs = mutableListOf<Tab>()

    /** Called with a tab's id when the person taps a tab that is not open yet. */
    var onSelect: ((Int) -> Unit)? = null

    /** Id of the open tab (0 = none). */
    var selectedId: Int = 0
        private set

    /** Tab ids, left to right. */
    val ids: List<Int> get() = tabs.map { it.id }

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        val p = context.dpInt(8)
        setPadding(p, 0, p, 0)
        background = Glass.light(context)
        elevation = context.dp(14f)
        outlineProvider = ViewOutlineProvider.BACKGROUND
        clipToOutline = true
    }

    /** Replaces the tabs with the items of [res] (icon + title each). */
    fun setMenu(@MenuRes res: Int) {
        tabs.clear()
        removeAllViews()
        val menu = PopupMenu(context, this).menu
        MenuInflater(context).inflate(res, menu)
        for (i in 0 until menu.size()) {
            val item = menu.getItem(i)
            addTab(item.itemId, item.title ?: "", item.icon)
        }
        if (selectedId !in ids) selectedId = 0
        paint(animate = false)
    }

    /** Marks [id] as the open tab. */
    fun select(id: Int) {
        if (id == selectedId) return
        selectedId = id
        paint(animate = isLaidOut)
    }

    private fun addTab(id: Int, title: CharSequence, iconDrawable: Drawable?) {
        val ctx = context
        val box = LinearLayout(ctx).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            minimumHeight = ctx.dpInt(44)
            setPadding(ctx.dpInt(14), 0, ctx.dpInt(14), 0)
            isClickable = true
            isFocusable = true
            contentDescription = title
            stateListAnimator = android.animation.AnimatorInflater.loadStateListAnimator(ctx, R.animator.ef_press)
        }
        val icon = ImageView(ctx).apply {
            setImageDrawable(iconDrawable?.mutate())
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val label = TextView(ctx).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_EventFlow_Label)
            text = title
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        box.addView(icon, LayoutParams(ctx.dpInt(22), ctx.dpInt(22)))
        box.addView(label, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginStart = ctx.dpInt(8) })
        val tab = Tab(id, title, box, icon, label)
        box.setOnClickListener {
            if (id != selectedId) {
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                onSelect?.invoke(id)
            }
        }
        tabs += tab
        addView(box, LayoutParams(0, ctx.dpInt(44), 1f))
    }

    private fun paint(animate: Boolean) {
        if (animate && Motion.enabled) {
            TransitionManager.beginDelayedTransition(this, AutoTransition().apply {
                duration = 280
                interpolator = Motion.EASE
            })
        }
        val c = colors
        val idle = ContextCompat.getColor(context, R.color.ef_ink_2)
        tabs.forEach { t ->
            val on = t.id == selectedId
            t.box.isSelected = on
            t.box.layoutParams = (t.box.layoutParams as LayoutParams).apply {
                width = if (on) LayoutParams.WRAP_CONTENT else 0
                weight = if (on) 0f else 1f
            }
            t.box.background = if (on) GradientDrawable().apply {
                cornerRadius = context.dp(22f)
                setColor(c.primary)
            } else null
            t.box.elevation = if (on) context.dp(4f) else 0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && on) {
                t.box.outlineSpotShadowColor = c.primary
                t.box.outlineAmbientShadowColor = c.primary
            }
            t.icon.imageTintList = ColorStateList.valueOf(if (on) c.onPrimary else idle)
            t.label.setTextColor(c.onPrimary)
            t.label.isVisible = on
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            outlineSpotShadowColor = ColorUtils.setAlphaComponent(c.primary, 0x99)
            outlineAmbientShadowColor = ColorUtils.setAlphaComponent(c.primary, 0x40)
        }
    }

    /** Shows or hides the bar with a short slide and fade. */
    fun reveal(show: Boolean) {
        if (show == (isVisible && translationY == 0f)) return
        animate().cancel()
        if (!Motion.enabled) {
            isVisible = show
            translationY = 0f
            alpha = 1f
            return
        }
        val away = height.takeIf { it > 0 }?.toFloat()?.plus(context.dp(32f)) ?: context.dp(120f)
        if (show) {
            if (!isVisible) {
                translationY = away
                alpha = 0f
                isVisible = true
            }
            animate().translationY(0f).alpha(1f).setDuration(380).setInterpolator(Motion.EASE).start()
        } else {
            animate().translationY(away).alpha(0f).setDuration(220).setInterpolator(Motion.EASE)
                .withEndAction { visibility = View.GONE; translationY = 0f; alpha = 1f }.start()
        }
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
