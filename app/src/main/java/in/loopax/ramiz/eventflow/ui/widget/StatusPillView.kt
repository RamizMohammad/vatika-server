package `in`.loopax.ramiz.eventflow.ui.widget

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.Gravity
import androidx.annotation.StringRes
import androidx.core.content.withStyledAttributes
import com.google.android.material.textview.MaterialTextView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.motion.Motion

/**
 * Status pill with a small dot: Done, Doing, Waiting, Stuck, To do (design system status colours).
 * The dot of a 'Doing' pill breathes softly, so work in progress reads as live.
 */
class StatusPillView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MaterialTextView(context, attrs) {

    // Declared before 'status' and init: init paints, and later initialisers would wipe these.
    private var dot: GradientDrawable? = null
    private var pulse: ValueAnimator? = null

    enum class Status(val dot: Int, val bg: Int) {
        DONE(R.color.ef_status_done, R.color.ef_status_done_bg),
        DOING(R.color.ef_status_doing, R.color.ef_status_doing_bg),
        WAITING(R.color.ef_status_waiting, R.color.ef_status_waiting_bg),
        STUCK(R.color.ef_status_stuck, R.color.ef_status_stuck_bg),
        TODO(R.color.ef_status_todo, R.color.ef_status_todo_bg),
    }

    var status: Status = Status.TODO
        set(value) {
            field = value
            paint()
        }

    init {
        setTextAppearance(R.style.TextAppearance_EventFlow_Label)
        setTextColor(context.color(R.color.ef_ink))
        gravity = Gravity.CENTER_VERTICAL
        setPaddingRelative(context.dpInt(12), context.dpInt(4), context.dpInt(12), context.dpInt(4))
        compoundDrawablePadding = context.dpInt(8)
        maxLines = 1
        context.withStyledAttributes(attrs, R.styleable.StatusPillView) {
            status = Status.entries[getInt(R.styleable.StatusPillView_efStatus, Status.TODO.ordinal)]
        }
        paint()
    }

    fun set(status: Status, @StringRes text: Int) {
        this.status = status
        setText(text)
    }

    fun set(status: Status, text: CharSequence) {
        this.status = status
        setText(text)
    }

    private fun paint() {
        background = GradientDrawable().apply {
            cornerRadius = context.dp(999f)
            setColor(context.color(status.bg))
        }
        val size = context.dpInt(8)
        val d = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(context.color(status.dot))
            setSize(size, size)
        }
        dot = d
        setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null)
        updatePulse()
    }

    private fun updatePulse() {
        pulse?.cancel()
        pulse = null
        val d = dot ?: return
        d.alpha = 255
        if (status != Status.DOING || !isAttachedToWindow || !Motion.enabled) return
        pulse = ValueAnimator.ofInt(255, 70).apply {
            duration = 900
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.REVERSE
            addUpdateListener { d.alpha = it.animatedValue as Int }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        updatePulse()
    }

    override fun onDetachedFromWindow() {
        pulse?.cancel()
        pulse = null
        super.onDetachedFromWindow()
    }
}
