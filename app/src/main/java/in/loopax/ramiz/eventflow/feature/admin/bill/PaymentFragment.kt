package `in`.loopax.ramiz.eventflow.feature.admin.bill

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.character
import `in`.loopax.ramiz.eventflow.feature.admin.BillOut
import `in`.loopax.ramiz.eventflow.feature.admin.PaymentCreated
import `in`.loopax.ramiz.eventflow.feature.admin.PaymentIn
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pickDate
import `in`.loopax.ramiz.eventflow.feature.admin.pickerField
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A23 Money received (amount, kind, method, reference, date) and A24 the saved receipt state. */
class PaymentFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var paidOn: LocalDate = Dates.today()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.money_received))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.bill(id) }) {
                is ApiResult.Ok -> {
                    form(r.value)
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun form(bill: BillOut) {
        val col = b.content
        col.removeAllViews()
        val balance = Money.parse(bill.totals.balance)
        b.bar.setUp(this, getString(R.string.money_received), getString(R.string.balance_chip, bill.title, Money.inr(balance)))

        val amount = col.input("₹", null, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, top = 0)
        amount.editText?.textSize = 28f
        if (balance.signum() > 0) {
            val quick = col.chipGroup(single = false, required = false, top = 4)
            quick.chip("${getString(R.string.full_balance)} · ${Money.inr(balance)}", "full").setOnClickListener {
                amount.value = balance.stripTrailingZeros().toPlainString()
                (it as com.google.android.material.chip.Chip).isChecked = false
            }
        }

        val kinds = col.chipGroup(single = true, top = 16)
        val firstKind = if (Money.parse(bill.totals.received).signum() == 0) "advance" else "installment"
        listOf("advance", "installment", "final", "refund").forEach { k -> kinds.chip(getString(AdminUi.payKind(k)), k, checked = k == firstKind) }

        col.text(getString(R.string.how_paid), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val methods = col.chipGroup(single = true)
        listOf("cash", "upi", "bank", "cheque", "other").forEach { m -> methods.chip(getString(AdminUi.payMethod(m)), m, checked = m == "upi") }
        val reference = col.input(getString(R.string.reference), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, helper = getString(R.string.reference_hint))
        methods.onChecked { reference.isVisible = methods.checkedKey != "cash" }

        lateinit var dateField: com.google.android.material.textfield.TextInputLayout
        dateField = col.pickerField(getString(R.string.paid_on), Dates.dayShort(paidOn), R.drawable.ic_calendar_month) {
            pickDate(paidOn) { d -> paidOn = d; dateField.value = Dates.dayShort(d) }
        }
        val note = col.input(getString(R.string.field_notes_optional), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        var sendWa = true
        col.switchRow(getString(R.string.send_receipt_wa), true, top = 16) { sendWa = it }
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.bottom.main.text = requireContext().bilingual(R.string.save_payment)
        b.bottom.main.setOnClickListener {
            error.isVisible = false
            val value = moneyInput(amount.value)
            if (value.isBlank() || value.toBigDecimal().signum() <= 0) {
                amount.error = getString(R.string.err_amount); return@setOnClickListener
            }
            val body = PaymentIn(
                amount = value,
                kind = kinds.checkedKey ?: "installment",
                method = methods.checkedKey ?: "cash",
                reference = reference.value.takeIf { reference.isVisible && it.isNotBlank() },
                paidOn = paidOn.toString(),
                note = note.value.ifBlank { null },
            )
            val c = requireContext().container
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { c.adminApi.addPayment(id, body) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> {
                        saved(r.value)
                        if (sendWa) AdminUi.whatsapp(requireContext(), r.value.receipt.whatsappUrl)
                    }
                    is ApiResult.Err -> {
                        error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true
                    }
                }
            }
        }
    }

    /** A24: calm confirmation, the receipt number and the new balance. */
    private fun saved(p: PaymentCreated) {
        val col = b.content
        col.removeAllViews()
        b.bar.setUp(this, getString(R.string.money_received))
        val refund = p.payment.kind == "refund"
        val card = col.padCard(top = 24)
        card.character(R.drawable.ill_diya, top = 0, size = 96)
        card.text(
            getString(if (refund) R.string.refunded_amount else R.string.received_amount, Money.inr(p.payment.amount)),
            R.style.TextAppearance_EventFlow_Headline, top = 4,
        ).gravity = Gravity.CENTER
        card.text(
            "${getString(AdminUi.payMethod(p.payment.method))} · ${Dates.parseDate(p.payment.paidOn)?.let(Dates::dayShort).orEmpty()}",
            R.style.TextAppearance_EventFlow_Body_Secondary,
        ).gravity = Gravity.CENTER
        card.text(getString(R.string.receipt_no, p.payment.receiptNo), R.style.TextAppearance_EventFlow_Label, top = 8).gravity = Gravity.CENTER
        card.text(getString(R.string.balance_now, Money.inr(p.totals.balance)), R.style.TextAppearance_EventFlow_LabelLarge, top = 12, colorRes = R.color.ef_money_to_receive).gravity = Gravity.CENTER
        if (p.overpaid) col.note(getString(R.string.overpaid_note), warn = true)

        col.button(getString(R.string.send_receipt_wa), BrandButton.Role.OUTLINE, R.drawable.ic_chat, top = 24) {
            AdminUi.whatsapp(requireContext(), p.receipt.whatsappUrl)
        }
        col.button(getString(R.string.view_receipt), BrandButton.Role.OUTLINE, R.drawable.ic_receipt) {
            val opts = NavOptions.Builder().setPopUpTo(R.id.payment, true)
                .setEnterAnim(R.anim.ef_enter).setExitAnim(R.anim.ef_exit)
                .setPopEnterAnim(R.anim.ef_pop_enter).setPopExitAnim(R.anim.ef_pop_exit).build()
            findNavController().navigate(R.id.documents, bundleOf(DocumentsFragment.ARG_ID to id, DocumentsFragment.ARG_PAYMENT to p.payment.id), opts)
        }
        b.bottom.main.text = requireContext().bilingual(R.string.action_done)
        b.bottom.main.setOnClickListener { findNavController().navigateUp() }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
