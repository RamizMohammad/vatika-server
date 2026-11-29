package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.updateLayoutParams
import com.google.android.material.textview.MaterialTextView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * Six separate code boxes (A02, W01, C01). One hidden field takes the typing, so paste and the
 * keyboard's SMS code suggestion both work. The box being typed has a brand-colour border; [error]
 * turns them soft red.
 */
class OtpInputView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : FrameLayout(context, attrs) {

    var length = 6
        private set

    var onComplete: ((String) -> Unit)? = null
    var onChange: ((String) -> Unit)? = null

    private val boxes = mutableListOf<TextView>()
    private val row = LinearLayout(context)
    private val input = EditText(context)
    private var error = false

    val value: String get() = input.text?.toString().orEmpty()

    init {
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER
        addView(row, LayoutParams(LayoutParams.MATCH_PARENT, context.dpInt(64)))

        input.apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(6))
            isCursorVisible = false
            alpha = 0f
            setBackgroundColor(0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                setAutofillHints("smsOTPCode")
                importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_YES
            }
            contentDescription = context.getString(R.string.otp_field_label)
        }
        addView(input, LayoutParams(LayoutParams.MATCH_PARENT, context.dpInt(64)))
        build()

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val digits = s?.filter { it.isDigit() }?.toString().orEmpty()
                if (digits != s.toString()) {
                    input.setText(digits)
                    input.setSelection(digits.length)
                    return
                }
                error = false
                paint()
                onChange?.invoke(digits)
                if (digits.length == length) onComplete?.invoke(digits)
            }
        })
        input.setOnFocusChangeListener { _, _ -> paint() }
        setOnClickListener { focus() }
    }

    private fun build() {
        row.removeAllViews()
        boxes.clear()
        val gap = context.dpInt(8)
        repeat(length) { i ->
            val box = MaterialTextView(context).apply {
                gravity = Gravity.CENTER
                setTextAppearance(R.style.TextAppearance_EventFlow_Metric)
                fontFeatureSettings = "tnum"
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            row.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                if (i > 0) marginStart = gap
            })
            boxes += box
        }
        // Boxes no wider than 56dp each, centred.
        row.post {
            val max = context.dpInt(56) * length + gap * (length - 1)
            if (row.width > max) row.updateLayoutParams<LayoutParams> { width = max; gravity = Gravity.CENTER_HORIZONTAL }
        }
        paint()
    }

    fun focus() {
        input.requestFocus()
        input.post {
            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun clear() {
        input.setText("")
    }

    fun setValue(code: String) {
        input.setText(code.filter { it.isDigit() }.take(length))
        input.setSelection(input.text.length)
    }

    fun setError(on: Boolean) {
        error = on
        paint()
    }

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        input.isEnabled = enabled
        alpha = if (enabled) 1f else 0.6f
    }

    private fun paint() {
        val text = value
        val active = if (input.hasFocus()) text.length.coerceAtMost(length - 1) else -1
        val brand = VenueTheme.current.primary
        boxes.forEachIndexed { i, box ->
            box.text = text.getOrNull(i)?.toString() ?: ""
            val stroke = when {
                error -> context.color(R.color.ef_status_stuck)
                i == active -> brand
                else -> context.color(R.color.ef_hairline)
            }
            box.background = GradientDrawable().apply {
                cornerRadius = context.dp(12f)
                setColor(context.color(if (error) R.color.ef_status_stuck_bg else R.color.ef_surface))
                setStroke(context.dpInt(if (i == active || error) 2 else 1), stroke)
            }
        }
    }
}
