package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.widget.LinearLayout
import androidx.annotation.StringRes
import androidx.core.content.withStyledAttributes
import androidx.core.view.isVisible
import com.google.android.material.textview.MaterialTextView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.i18n.Language

/**
 * A main label with its Hindi text in smaller type underneath ('Collect payment' / 'भुगतान लें').
 * One string id gives both lines. Only the chosen language shows unless Language.SHOW_BOTH is on.
 */
class LabelHindiView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    val main = MaterialTextView(context)
    val hindi = MaterialTextView(context)

    init {
        orientation = VERTICAL
        var appearance = R.style.TextAppearance_EventFlow_LabelLarge
        var labelId = 0
        var grav = Gravity.START
        context.withStyledAttributes(attrs, R.styleable.LabelHindiView) {
            labelId = getResourceId(R.styleable.LabelHindiView_efLabel, 0)
            appearance = getResourceId(R.styleable.LabelHindiView_efLabelAppearance, appearance)
            grav = getInt(R.styleable.LabelHindiView_android_gravity, Gravity.START)
        }
        main.setTextAppearance(appearance)
        hindi.setTextAppearance(R.style.TextAppearance_EventFlow_Hindi)
        main.gravity = grav
        hindi.gravity = grav
        addView(main, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(hindi, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        if (labelId != 0) setLabel(labelId)
    }

    fun setLabel(@StringRes id: Int) {
        main.setText(id)
        val hi = Language.hindi(context, id)
        hindi.text = hi
        hindi.isVisible = Language.showSecond() && hi != main.text.toString()
    }

    fun setLabel(text: CharSequence, hindiText: CharSequence?) {
        main.text = text
        hindi.text = hindiText
        hindi.isVisible = Language.showSecond() && !hindiText.isNullOrBlank()
    }
}
