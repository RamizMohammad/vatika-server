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
import `in`.loopax.ramiz.eventflow.ui.motion.floatGently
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
    img.setImageDrawable(`in`.loopax.ramiz.eventflow.ui.widget.EmptyFigureDrawable.of(ctx, art))
    img.importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
    addView(img, LinearLayout.LayoutParams(ctx.dpInt(156), ctx.dpInt(156)).apply {
        topMargin = ctx.dpInt(top)
        gravity = android.view.Gravity.CENTER_HORIZONTAL
    })
    // The drawing drifts gently, so an empty page still feels alive.
    img.floatGently()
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

/** One tile of [cardGrid]. [tone] colours the icon (red for sign out); null = venue colour. */
data class GridItem(
    @DrawableRes val icon: Int,
    val label: CharSequence,
    val line: CharSequence? = null,
    val tone: Int? = null,
    val onClick: () -> Unit,
)

/**
 * Settings-style cards, [columns] to a row (1, 2 or 3). With 1 a card is a wide row (icon, words,
 * chevron). With 2 or 3 every tile has the same fixed height (icon on top, up to two lines of words),
 * so rows line up and a short last row never squashes.
 */
fun ViewGroup.cardGrid(items: List<GridItem>, columns: Int, top: Int = 0) {
    val ctx = context
    val cols = columns.coerceIn(1, 3)
    val gap = ctx.dpInt(12)
    val brand = `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme.current
    val tileHeight = ctx.dpInt(if (cols == 3) 112 else 116)
    items.chunked(cols).forEachIndexed { r, rowItems ->
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false }
        addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = if (r == 0) ctx.dpInt(top) else gap
        })
        for (i in 0 until cols) {
            val item = rowItems.getOrNull(i)
            val lp = LinearLayout.LayoutParams(0, if (cols == 1) ViewGroup.LayoutParams.WRAP_CONTENT else tileHeight, 1f).apply {
                if (i < cols - 1) marginEnd = gap
            }
            if (item == null) { row.addView(android.view.View(ctx), lp); continue }
            val card = com.google.android.material.card.MaterialCardView(ctx).apply { setContentPadding(0, 0, 0, 0) }
            row.addView(card, lp)
            val fg = item.tone?.let { ctx.color(it) } ?: brand.primary
            val iconSize = ctx.dpInt(if (cols == 3) 36 else 40)
            val iconView = android.widget.ImageView(ctx).apply {
                setImageResource(item.icon)
                imageTintList = android.content.res.ColorStateList.valueOf(fg)
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(if (item.tone == null) brand.primaryTint else (fg and 0x00FFFFFF) or 0x1F000000)
                }
                val p = iconSize / 4; setPadding(p, p, p, p)
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val label = TextView(ctx).apply {
                TextViewCompat.setTextAppearance(this, R.style.TextAppearance_EventFlow_LabelLarge)
                text = item.label
                if (item.tone != null) setTextColor(fg)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            if (cols == 1) {
                val box = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
                    setPadding(ctx.dpInt(16), ctx.dpInt(12), ctx.dpInt(12), ctx.dpInt(12)); minimumHeight = ctx.dpInt(64)
                }
                card.addView(box)
                box.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize).apply { marginEnd = ctx.dpInt(14) })
                val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                box.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                texts.addView(label)
                item.line?.takeIf { it.isNotBlank() }?.let { l ->
                    texts.addView(TextView(ctx).apply {
                        TextViewCompat.setTextAppearance(this, R.style.TextAppearance_EventFlow_Label_Secondary); text = l; maxLines = 1
                        ellipsize = android.text.TextUtils.TruncateAt.END
                    })
                }
                box.addView(android.widget.ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_chevron_right)
                    imageTintList = android.content.res.ColorStateList.valueOf(ctx.color(R.color.ef_ink_3))
                }, LinearLayout.LayoutParams(ctx.dpInt(20), ctx.dpInt(20)))
            } else {
                val box = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    val p = ctx.dpInt(if (cols == 3) 12 else 16); setPadding(p, p, p, p)
                }
                card.addView(box, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
                box.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize))
                // Words sit at the bottom of the tile, so every tile in a row reads the same.
                box.addView(android.view.View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
                if (cols == 3) label.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 13f)
                box.addView(label)
            }
            card.contentDescription = listOfNotNull(item.label, item.line).joinToString(", ")
            card.setOnClickListener { item.onClick() }
        }
    }
}

/**
 * Segmented control: one row of equal options in a soft rounded track, the chosen one on a white pill
 * that slides across when the choice changes. Never wraps (labels shrink a little instead). Use it for
 * tabs on a screen and small either/or switches.
 */
fun ViewGroup.segmented(
    options: List<Pair<String, CharSequence>>,
    selected: String,
    top: Int = 0,
    width: Int = ViewGroup.LayoutParams.MATCH_PARENT,
    onPick: (String) -> Unit,
): LinearLayout {
    val ctx = context
    val pad = ctx.dpInt(4)
    val pill = `in`.loopax.ramiz.eventflow.ui.widget.SegmentTrackDrawable(
        trackColor = ctx.color(R.color.ef_status_todo_bg),
        pillColor = ctx.color(R.color.ef_surface),
        edgeColor = ctx.color(R.color.ef_hairline),
        count = options.size.coerceAtLeast(1),
        pad = pad.toFloat(),
        trackRadius = ctx.dpInt(16).toFloat(),
        pillRadius = ctx.dpInt(12).toFloat(),
    )
    val track = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        setPadding(pad, pad, pad, pad)
        background = pill
    }
    addView(track, LinearLayout.LayoutParams(width, ctx.dpInt(48)).apply { topMargin = ctx.dpInt(top) })
    val cells = mutableListOf<Pair<String, TextView>>()
    var current = selected
    var slide: android.animation.ValueAnimator? = null
    fun paint(key: String, animate: Boolean) {
        val brand = `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme.current.primary
        cells.forEach { (k, tv) -> tv.setTextColor(if (k == key) brand else ctx.color(R.color.ef_ink_2)) }
        val to = options.indexOfFirst { it.first == key }.coerceAtLeast(0).toFloat()
        slide?.cancel()
        if (animate && `in`.loopax.ramiz.eventflow.ui.motion.Motion.enabled) {
            slide = android.animation.ValueAnimator.ofFloat(pill.position, to).apply {
                duration = 320
                interpolator = `in`.loopax.ramiz.eventflow.ui.motion.Motion.EASE
                addUpdateListener { pill.position = it.animatedValue as Float }
                start()
            }
        } else {
            pill.position = to
        }
    }
    options.forEach { (key, label) ->
        val tv = TextView(ctx).apply {
            TextViewCompat.setTextAppearance(this, R.style.TextAppearance_EventFlow_LabelLarge)
            text = label
            gravity = android.view.Gravity.CENTER
            maxLines = 1
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, 11, 15, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            setPadding(ctx.dpInt(6), 0, ctx.dpInt(6), 0)
            isClickable = true
            setOnClickListener {
                if (key != current) {
                    current = key
                    paint(key, animate = true)
                    onPick(key)
                }
            }
        }
        cells += key to tv
        track.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
    }
    paint(selected, animate = false)
    return track
}
