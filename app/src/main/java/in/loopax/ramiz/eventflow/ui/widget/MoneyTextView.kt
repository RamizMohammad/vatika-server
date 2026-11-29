package `in`.loopax.ramiz.eventflow.ui.widget

import android.content.Context
import android.util.AttributeSet
import androidx.core.content.withStyledAttributes
import com.google.android.material.textview.MaterialTextView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.ui.color
import java.math.BigDecimal

/**
 * Money as a hero: Indian format (₹18,50,000), tabular figures, and the money colour of its kind
 * (received green, paid out red, to receive gold, to pay violet). Set the size with textAppearance,
 * e.g. TextAppearance.EventFlow.MetricLarge.
 */
class MoneyTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : MaterialTextView(context, attrs) {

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
            field = value
            render()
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
