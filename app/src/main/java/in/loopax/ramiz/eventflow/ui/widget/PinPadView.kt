package `in`.loopax.ramiz.eventflow.ui.widget

import android.animation.ObjectAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.GridLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.shape.ShapeAppearanceModel
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * Four PIN dots and a large keypad (A05, A06, W02, W04). Round keys: 72dp for admins, 80dp for workers
 * ([bigKeys]). The bottom-left key can be a fingerprint key ([showFingerprintKey]).
 */
class PinPadView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : LinearLayout(context, attrs) {

    var onComplete: ((String) -> Unit)? = null
    var onFingerprint: (() -> Unit)? = null

    var bigKeys: Boolean = false
        set(value) {
            field = value
            buildKeys()
        }

    var showFingerprintKey: Boolean = false
        set(value) {
            field = value
            fingerprintKey?.visibility = if (value) VISIBLE else INVISIBLE
        }

    private val pinLength = 4
    private val pin = StringBuilder()
    private val dotsRow = LinearLayout(context)
    private val dots = mutableListOf<View>()
    private val grid = GridLayout(context)
    private var fingerprintKey: ImageButton? = null
    private var error = false

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        dotsRow.orientation = HORIZONTAL
        dotsRow.gravity = Gravity.CENTER
        addView(dotsRow, LayoutParams(LayoutParams.WRAP_CONTENT, context.dpInt(24)))
        repeat(pinLength) { i ->
            val d = View(context)
            dotsRow.addView(d, LayoutParams(context.dpInt(16), context.dpInt(16)).apply { if (i > 0) marginStart = context.dpInt(20) })
            dots += d
        }
        grid.columnCount = 3
        addView(grid, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpInt(32) })
        buildKeys()
        paintDots()
    }

    private fun buildKeys() {
        grid.removeAllViews()
        val size = context.dpInt(if (bigKeys) 80 else 72)
        val gap = context.dpInt(if (bigKeys) 14 else 16)
        val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "fp", "0", "del")
        keys.forEach { k ->
            val lp = GridLayout.LayoutParams().apply {
                width = size
                height = size
                setMargins(gap / 2, gap / 2, gap / 2, gap / 2)
            }
            when (k) {
                "fp" -> {
                    val b = iconKey(R.drawable.ic_fingerprint, R.string.pin_use_fingerprint) { onFingerprint?.invoke() }
                    // INVISIBLE, not GONE, keeps the keypad's shape.
                    b.visibility = if (showFingerprintKey) VISIBLE else INVISIBLE
                    fingerprintKey = b
                    grid.addView(b, lp)
                }
                "del" -> grid.addView(iconKey(R.drawable.ic_backspace, R.string.pin_delete) { delete() }, lp)
                else -> grid.addView(digitKey(k, size), lp)
            }
        }
    }

    private fun digitKey(d: String, size: Int) = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        text = d
        textSize = if (bigKeys) 30f else 26f
        setTextColor(context.color(R.color.ef_ink))
        insetTop = 0
        insetBottom = 0
        minWidth = size
        minHeight = size
        setPadding(0, 0, 0, 0)
        backgroundTintList = ColorStateList.valueOf(context.color(R.color.ef_surface))
        strokeColor = ColorStateList.valueOf(context.color(R.color.ef_hairline))
        shapeAppearanceModel = ShapeAppearanceModel.builder().setAllCornerSizes(size / 2f).build()
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            add(d)
        }
    }

    private fun iconKey(icon: Int, label: Int, onClick: () -> Unit) = ImageButton(context).apply {
        setImageResource(icon)
        imageTintList = ColorStateList.valueOf(context.color(R.color.ef_ink_2))
        background = null
        contentDescription = context.getString(label)
        setOnClickListener { onClick() }
    }

    private fun add(d: String) {
        if (pin.length >= pinLength) return
        if (error) {
            error = false
        }
        pin.append(d)
        paintDots()
        if (pin.length == pinLength) {
            val done = pin.toString()
            postDelayed({ onComplete?.invoke(done) }, 120)
        }
    }

    private fun delete() {
        if (pin.isNotEmpty()) pin.deleteCharAt(pin.length - 1)
        error = false
        paintDots()
    }

    fun clear() {
        pin.clear()
        paintDots()
    }

    /** Wrong PIN: dots shake and turn red, then empty. */
    fun showError() {
        error = true
        paintDots()
        ObjectAnimator.ofFloat(dotsRow, "translationX", 0f, 18f, -18f, 12f, -12f, 6f, -6f, 0f).setDuration(360).start()
        performHapticFeedback(HapticFeedbackConstants.REJECT.takeIf { android.os.Build.VERSION.SDK_INT >= 30 } ?: HapticFeedbackConstants.LONG_PRESS)
        pin.clear()
        postDelayed({ if (pin.isEmpty()) { error = false; paintDots() } }, 900)
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        for (i in 0 until grid.childCount) grid.getChildAt(i).isEnabled = enabled
        alpha = if (enabled) 1f else 0.6f
    }

    private fun paintDots() {
        val brand = VenueTheme.current.primary
        dots.forEachIndexed { i, d ->
            val filled = i < pin.length
            d.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                when {
                    error -> setColor(context.color(R.color.ef_status_stuck))
                    filled -> setColor(brand)
                    else -> {
                        setColor(context.color(R.color.ef_surface))
                        setStroke(context.dpInt(2), context.color(R.color.ef_ink_3))
                    }
                }
            }
        }
        dotsRow.contentDescription = context.getString(R.string.pin_entered, pin.length)
    }
}
