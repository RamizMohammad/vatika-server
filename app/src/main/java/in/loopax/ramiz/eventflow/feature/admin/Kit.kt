package `in`.loopax.ramiz.eventflow.feature.admin

import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StyleRes
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.google.android.material.timepicker.MaterialTimePicker
import com.google.android.material.timepicker.TimeFormat
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/*
 * Small builders for the admin screens. Forms and detail pages are made of the same few calm
 * pieces (section title, card, field, chips, button), so they are built here in code on top of
 * the themed widgets instead of one XML file per screen.
 */

private fun ViewGroup.lp(top: Int = 0, bottom: Int = 0, width: Int = ViewGroup.LayoutParams.MATCH_PARENT) =
    LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = context.dpInt(top)
        bottomMargin = context.dpInt(bottom)
    }

fun ViewGroup.text(
    value: CharSequence?,
    @StyleRes style: Int = R.style.TextAppearance_EventFlow_Body,
    top: Int = 0,
    bottom: Int = 0,
    colorRes: Int? = null,
): TextView = TextView(context).also {
    TextViewCompat.setTextAppearance(it, style)
    it.text = value
    colorRes?.let { c -> it.setTextColor(context.color(c)) }
    addView(it, lp(top, bottom))
}

fun ViewGroup.sectionTitle(value: CharSequence): TextView =
    text(value, R.style.TextAppearance_EventFlow_Title, top = 24, bottom = 8)

/** A card whose rows run edge to edge (use with [addRow]). Returns the inner list. */
fun ViewGroup.listCard(top: Int = 0): LinearLayout {
    val card = MaterialCardView(context)
    card.setContentPadding(0, 0, 0, 0)
    val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    card.addView(list, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    addView(card, lp(top))
    return list
}

/** A padded card for text and fields. Returns the inner column. */
fun ViewGroup.padCard(top: Int = 0): LinearLayout {
    val card = MaterialCardView(context)
    val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    card.addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    addView(card, lp(top))
    return col
}

fun ViewGroup.row(top: Int = 0): LinearLayout = LinearLayout(context).also {
    it.orientation = LinearLayout.HORIZONTAL
    it.gravity = Gravity.CENTER_VERTICAL
    addView(it, lp(top))
}

/** Label + value on one line (bill totals, summaries). */
fun ViewGroup.pair(label: CharSequence, value: CharSequence, strong: Boolean = false, valueColor: Int? = null, top: Int = 4): LinearLayout {
    val r = row(top)
    val style = if (strong) R.style.TextAppearance_EventFlow_LabelLarge else R.style.TextAppearance_EventFlow_Label
    TextView(context).also {
        TextViewCompat.setTextAppearance(it, style)
        it.text = label
        r.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    TextView(context).also {
        TextViewCompat.setTextAppearance(it, style)
        it.text = value
        it.fontFeatureSettings = "tnum"
        valueColor?.let { c -> it.setTextColor(context.color(c)) }
        r.addView(it)
    }
    return r
}

/** Outlined text field with the label above. */
fun ViewGroup.input(
    hint: CharSequence,
    value: CharSequence? = null,
    type: Int = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS,
    lines: Int = 1,
    top: Int = 12,
    helper: CharSequence? = null,
): TextInputLayout {
    val til = TextInputLayout(context)
    til.hint = hint
    helper?.let { til.helperText = it }
    val edit = TextInputEditText(til.context)
    edit.inputType = if (lines > 1) type or InputType.TYPE_TEXT_FLAG_MULTI_LINE else type
    if (lines > 1) {
        edit.minLines = lines
        edit.gravity = Gravity.TOP or Gravity.START
    } else {
        edit.maxLines = 1
    }
    edit.setText(value)
    til.addView(edit, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    addView(til, lp(top))
    til.editText?.doAfterTextChanged { if (til.error != null) til.error = null }
    return til
}

/** A field that opens a picker instead of the keyboard. */
fun ViewGroup.pickerField(hint: CharSequence, value: CharSequence?, @DrawableRes icon: Int, top: Int = 12, onClick: () -> Unit): TextInputLayout {
    val til = input(hint, value, InputType.TYPE_NULL, top = top)
    til.endIconMode = TextInputLayout.END_ICON_CUSTOM
    til.setEndIconDrawable(icon)
    til.setEndIconOnClickListener { onClick() }
    til.editText?.apply {
        isFocusable = false
        isCursorVisible = false
        keyListener = null
        setOnClickListener { onClick() }
    }
    return til
}

var TextInputLayout.value: String
    get() = editText?.text?.toString()?.trim().orEmpty()
    set(v) {
        editText?.setText(v)
    }

fun ViewGroup.chipGroup(single: Boolean = true, required: Boolean = single, top: Int = 8): ChipGroup = ChipGroup(context).also {
    it.isSingleSelection = single
    it.isSelectionRequired = required
    addView(it, lp(top))
}

fun ChipGroup.chip(label: CharSequence, key: String, checked: Boolean = false): Chip = Chip(context).also {
    it.text = label
    it.tag = key
    it.isCheckable = true
    it.id = View.generateViewId()
    addView(it)
    it.isChecked = checked
}

/** Tag of the checked chip (single selection). */
val ChipGroup.checkedKey: String? get() = findViewById<Chip>(checkedChipId)?.tag as? String

val ChipGroup.checkedKeys: List<String>
    get() = checkedChipIds.mapNotNull { findViewById<Chip>(it)?.tag as? String }

fun ChipGroup.onChecked(block: () -> Unit) = setOnCheckedStateChangeListener { _, _ -> block() }

fun ViewGroup.button(
    label: CharSequence,
    role: BrandButton.Role = BrandButton.Role.MAIN,
    @DrawableRes icon: Int = 0,
    top: Int = 12,
    width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
    onClick: () -> Unit,
): BrandButton {
    val btn = when (role) {
        BrandButton.Role.MAIN -> BrandButton(context)
        BrandButton.Role.OUTLINE -> BrandButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        BrandButton.Role.TEXT -> BrandButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle)
    }
    btn.role = role
    btn.text = label
    if (icon != 0) btn.setIconResource(icon)
    btn.setOnClickListener { onClick() }
    if (this is LinearLayout && orientation == LinearLayout.HORIZONTAL) {
        addView(btn, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = context.dpInt(8)
        })
    } else {
        addView(btn, lp(top, width = width))
    }
    return btn
}

/** Red text button for the rare destructive action, kept at the bottom of a screen. */
fun ViewGroup.dangerButton(label: CharSequence, top: Int = 16, onClick: () -> Unit): MaterialButton {
    val btn = MaterialButton(context, null, androidx.appcompat.R.attr.borderlessButtonStyle)
    btn.text = label
    btn.setTextColor(context.color(R.color.ef_status_stuck))
    btn.setOnClickListener { onClick() }
    addView(btn, lp(top))
    return btn
}

fun ViewGroup.switchRow(label: CharSequence, checked: Boolean, top: Int = 8, onChange: (Boolean) -> Unit): MaterialSwitch {
    val r = row(top)
    TextView(context).also {
        TextViewCompat.setTextAppearance(it, R.style.TextAppearance_EventFlow_LabelLarge)
        it.text = label
        r.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }
    val sw = MaterialSwitch(context)
    sw.isChecked = checked
    sw.setOnCheckedChangeListener { _, on -> onChange(on) }
    r.addView(sw)
    return sw
}

/** A soft note line (warning or info) with a tinted background. */
fun ViewGroup.note(value: CharSequence, warn: Boolean = false, top: Int = 12): TextView {
    val t = text(value, R.style.TextAppearance_EventFlow_Label, top = top)
    val bg = if (warn) R.color.ef_status_stuck_bg else R.color.ef_status_waiting_bg
    t.backgroundTintList = null
    t.setBackgroundResource(R.drawable.bg_error_card)
    t.backgroundTintList = ColorStateList.valueOf(context.color(bg))
    val p = context.dpInt(12)
    t.setPadding(p, p, p, p)
    return t
}

// ---------------------------------------------------------------- pickers

fun Fragment.pickDate(initial: LocalDate?, onPick: (LocalDate) -> Unit) {
    val start = (initial ?: LocalDate.now()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val picker = MaterialDatePicker.Builder.datePicker().setSelection(start).build()
    picker.addOnPositiveButtonClickListener { ms ->
        onPick(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())
    }
    picker.show(childFragmentManager, "date")
}

fun Fragment.pickTime(initial: LocalTime?, onPick: (LocalTime) -> Unit) {
    val t = initial ?: LocalTime.of(19, 0)
    val picker = MaterialTimePicker.Builder()
        .setTimeFormat(TimeFormat.CLOCK_12H)
        .setHour(t.hour)
        .setMinute(t.minute)
        .build()
    picker.addOnPositiveButtonClickListener { onPick(LocalTime.of(picker.hour, picker.minute)) }
    picker.show(childFragmentManager, "time")
}

/** "1,50,000.50" or "150000" -> "150000.50" for the API (empty when not a number). */
fun moneyInput(raw: String): String {
    val clean = raw.replace(",", "").replace("₹", "").trim()
    return clean.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 }?.toPlainString().orEmpty()
}
