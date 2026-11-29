package `in`.loopax.ramiz.eventflow.feature.admin.bill

import android.graphics.Paint
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.BillOut
import `in`.loopax.ramiz.eventflow.feature.admin.DiscountIn
import `in`.loopax.ramiz.eventflow.feature.admin.PaymentOut
import `in`.loopax.ramiz.eventflow.feature.admin.VoidIn
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pair
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch

/** A21 Bill: costs grouped by event, totals with discount and GST, the payments, and 'Add payment'. */
class BillFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var bill: BillOut? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(BillItemSheet.RESULT, this) { _, _ -> load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.bill), null, R.drawable.ic_description, getString(R.string.documents)) {
            AuthSession.push(findNavController(), R.id.documents, bundleOf(DocumentsFragment.ARG_ID to id))
        }
        b.bottom.main.text = requireContext().bilingual(R.string.add_payment)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.payment, bundleOf(PaymentFragment.ARG_ID to id)) }
        load()
    }

    private fun load() {
        if (view == null) return
        if (bill == null) b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.adminApi.bill(id) }) {
                is ApiResult.Ok -> {
                    bill = r.value
                    show(r.value)
                    b.state.showContent()
                }
                is ApiResult.Err -> if (bill == null) b.state.showError(r.error) { load() } else b.root.showError(r.error)
            }
        }
    }

    private fun show(bill: BillOut) {
        val edit = AdminSession.canEditMoney
        b.bar.setUp(this, getString(R.string.bill), "${bill.title} · ${bill.ref}", R.drawable.ic_description, getString(R.string.documents)) {
            AuthSession.push(findNavController(), R.id.documents, bundleOf(DocumentsFragment.ARG_ID to id))
        }
        b.bottom.root.isVisible = edit
        val col = b.content
        col.removeAllViews()
        val events = bill.groups.filter { it.eventId != null }.map { it.eventId!! to it.title }

        if (bill.groups.all { it.items.isEmpty() }) {
            col.text(getString(R.string.bill_empty), R.style.TextAppearance_EventFlow_Title)
            col.text(getString(R.string.bill_empty_line), R.style.TextAppearance_EventFlow_Body_Secondary, top = 4)
        }
        bill.groups.forEach { g ->
            if (g.items.isEmpty() && !edit) return@forEach
            val title = if (g.eventId == null) getString(R.string.general) else g.title
            col.sectionTitle(listOfNotNull(title, Dates.parseDate(g.eventDate)?.let(Dates::dayShort)).joinToString(" · "))
            if (g.items.isNotEmpty()) {
                val list = col.listCard()
                g.items.forEach { item ->
                    val qty = Money.parse(item.quantity).stripTrailingZeros().toPlainString()
                    val unit = item.unit?.let { BillItemSheet.unitLabel(requireContext(), it) }
                    list.addRow(
                        null, item.description,
                        listOfNotNull(
                            getString(AdminUi.category(item.category)),
                            "$qty${unit?.let { " $it" }.orEmpty()} × ${Money.inr(item.unitPrice)}",
                            Money.parse(item.taxRate).takeIf { it.signum() > 0 }?.let { "${getString(R.string.gst)} ${it.stripTrailingZeros().toPlainString()}%" },
                        ).joinToString(" · "),
                        end = Money.inr(item.amount),
                        onClick = if (edit) ({ BillItemSheet.edit(id, item, events, bill.gstEnabled).show(childFragmentManager, "item") }) else null,
                    )
                }
                col.pair(getString(R.string.subtotal), Money.inr(g.subtotal), top = 8)
            }
            if (edit) col.button(getString(R.string.add_item), BrandButton.Role.TEXT, R.drawable.ic_add, top = 0) {
                BillItemSheet.add(id, g.eventId, events, bill.gstEnabled).show(childFragmentManager, "item")
            }
        }

        // Totals
        col.sectionTitle(getString(R.string.total))
        val t = col.padCard()
        t.pair(getString(R.string.subtotal), Money.inr(bill.totals.subtotal), top = 0)
        if (Money.parse(bill.totals.taxTotal).signum() > 0) t.pair(getString(R.string.gst), Money.inr(bill.totals.taxTotal))
        val disc = t.pair(getString(R.string.discount), "− " + Money.inr(bill.totals.discount))
        if (edit) {
            disc.setBackgroundResource(android.R.drawable.list_selector_background)
            disc.setOnClickListener { discount(bill) }
        }
        t.pair(getString(R.string.total), Money.inr(bill.totals.total), strong = true, top = 8)
        t.pair(getString(R.string.received), Money.inr(bill.totals.received), valueColor = R.color.ef_money_received)
        val bal = Money.parse(bill.totals.balance)
        t.pair(getString(R.string.balance), Money.inr(bal), strong = true, valueColor = if (bal.signum() > 0) R.color.ef_money_to_receive else null)
        bill.invoiceNo?.let { t.text("${getString(R.string.invoice)} $it", R.style.TextAppearance_EventFlow_Label_Secondary, top = 8) }

        // Payments
        col.sectionTitle(getString(R.string.money_received))
        if (bill.payments.isEmpty()) col.text(getString(R.string.no_receipts), R.style.TextAppearance_EventFlow_Body_Secondary)
        else {
            val list = col.listCard()
            bill.payments.sortedByDescending { it.paidOn }.forEach { p ->
                val refund = p.kind == "refund"
                val row = list.addRow(
                    if (refund) R.drawable.ic_money_off else R.drawable.ic_payments,
                    "${getString(AdminUi.payKind(p.kind))} · ${getString(AdminUi.payMethod(p.method))}",
                    listOfNotNull(Dates.parseDate(p.paidOn)?.let(Dates::dayShort), getString(R.string.receipt_no, p.receiptNo), p.reference).joinToString(" · "),
                    end = (if (refund) "− " else "") + Money.inr(p.amount),
                    endColor = if (p.voided) R.color.ef_ink_3 else if (refund) R.color.ef_money_paid_out else R.color.ef_money_received,
                    endLine = if (p.voided) getString(R.string.cancelled) else null,
                    tone = if (p.voided) R.color.ef_ink_3 else R.color.ef_money_received,
                ) { paymentMenu(p) }
                if (p.voided) row.end.paintFlags = row.end.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            }
        }
        col.text(getString(R.string.doc_note), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
    }

    private fun discount(bill: BillOut) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val field = box.input(getString(R.string.discount) + " (₹)", Money.parse(bill.totals.discount).stripTrailingZeros().toPlainString(), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.set_discount)
            .setView(box)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save) { _, _ ->
                val amount = moneyInput(field.value).ifBlank { "0" }
                val c = ctx.container
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { c.adminApi.setDiscount(id, DiscountIn(amount)) }) {
                        is ApiResult.Ok -> {
                            this@BillFragment.bill = r.value; show(r.value); showSaved()
                        }
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }
            .show()
    }

    private fun paymentMenu(p: PaymentOut) {
        val ctx = requireContext()
        val options = mutableListOf(getString(R.string.view_receipt) to 1, getString(R.string.send_receipt_wa) to 2)
        if (AdminSession.canEditMoney && !p.voided) options += getString(R.string.cancel_payment) to 3
        MaterialAlertDialogBuilder(ctx)
            .setTitle("${getString(AdminUi.payKind(p.kind))} · ${Money.inr(p.amount)}")
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                when (options[which].second) {
                    1 -> AuthSession.push(findNavController(), R.id.documents, bundleOf(DocumentsFragment.ARG_ID to id, DocumentsFragment.ARG_PAYMENT to p.id))
                    2 -> viewLifecycleOwner.lifecycleScope.launch {
                        when (val r = apiCall { ctx.container.adminApi.share(id, "receipt", p.id) }) {
                            is ApiResult.Ok -> AdminUi.whatsapp(ctx, r.value.whatsappUrl)
                            is ApiResult.Err -> b.root.showError(r.error)
                        }
                    }
                    3 -> voidPayment(p)
                }
            }
            .show()
    }

    private fun voidPayment(p: PaymentOut) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val pad = ctx.dpInt(20); setPadding(pad, 0, pad, 0) }
        box.note(getString(R.string.cancel_payment_reason), warn = true, top = 0)
        val reason = box.input(getString(R.string.notes), type = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.cancel_payment)
            .setView(box)
            .setNegativeButton(R.string.action_keep, null)
            .setPositiveButton(R.string.cancel_payment, null)
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (reason.value.length < 3) {
                reason.error = getString(R.string.cancel_payment_reason); return@setOnClickListener
            }
            dialog.dismiss()
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { ctx.container.adminApi.voidPayment(id, p.id, VoidIn(reason.value)) }) {
                    is ApiResult.Ok -> {
                        bill = r.value; show(r.value); showSaved()
                    }
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
