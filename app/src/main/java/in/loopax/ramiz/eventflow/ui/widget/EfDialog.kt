package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDialog
import androidx.core.widget.NestedScrollView
import androidx.core.widget.TextViewCompat
import com.google.android.material.checkbox.MaterialCheckBox
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * EventFlow's own popup: a rounded white card in the venue's look, title, message or your own view,
 * a tidy list (plain, single choice with a tick, or multiple choice with check boxes) and full-width
 * buttons (main, outline, text). Drop-in for the AlertDialog builder calls the app used:
 *
 *     EfDialog(ctx).setTitle(R.string.x).setItems(labels) { _, which -> … }.show()
 *     val d = EfDialog(ctx).setView(box).setPositiveButton(R.string.save, null).show()
 *     d.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener { … d.dismiss() }
 *
 * A button with a null action just closes the popup; a list tap closes it (single and multiple choice
 * stay open, as before).
 */
class EfDialog(private val context: Context) {

    private var title: CharSequence? = null
    private var message: CharSequence? = null
    private var custom: View? = null
    private var items: List<CharSequence> = emptyList()
    private var mode = 0 // 0 none, 1 plain, 2 single, 3 multi
    private var checkedIndex = -1
    private var checked: BooleanArray? = null
    private var onItem: ((DialogInterface, Int) -> Unit)? = null
    private var onMulti: ((DialogInterface, Int, Boolean) -> Unit)? = null
    private val buttons = linkedMapOf<Int, Pair<CharSequence, ((DialogInterface, Int) -> Unit)?>>()
    private var danger = false
    private var cancelable = true
    private var onCancel: ((DialogInterface) -> Unit)? = null

    fun setTitle(text: CharSequence?) = apply { title = text }
    fun setTitle(@StringRes id: Int) = apply { title = context.getString(id) }
    fun setMessage(text: CharSequence?) = apply { message = text }
    fun setMessage(@StringRes id: Int) = apply { message = context.getString(id) }
    fun setView(view: View) = apply { custom = view }
    fun setCancelable(value: Boolean) = apply { cancelable = value }
    fun setOnCancelListener(listener: (DialogInterface) -> Unit) = apply { onCancel = listener }

    /** The main button is red (deleting, cancelling, signing out). */
    fun setDanger(value: Boolean = true) = apply { danger = value }

    fun setItems(labels: Array<out CharSequence>, listener: (DialogInterface, Int) -> Unit) = apply {
        items = labels.toList(); mode = 1; onItem = listener
    }

    fun setSingleChoiceItems(labels: Array<out CharSequence>, selected: Int, listener: (DialogInterface, Int) -> Unit) = apply {
        items = labels.toList(); mode = 2; checkedIndex = selected; onItem = listener
    }

    fun setMultiChoiceItems(labels: Array<out CharSequence>, picked: BooleanArray, listener: (DialogInterface, Int, Boolean) -> Unit) = apply {
        items = labels.toList(); mode = 3; checked = picked; onMulti = listener
    }

    fun setPositiveButton(text: CharSequence, listener: ((DialogInterface, Int) -> Unit)?) = apply { buttons[DialogInterface.BUTTON_POSITIVE] = text to listener }
    fun setPositiveButton(@StringRes id: Int, listener: ((DialogInterface, Int) -> Unit)?) = setPositiveButton(context.getString(id), listener)
    fun setNegativeButton(text: CharSequence, listener: ((DialogInterface, Int) -> Unit)?) = apply { buttons[DialogInterface.BUTTON_NEGATIVE] = text to listener }
    fun setNegativeButton(@StringRes id: Int, listener: ((DialogInterface, Int) -> Unit)?) = setNegativeButton(context.getString(id), listener)
    fun setNeutralButton(text: CharSequence, listener: ((DialogInterface, Int) -> Unit)?) = apply { buttons[DialogInterface.BUTTON_NEUTRAL] = text to listener }
    fun setNeutralButton(@StringRes id: Int, listener: ((DialogInterface, Int) -> Unit)?) = setNeutralButton(context.getString(id), listener)

    fun show(): Shown {
        val ctx = context
        val dialog = AppCompatDialog(ctx)
        dialog.setCancelable(cancelable)
        dialog.setCanceledOnTouchOutside(cancelable)
        val shown = Shown(dialog)
        onCancel?.let { l -> dialog.setOnCancelListener { l(shown) } }

        // A plain white sheet with 28 dp corners (no card tint, no outline).
        val sheet = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(ctx.color(R.color.ef_surface)); cornerRadius = ctx.dpInt(28).toFloat() }
            elevation = ctx.dpInt(8).toFloat()
            setPadding(ctx.dpInt(24), ctx.dpInt(24), ctx.dpInt(24), ctx.dpInt(20))
        }
        val hasHead = title != null || message != null
        title?.let { sheet.addView(text(it, R.style.TextAppearance_EventFlow_Title)) }
        message?.let {
            sheet.addView(text(it, R.style.TextAppearance_EventFlow_Body_Secondary), LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (title != null) ctx.dpInt(8) else 0 })
        }
        custom?.let { v ->
            (v.parent as? ViewGroup)?.removeView(v)
            // Views built for the old dialog brought their own 20 dp side padding; the sheet has it already.
            if (v.paddingLeft >= ctx.dpInt(16)) v.setPadding(0, v.paddingTop, 0, v.paddingBottom)
            sheet.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (hasHead) ctx.dpInt(12) else 0 })
        }
        if (mode != 0) sheet.addView(list(shown), LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (hasHead) ctx.dpInt(16) else 0 })

        val pos = buttons[DialogInterface.BUTTON_POSITIVE]
        val neg = buttons[DialogInterface.BUTTON_NEGATIVE]
        val neu = buttons[DialogInterface.BUTTON_NEUTRAL]
        fun make(which: Int, spec: Pair<CharSequence, ((DialogInterface, Int) -> Unit)?>, role: BrandButton.Role): BrandButton {
            val btn = when (role) {
                BrandButton.Role.MAIN -> BrandButton(ctx)
                BrandButton.Role.OUTLINE -> BrandButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
                BrandButton.Role.TEXT -> BrandButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle)
            }
            btn.role = role
            btn.text = spec.first
            if (which == DialogInterface.BUTTON_POSITIVE && danger) btn.post { btn.backgroundTintList = ColorStateList.valueOf(ctx.color(R.color.ef_status_stuck)) }
            btn.setOnClickListener { spec.second?.invoke(shown, which); dialog.dismiss() }
            shown.buttons[which] = btn
            return btn
        }
        val tap = ctx.resources.getDimensionPixelSize(R.dimen.ef_tap)
        if (pos != null || neg != null) {
            val top = ctx.dpInt(if (mode != 0) 12 else 24)
            if (pos != null && neg != null) {
                // Two answers side by side, same size: safe choice on the left.
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                sheet.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = top })
                row.addView(make(DialogInterface.BUTTON_NEGATIVE, neg, BrandButton.Role.OUTLINE), LinearLayout.LayoutParams(0, tap, 1f).apply { marginEnd = ctx.dpInt(10) })
                row.addView(make(DialogInterface.BUTTON_POSITIVE, pos, BrandButton.Role.MAIN), LinearLayout.LayoutParams(0, tap, 1f))
            } else if (pos != null) {
                sheet.addView(make(DialogInterface.BUTTON_POSITIVE, pos, BrandButton.Role.MAIN), LinearLayout.LayoutParams(-1, tap).apply { topMargin = top })
            } else if (neg != null) {
                // Lists: a quiet 'Cancel' under the rows.
                sheet.addView(make(DialogInterface.BUTTON_NEGATIVE, neg, if (mode != 0) BrandButton.Role.TEXT else BrandButton.Role.OUTLINE), LinearLayout.LayoutParams(-1, if (mode != 0) ctx.dpInt(48) else tap).apply { topMargin = top })
            }
        }
        neu?.let { sheet.addView(make(DialogInterface.BUTTON_NEUTRAL, it, BrandButton.Role.TEXT), LinearLayout.LayoutParams(-1, ctx.dpInt(48)).apply { topMargin = ctx.dpInt(4) }) }

        val frame = FrameLayout(ctx).apply { val p = ctx.dpInt(20); setPadding(p, p, p, p) }
        frame.addView(sheet, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER))
        dialog.setContentView(frame)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val screen = ctx.resources.displayMetrics.widthPixels
            setLayout(minOf(screen, ctx.dpInt(460)), WindowManager.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.5f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
        return shown
    }

    private fun text(value: CharSequence, style: Int) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }

    /**
     * Rows of at least 56 dp with 12 dp rounded highlights. 'Name · detail' labels show the detail on
     * a second, quieter line. Labels starting with '+ ' are actions (brand colour, plus icon). The chosen
     * row of a single choice is tinted with a tick. Long lists scroll inside the popup.
     */
    private fun list(shown: Shown): View {
        val ctx = context
        val brand = VenueTheme.current
        val scroll = NestedScrollView(ctx)
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(box)
        val rows = mutableListOf<LinearLayout>()
        val ticks = mutableListOf<ImageView?>()
        fun paintSelected(sel: Int) = rows.forEachIndexed { j, r ->
            r.background = rowBackground(if (j == sel) brand.primaryTint else Color.TRANSPARENT, brand.primary)
            ticks[j]?.visibility = if (j == sel) View.VISIBLE else View.INVISIBLE
        }
        items.forEachIndexed { i, raw ->
            val action = raw.startsWith("+ ")
            val parts = raw.toString().removePrefix("+ ").split(" · ", limit = 2)
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = ctx.dpInt(56)
                setPadding(ctx.dpInt(12), ctx.dpInt(8), ctx.dpInt(12), ctx.dpInt(8))
                background = rowBackground(Color.TRANSPARENT, brand.primary)
                isClickable = true
            }
            if (action) {
                row.addView(ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_person_add)
                    imageTintList = ColorStateList.valueOf(brand.primary)
                }, LinearLayout.LayoutParams(ctx.dpInt(22), ctx.dpInt(22)).apply { marginEnd = ctx.dpInt(12) })
            }
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(text(parts[0], R.style.TextAppearance_EventFlow_LabelLarge).apply { if (action) setTextColor(brand.primary) })
            if (parts.size > 1) texts.addView(text(parts[1], R.style.TextAppearance_EventFlow_Label_Secondary))
            row.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            var tick: ImageView? = null
            when (mode) {
                2 -> {
                    tick = ImageView(ctx).apply { setImageResource(R.drawable.ic_check); imageTintList = ColorStateList.valueOf(brand.primary) }
                    row.addView(tick, LinearLayout.LayoutParams(ctx.dpInt(22), ctx.dpInt(22)).apply { marginStart = ctx.dpInt(8) })
                    row.setOnClickListener { paintSelected(i); onItem?.invoke(shown, i) }
                }
                3 -> {
                    val check = MaterialCheckBox(ctx).apply {
                        isChecked = checked?.getOrNull(i) == true
                        buttonTintList = ColorStateList.valueOf(brand.primary)
                        isClickable = false
                        isFocusable = false
                    }
                    row.addView(check)
                    row.setOnClickListener {
                        check.isChecked = !check.isChecked
                        val arr = checked
                        if (arr != null && i < arr.size) arr[i] = check.isChecked
                        onMulti?.invoke(shown, i, check.isChecked)
                    }
                }
                else -> row.setOnClickListener { onItem?.invoke(shown, i); shown.dismiss() }
            }
            rows += row
            ticks += tick
            box.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = ctx.dpInt(2) })
        }
        if (mode == 2) paintSelected(checkedIndex)
        val max = (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()
        scroll.post { if (box.height > max) scroll.layoutParams = scroll.layoutParams.apply { height = max } }
        return scroll
    }

    /** Tinted (or clear) 12 dp rounded row with a brand-coloured ripple. */
    private fun rowBackground(fill: Int, ripple: Int): android.graphics.drawable.Drawable {
        val shape = GradientDrawable().apply { setColor(fill); cornerRadius = context.dpInt(12).toFloat() }
        val mask = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = context.dpInt(12).toFloat() }
        return android.graphics.drawable.RippleDrawable(ColorStateList.valueOf((ripple and 0x00FFFFFF) or 0x22000000), shape, mask)
    }

    /** The open popup. Works as a DialogInterface for the listeners, and gives its buttons back. */
    class Shown internal constructor(private val dialog: AppCompatDialog) : DialogInterface {
        internal val buttons = mutableMapOf<Int, Button>()

        fun getButton(which: Int): Button = buttons[which] ?: Button(dialog.context).also { it.visibility = View.GONE }
        override fun dismiss() = dialog.dismiss()
        override fun cancel() = dialog.cancel()
        fun setOnDismissListener(listener: (DialogInterface) -> Unit) = dialog.setOnDismissListener { listener(this) }
    }
}

/**
 * EventFlow's own drop-down menu: a small rounded card under the anchor (the bar's ⋮ button),
 * one row per action, red text for actions that remove or cancel.
 */
class EfMenu(private val anchor: View) {
    private data class Item(val label: CharSequence, val danger: Boolean, val action: () -> Unit)

    private val items = mutableListOf<Item>()

    fun add(label: CharSequence, danger: Boolean = false, action: () -> Unit) = apply { items += Item(label, danger, action) }
    fun add(@StringRes label: Int, danger: Boolean = false, action: () -> Unit) = add(anchor.context.getString(label), danger, action)

    fun show() {
        val ctx = anchor.context
        if (items.isEmpty()) return
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(ctx.dpInt(6), ctx.dpInt(6), ctx.dpInt(6), ctx.dpInt(6))
            background = GradientDrawable().apply {
                setColor(ctx.color(R.color.ef_surface)); cornerRadius = ctx.dpInt(16).toFloat()
                setStroke(ctx.dpInt(1), ctx.color(R.color.ef_hairline))
            }
            elevation = ctx.dpInt(8).toFloat()
        }
        val card = FrameLayout(ctx).apply { setPadding(ctx.dpInt(4), ctx.dpInt(4), ctx.dpInt(4), ctx.dpInt(12)); clipToPadding = false; addView(col) }
        val popup = android.widget.PopupWindow(card, ctx.dpInt(240), ViewGroup.LayoutParams.WRAP_CONTENT, true).apply {
            elevation = ctx.dpInt(8).toFloat()
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
        }
        val ripple = TypedValue().also { ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true) }.resourceId
        items.forEach { item ->
            col.addView(TextView(ctx).apply {
                TextViewCompat.setTextAppearance(this, R.style.TextAppearance_EventFlow_LabelLarge)
                text = item.label
                if (item.danger) setTextColor(ctx.color(R.color.ef_status_stuck))
                gravity = Gravity.CENTER_VERTICAL
                minHeight = ctx.dpInt(48)
                setPadding(ctx.dpInt(14), 0, ctx.dpInt(14), 0)
                setBackgroundResource(ripple)
                setOnClickListener { popup.dismiss(); item.action() }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        popup.showAsDropDown(anchor, 0, -ctx.dpInt(8), Gravity.END)
    }
}
