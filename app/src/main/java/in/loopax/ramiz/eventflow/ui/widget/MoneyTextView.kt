package `in`.loopax.ramiz.eventflow.ui.widget

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.animation.DecelerateInterpolator
import androidx.core.content.withStyledAttributes
import com.google.android.material.textview.MaterialTextView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.ui.motion.Motion
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Money as a hero: Indian format (₹18,50,000), tabular figures, and the money colour of its kind
 * (received green, paid out red, to receive gold, to pay violet). Set the size with textAppearance,
 * e.g. TextAppearance.EventFlow.MetricLarge. [animateTo] counts the amount up like a meter.
 */
class MoneyTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MaterialTextView(context, attrs) {

    // Declared first: init sets 'amount', whose setter uses this.
    private var counter: ValueAnimator? = null

    enum class Kind(val color: Int) {
        PLAIN(R.color.ef_ink),
        RECEIVED(R.color.ef_money_received),
        PAID_OUT(R.color.ef_money_paid_out),
        TO_RECEIVE(R.color.ef_money_to_receive),
        TO_PAY(R.color.ef_money_to_pay),
    }

    var kind: Kind = Kind.PLAIN
        set(value) {
            field = value
            setTextColor(context.color(value.color))
        }

    /** Short form (₹18.5L) for tight spaces. */
    var compact: Boolean = false
        set(value) {
            field = value
            render()
        }

    var amount: BigDecimal = BigDecimal.ZERO
        set(value) {
            stopCounter()
            field = value
            render()
        }

    /**
     * Counts from the amount shown now up (or down) to [value] in about a second, then shows the exact
     * figure. Same amount, compact form or animations off: just shows it.
     */
    fun animateTo(value: BigDecimal) {
        val from = amount
        if (!Motion.enabled || compact || from.compareTo(value) == 0) {
            amount = value
            return
        }
        stopCounter()
        val diff = value.subtract(from)
        val a = ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1100
        a.interpolator = DecelerateInterpolator(2.2f)
        a.addUpdateListener {
            val f = BigDecimal((it.animatedValue as Float).toDouble())
            text = Money.inr(from.add(diff.multiply(f)).setScale(0, RoundingMode.HALF_UP))
        }
        a.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (counter !== animation) return
                counter = null
                amount = value
            }
        })
        counter = a
        contentDescription = Money.inr(value)
        a.start()
    }

    private fun stopCounter() {
        val c = counter ?: return
        counter = null
        c.cancel()
    }

    init {
        fontFeatureSettings = "tnum"
        context.withStyledAttributes(attrs, R.styleable.MoneyTextView) {
            kind = Kind.entries[getInt(R.styleable.MoneyTextView_efMoney, 0)]
            compact = getBoolean(R.styleable.MoneyTextView_efCompact, false)
            getString(R.styleable.MoneyTextView_efAmount)?.let { amount = Money.parse(it) }
        }
    }

    fun setAmount(value: String?) {
        amount = Money.parse(value)
    }

    fun setAmount(value: String?, kind: Kind) {
        this.kind = kind
        setAmount(value)
    }

    private fun render() {
        text = if (compact) Money.compact(amount) else Money.inr(amount)
        contentDescription = Money.inr(amount)
    }
}
