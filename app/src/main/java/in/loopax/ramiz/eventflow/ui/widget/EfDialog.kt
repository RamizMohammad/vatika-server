package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDialog
import androidx.core.widget.NestedScrollView
import androidx.core.widget.TextViewCompat
import com.google.android.material.card.MaterialCardView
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

        val card = MaterialCardView(ctx).apply {
            radius = ctx.dpInt(24).toFloat()
            cardElevation = ctx.dpInt(6).toFloat()
            strokeWidth = 0
            setCardBackgroundColor(ctx.color(R.color.ef_surface))
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(22); setPadding(p, p, p, ctx.dpInt(16)) }
        card.addView(col)

        title?.let { col.addView(text(it, R.style.TextAppearance_EventFlow_Title)) }
        message?.let { col.addView(text(it, R.style.TextAppearance_EventFlow_Body_Secondary).apply { setPadding(0, if (title != null) ctx.dpInt(8) else 0, 0, 0) }) }
        custom?.let { v ->
            (v.parent as? ViewGroup)?.removeView(v)
            // Custom views usually bring their own side padding (20 dp); the card already has it.
            if (v.paddingLeft >= ctx.dpInt(16)) v.setPadding(0, v.paddingTop, 0, v.paddingBottom)
            col.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = if (title != null || message != null) ctx.dpInt(8) else 0 })
        }
        if (mode != 0) col.addView(list(shown), LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpInt(if (title != null || message != null) 10 else 0) })

        if (buttons.isNotEmpty()) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, ctx.dpInt(14), 0, 0) }
            col.addView(row)
            listOf(DialogInterface.BUTTON_POSITIVE, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_NEUTRAL).forEach { which ->
                val (label, action) = buttons[which] ?: return@forEach
                val role = when (which) {
                    DialogInterface.BUTTON_POSITIVE -> BrandButton.Role.MAIN
                    DialogInterface.BUTTON_NEGATIVE -> BrandButton.Role.OUTLINE
                    else -> BrandButton.Role.TEXT
                }
                val btn = when (role) {
                    BrandButton.Role.MAIN -> BrandButton(ctx)
                    BrandButton.Role.OUTLINE -> BrandButton(ctx, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
                    BrandButton.Role.TEXT -> BrandButton(ctx, null, androidx.appcompat.R.attr.borderlessButtonStyle)
                }
                btn.role = role
                btn.text = label
                if (which == DialogInterface.BUTTON_POSITIVE && danger) {
                    btn.post { btn.backgroundTintList = ColorStateList.valueOf(ctx.color(R.color.ef_status_stuck)) }
                }
                btn.setOnClickListener { action?.invoke(shown, which); dialog.dismiss() }
                row.addView(btn, LinearLayout.LayoutParams(-1, ctx.dpInt(52)).apply { topMargin = ctx.dpInt(if (row.childCount == 0) 0 else 6) })
                shown.buttons[which] = btn
            }
        }

        val frame = LinearLayout(ctx).apply { gravity = Gravity.CENTER; val p = ctx.dpInt(20); setPadding(p, p, p, p) }
        frame.addView(card, LinearLayout.LayoutParams(-1, -2))
        dialog.setContentView(frame)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val screen = ctx.resources.displayMetrics.widthPixels
            setLayout(minOf(screen, ctx.dpInt(480)), WindowManager.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.45f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        dialog.show()
        return shown
    }

    private fun text(value: CharSequence, style: Int) = TextView(context).apply {
        TextViewCompat.setTextAppearance(this, style)
        text = value
    }

    /** Rows of 52 dp with a hairline between them; scrolls inside the popup when long. */
    private fun list(shown: Shown): View {
        val ctx = context
        val scroll = NestedScrollView(ctx)
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(box)
        val ripple = TypedValue().also { ctx.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true) }.resourceId
        val ticks = mutableListOf<ImageView>()
        items.forEachIndexed { i, label ->
            if (i > 0) box.addView(View(ctx).apply { setBackgroundColor(ctx.color(R.color.ef_hairline)) }, LinearLayout.LayoutParams(-1, 1))
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = ctx.dpInt(52)
                setPadding(ctx.dpInt(4), ctx.dpInt(8), ctx.dpInt(4), ctx.dpInt(8))
                setBackgroundResource(ripple)
            }
            row.addView(text(label, R.style.TextAppearance_EventFlow_BodyLarge), LinearLayout.LayoutParams(0, -2, 1f))
            when (mode) {
                2 -> {
                    val tick = ImageView(ctx).apply {
                        setImageResource(R.drawable.ic_check)
                        imageTintList = ColorStateList.valueOf(VenueTheme.current.primary)
                        visibility = if (i == checkedIndex) View.VISIBLE else View.INVISIBLE
                    }
                    ticks += tick
                    row.addView(tick, LinearLayout.LayoutParams(ctx.dpInt(22), ctx.dpInt(22)))
                    row.setOnClickListener {
                        ticks.forEachIndexed { j, t -> t.visibility = if (j == i) View.VISIBLE else View.INVISIBLE }
                        onItem?.invoke(shown, i)
                    }
                }
                3 -> {
                    val box2 = MaterialCheckBox(ctx).apply {
                        isChecked = checked?.getOrNull(i) == true
                        buttonTintList = ColorStateList.valueOf(VenueTheme.current.primary)
                        isClickable = false
                    }
                    row.addView(box2)
                    row.setOnClickListener {
                        box2.isChecked = !box2.isChecked
                        val arr = checked
                        if (arr != null && i < arr.size) arr[i] = box2.isChecked
                        onMulti?.invoke(shown, i, box2.isChecked)
                    }
                }
                else -> row.setOnClickListener { onItem?.invoke(shown, i); shown.dismiss() }
            }
            box.addView(row)
        }
        // Long lists scroll: at most about 60% of the screen.
        val max = (ctx.resources.displayMetrics.heightPixels * 0.6f).toInt()
        scroll.post { if (box.height > max) scroll.layoutParams = scroll.layoutParams.apply { height = max } }
        return scroll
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
        val card = MaterialCardView(ctx).apply {
            radius = ctx.dpInt(16).toFloat()
            cardElevation = ctx.dpInt(8).toFloat()
            strokeWidth = ctx.dpInt(1)
            strokeColor = ctx.color(R.color.ef_hairline)
            setCardBackgroundColor(ctx.color(R.color.ef_surface))
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, ctx.dpInt(6), 0, ctx.dpInt(6)) }
        card.addView(col)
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
                setPadding(ctx.dpInt(18), 0, ctx.dpInt(18), 0)
                setBackgroundResource(ripple)
                setOnClickListener { popup.dismiss(); item.action() }
            }, LinearLayout.LayoutParams(-1, -2))
        }
        popup.showAsDropDown(anchor, 0, -ctx.dpInt(8), Gravity.END)
    }
}
