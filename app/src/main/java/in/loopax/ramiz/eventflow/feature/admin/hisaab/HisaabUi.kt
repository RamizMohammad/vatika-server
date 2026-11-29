package `in`.loopax.ramiz.eventflow.feature.admin.hisaab

import android.content.Context
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import coil.load
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.text
import android.text.InputType

/** Labels and icons for Hisaab categories (money entries) and booking payment kinds. */
object HisaabUi {
    data class Cat(val key: String, @StringRes val label: Int, @DrawableRes val icon: Int)

    /** A40 'What for?' tiles. vendor_bill / staff_pay / booking_payment open their own screens. */
    val OUT = listOf(
        Cat("vendor_bill", R.string.c_vendor_bill, R.drawable.ic_storefront),
        Cat("staff_pay", R.string.c_staff_pay, R.drawable.ic_badge),
        Cat("diesel", R.string.c_diesel, R.drawable.ic_light_mode),
        Cat("electricity", R.string.c_electricity, R.drawable.ic_lightbulb),
        Cat("repairs", R.string.c_repairs, R.drawable.ic_engineering),
        Cat("groceries", R.string.c_groceries, R.drawable.ic_local_dining),
        Cat("cleaning", R.string.c_cleaning, R.drawable.ic_task_alt),
        Cat("other_out", R.string.c_other, R.drawable.ic_category),
    )
    val IN = listOf(
        Cat("booking_payment", R.string.c_booking_payment, R.drawable.ic_event_available),
        Cat("room_rent", R.string.c_room_rent, R.drawable.ic_bed),
        Cat("other_in", R.string.c_other, R.drawable.ic_category),
    )

    @StringRes
    fun label(category: String): Int = when (category) {
        "vendor_payment" -> R.string.c_vendor_payment
        "staff_pay" -> R.string.c_staff_pay
        "staff_advance" -> R.string.c_staff_advance
        "diesel" -> R.string.c_diesel
        "electricity" -> R.string.c_electricity
        "repairs" -> R.string.c_repairs
        "groceries" -> R.string.c_groceries
        "cleaning" -> R.string.c_cleaning
        "room_rent" -> R.string.c_room_rent
        "advance", "installment", "final", "refund" -> AdminUi.payKind(category)
        else -> R.string.c_other
    }

    @DrawableRes
    fun icon(category: String): Int = when (category) {
        "vendor_payment" -> R.drawable.ic_storefront
        "staff_pay", "staff_advance" -> R.drawable.ic_badge
        "advance", "installment", "final" -> R.drawable.ic_payments
        "refund" -> R.drawable.ic_money_off
        else -> (OUT + IN).firstOrNull { it.key == category }?.icon ?: R.drawable.ic_receipt_long
    }

    /** '+₹1,00,000' in green or '−₹6,500' in red. */
    fun signed(direction: String, amount: String): String = (if (direction == "in") "+" else "−") + Money.inr(amount)

    fun color(direction: String): Int = if (direction == "in") R.color.ef_money_received else R.color.ef_money_paid_out

    /** 'Paid by' chips with a reference field shown for everything but cash. Returns (method getter, reference field). */
    fun ViewGroup.methodPicker(selected: String = "cash", top: Int = 16): Pair<() -> String, TextInputLayout> {
        text(context.getString(R.string.paid_by), R.style.TextAppearance_EventFlow_Label_Secondary, top = top)
        val g: ChipGroup = chipGroup(single = true)
        listOf("cash", "upi", "bank", "cheque").forEach { m -> g.chip(context.getString(AdminUi.payMethod(m)), m, checked = m == selected) }
        val ref = input(context.getString(R.string.reference), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, helper = context.getString(R.string.reference_hint))
        ref.isVisible = selected != "cash"
        g.onChecked { ref.isVisible = g.checkedKey != "cash" }
        return Pair({ g.checkedKey ?: "cash" }, ref)
    }

    /** Full-screen-ish look at a bill photo or payment proof. */
    fun showPhoto(ctx: Context, url: String) {
        val iv = ImageView(ctx).apply {
            adjustViewBounds = true
            val p = ctx.dpInt(8); setPadding(p, p, p, p)
        }
        iv.load(url) { placeholder(R.drawable.ic_receipt_long); error(R.drawable.ic_error) }
        val box = LinearLayout(ctx).apply { addView(iv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        MaterialAlertDialogBuilder(ctx).setView(box).setPositiveButton(R.string.action_close, null).show()
    }
}
