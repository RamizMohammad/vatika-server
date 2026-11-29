package `in`.loopax.ramiz.eventflow.feature.admin

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import com.google.android.material.button.MaterialButton
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.databinding.ItemChoiceCardBinding
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/** One large choice card (A48 Full-time / One-time, A51 Manager / Accountant), label with Hindi under it. */
data class Choice(val key: String, @StringRes val label: Int, @StringRes val desc: Int = 0, @DrawableRes val icon: Int = R.drawable.ic_person)

/**
 * Large choice cards, one selected. Returns a getter for the selected key.
 * [onPick] runs on every change (and not for the first selection).
 */
fun ViewGroup.choiceCards(options: List<Choice>, selected: String, top: Int = 0, onPick: (String) -> Unit = {}): () -> String {
    val ctx = context
    var current = selected
    val cards = options.map { o ->
        val card = ItemChoiceCardBinding.inflate(LayoutInflater.from(ctx), this, false)
        card.icon.setImageResource(o.icon)
        card.label.setText(o.label)
        card.hindi.text = Language.hindi(ctx, o.label)
        card.hindi.isVisible = Language.showSecond()
        card.desc.isVisible = o.desc != 0
        if (o.desc != 0) card.desc.setText(o.desc)
        card.endIcon.setImageResource(R.drawable.ic_check_circle)
        addView(card.root, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = ctx.dpInt(if (o == options.first()) top else 10)
        })
        o.key to card
    }
    fun paint() {
        val brand = VenueTheme.current
        cards.forEach { (key, card) ->
            val on = key == current
            card.root.isChecked = on
            card.root.strokeColor = if (on) brand.primary else ctx.color(R.color.ef_hairline)
            card.root.strokeWidth = ctx.dpInt(if (on) 2 else 1)
            card.endIcon.isVisible = on
            card.endIcon.imageTintList = ColorStateList.valueOf(brand.primary)
            card.iconBox.backgroundTintList = ColorStateList.valueOf(brand.primaryTint)
            card.icon.imageTintList = ColorStateList.valueOf(brand.primary)
        }
    }
    cards.forEach { (key, card) ->
        card.root.setOnClickListener {
            if (current != key) {
                current = key
                paint()
                onPick(key)
            }
        }
    }
    paint()
    return { current }
}

/**
 * A setting row with a − value + stepper (A60). Returns a getter for the value.
 * [format] turns the number into the shown text, for example "7 days".
 */
fun ViewGroup.stepper(
    label: CharSequence,
    line: CharSequence?,
    value: Int,
    min: Int,
    max: Int,
    step: Int = 1,
    top: Int = 0,
    format: (Int) -> String,
): () -> Int {
    val ctx = context
    var v = value.coerceIn(min, max)
    val col = padCard(top)
    val r = col.row()
    val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    texts.text(label, R.style.TextAppearance_EventFlow_LabelLarge)
    if (!line.isNullOrBlank()) texts.text(line, R.style.TextAppearance_EventFlow_Label_Secondary, top = 2)

    fun round(id: Int, desc: Int): MaterialButton = MaterialButton(ctx, null, com.google.android.material.R.attr.materialIconButtonOutlinedStyle).apply {
        setIconResource(id)
        contentDescription = ctx.getString(desc)
        iconTint = ColorStateList.valueOf(VenueTheme.current.primary)
    }
    val minus = round(R.drawable.ic_remove, R.string.less)
    val shown = TextView(ctx).apply {
        TextViewCompat.setTextAppearance(this, R.style.TextAppearance_EventFlow_LabelLarge)
        fontFeatureSettings = "tnum"
        minWidth = ctx.dpInt(72)
        gravity = android.view.Gravity.CENTER
    }
    val plus = round(R.drawable.ic_add, R.string.more_value)
    r.addView(minus)
    r.addView(shown)
    r.addView(plus)
    fun paint() {
        shown.text = format(v)
        minus.isEnabled = v > min
        plus.isEnabled = v < max
        shown.contentDescription = "$label ${format(v)}"
    }
    minus.setOnClickListener { v = (v - step).coerceAtLeast(min); paint() }
    plus.setOnClickListener { v = (v + step).coerceAtMost(max); paint() }
    paint()
    return { v }
}

/** Calm empty state inside a list screen: thin gold drawing, one title, one line. */
fun ViewGroup.emptyArt(@DrawableRes art: Int, title: CharSequence, line: CharSequence? = null, top: Int = 24) {
    val ctx = context
    val img = android.widget.ImageView(ctx)
    img.setImageResource(art)
    img.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
    addView(img, LinearLayout.LayoutParams(ctx.dpInt(132), ctx.dpInt(112)).apply {
        topMargin = ctx.dpInt(top)
        gravity = android.view.Gravity.CENTER_HORIZONTAL
    })
    text(title, R.style.TextAppearance_EventFlow_Title, top = 12).gravity = android.view.Gravity.CENTER
    if (!line.isNullOrBlank()) text(line, R.style.TextAppearance_EventFlow_Body_Secondary, top = 4).gravity = android.view.Gravity.CENTER
}

/** One of the illustrated characters, centred, for success and welcome moments. */
fun ViewGroup.character(@DrawableRes art: Int, top: Int = 16, size: Int = 140) {
    val ctx = context
    val img = android.widget.ImageView(ctx)
    img.setImageResource(art)
    img.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
    addView(img, LinearLayout.LayoutParams(ctx.dpInt(size * 120 / 140), ctx.dpInt(size)).apply {
        topMargin = ctx.dpInt(top)
        gravity = android.view.Gravity.CENTER_HORIZONTAL
    })
}
