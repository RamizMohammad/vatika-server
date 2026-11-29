package `in`.loopax.ramiz.eventflow.feature.admin.hisaab

import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.ImageBytes
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.character
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.FileFetch
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabUi.methodPicker
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pair
import `in`.loopax.ramiz.eventflow.feature.admin.pickDate
import `in`.loopax.ramiz.eventflow.feature.admin.pickerField
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.indianPhone
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.math.BigDecimal
import java.time.LocalDate

private val canPay get() = AdminSession.can("money.pay")

/** A42 Vendors: who is owed what, search, To pay / Settled chips, '+ Add vendor'. */
class VendorsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var vendors: List<VendorOut> = emptyList()
    private lateinit var listBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(VendorSheet.RESULT, this) { _, _ -> if (view != null) load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.vendors))
        b.bottom.root.isVisible = canPay
        b.bottom.main.text = requireContext().bilingual(R.string.add_vendor)
        b.bottom.main.setOnClickListener { VendorSheet.add().show(childFragmentManager, "vendor") }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.hisaabApi.vendors() }) {
                is ApiResult.Ok -> { vendors = r.value; build(); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun build() {
        val col = b.content
        col.removeAllViews()
        if (vendors.isEmpty()) {
            col.emptyArt(R.drawable.ill_tent, getString(R.string.no_vendors), getString(R.string.no_vendors_line))
            return
        }
        val owing = vendors.filter { Money.parse(it.toPay).signum() > 0 }
        val total = owing.fold(BigDecimal.ZERO) { a, v -> a + Money.parse(v.toPay) }
        col.padCard().text(getString(R.string.vendors_to_pay_line, Money.inr(total), owing.size), R.style.TextAppearance_EventFlow_Title, colorRes = R.color.ef_money_to_pay)
        val q = col.input(getString(R.string.search_vendors), query, InputType.TYPE_CLASS_TEXT)
        q.setStartIconDrawable(R.drawable.ic_search)
        val chips = col.chipGroup(single = true)
        listOf("all" to R.string.chip_all, "to_pay" to R.string.chip_to_pay, "settled" to R.string.chip_settled)
            .forEach { (k, l) -> chips.chip(getString(l), k, checked = k == filter) }
        listBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)
        chips.onChecked { filter = chips.checkedKey ?: "all"; showRows() }
        q.editText?.doAfterTextChanged { query = q.value; showRows() }
        showRows()
    }

    private fun showRows() {
        listBox.removeAllViews()
        val s = query.trim().lowercase()
        val rows = vendors.filter { v ->
            val due = Money.parse(v.toPay).signum() > 0
            (filter == "all" || (filter == "to_pay" && due) || (filter == "settled" && !due)) &&
                (s.isEmpty() || v.name.lowercase().contains(s) || v.work.orEmpty().lowercase().contains(s))
        }
        if (rows.isEmpty()) return
        val list = listBox.listCard(top = 12)
        rows.forEach { v ->
            val due = Money.parse(v.toPay).signum() > 0
            list.addRow(
                R.drawable.ic_storefront, v.name, v.work,
                end = if (due) getString(R.string.to_pay_amount, Money.inr(v.toPay)) else "✓ " + getString(R.string.settled),
                endColor = if (due) R.color.ef_money_to_pay else R.color.ef_money_received,
                tone = if (v.isActive) null else R.color.ef_ink_3,
            ) { AuthSession.push(findNavController(), R.id.vendorAccount, bundleOf(VendorAccountFragment.ARG_ID to v.id)) }
        }
    }

    companion object {
        private var filter = "all"
        private var query = ""
    }
}

/** Add / change a vendor: name, work, phone, notes. */
class VendorSheet : BottomSheetDialogFragment() {

    private val vendor: VendorOut? get() = arguments?.getString(ARG_VENDOR)?.let { EfJson.decodeFromString(VendorOut.serializer(), it) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = NestedScrollView(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, p / 2, p, p) }
        scroll.addView(col)
        val v = vendor
        col.text(getString(if (v == null) R.string.add_vendor else R.string.edit_vendor), R.style.TextAppearance_EventFlow_Title, bottom = 4)
        val name = col.input(getString(R.string.field_vendor_name), v?.name)
        val work = col.input(getString(R.string.field_vendor_work), v?.work, helper = getString(R.string.field_vendor_work_hint))
        val phone = col.input(getString(R.string.field_phone), v?.phone, InputType.TYPE_CLASS_PHONE)
        val notes = col.input(getString(R.string.field_notes_optional), v?.notes, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 2)
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false
        val save = col.button(getString(if (v == null) R.string.add else R.string.save_changes), top = 16) {}
        save.setOnClickListener {
            if (name.value.length < 2) { name.error = getString(R.string.err_name_short); return@setOnClickListener }
            val p = phone.value.ifBlank { null }?.let { indianPhone(it) ?: run { phone.error = getString(R.string.err_invalid_phone); return@setOnClickListener } }
            save.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val api = ctx.container.hisaabApi
                val r = apiCall {
                    if (v == null) api.addVendor(VendorIn(name.value, work.value.ifBlank { null }, p, notes.value.ifBlank { null }))
                    else api.editVendor(v.id, VendorPatch(name = name.value, work = work.value, phone = p ?: "", notes = notes.value))
                }
                save.loading = false
                when (r) {
                    is ApiResult.Ok -> { parentFragmentManager.setFragmentResult(RESULT, bundleOf()); dismiss() }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
        if (v != null) col.dangerButton(getString(if (v.isActive) R.string.turn_off else R.string.turn_on_account)) {
            viewLifecycleOwner.lifecycleScope.launch {
                apiCall { ctx.container.hisaabApi.editVendor(v.id, VendorPatch(isActive = !v.isActive)) }
                parentFragmentManager.setFragmentResult(RESULT, bundleOf()); dismiss()
            }
        }
        return scroll
    }

    companion object {
        const val RESULT = "vendor_changed"
        private const val ARG_VENDOR = "vendor"
        fun add() = VendorSheet()
        fun edit(v: VendorOut) = VendorSheet().apply { arguments = bundleOf(ARG_VENDOR to EfJson.encodeToString(v)) }
    }
}

/** A43 Vendor account: bills, paid, to pay, the ledger with running balance, Add bill / Pay vendor. */
class VendorAccountFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var acc: VendorAccountOut? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(VendorBillSheet.RESULT, this) { _, _ -> if (view != null) load() }
        childFragmentManager.setFragmentResultListener(VendorSheet.RESULT, this) { _, _ -> if (view != null) load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.vendors))
        b.bottom.main.text = requireContext().bilingual(R.string.pay_vendor)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.payVendor, bundleOf(PayVendorFragment.ARG_ID to id)) }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.hisaabApi.vendor(id) }) {
                is ApiResult.Ok -> { acc = r.value; show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(a: VendorAccountOut) {
        val ctx = requireContext()
        val v = a.vendor
        b.bar.setUp(this, v.name, v.work, if (canPay) R.drawable.ic_edit else 0, getString(R.string.edit)) {
            VendorSheet.edit(v).show(childFragmentManager, "vendor")
        }
        b.bottom.root.isVisible = canPay && Money.parse(v.toPay).signum() > 0
        val col = b.content
        col.removeAllViews()

        if (v.phone != null) {
            val actions = col.row(top = 0)
            actions.button(getString(R.string.call), BrandButton.Role.OUTLINE, R.drawable.ic_call) { AdminUi.call(ctx, v.phone) }
            actions.button(getString(R.string.whatsapp), BrandButton.Role.OUTLINE, R.drawable.ic_chat) { AdminUi.whatsapp(ctx, null, v.phone) }
        }
        val figs = col.padCard(top = 12).row(top = 0)
        listOf(
            Triple(R.string.bills, v.bills, R.color.ef_ink),
            Triple(R.string.paid, v.paid, R.color.ef_money_received),
            Triple(R.string.chip_to_pay, v.toPay, R.color.ef_money_to_pay),
        ).forEach { (label, value, color) ->
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            figs.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            box.text(getString(label), R.style.TextAppearance_EventFlow_Label_Secondary)
            box.text(Money.inr(value), R.style.TextAppearance_EventFlow_LabelLarge, colorRes = color).fontFeatureSettings = "tnum"
        }
        if (canPay) col.button(getString(R.string.add_bill), BrandButton.Role.OUTLINE, R.drawable.ic_add, top = 12) {
            VendorBillSheet.add(v.id, a.bills.map { it.id }).show(childFragmentManager, "bill")
        }

        val chips = col.chipGroup(single = true, top = 16)
        listOf("all" to R.string.chip_all, "bill" to R.string.bills, "payment" to R.string.payments)
            .forEach { (k, l) -> chips.chip(getString(l), k, checked = k == filter) }
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(box)
        fun rows() {
            box.removeAllViews()
            val shown = a.ledger.filter { filter == "all" || it.kind == filter }
            if (shown.isEmpty()) { box.text(getString(R.string.no_ledger), R.style.TextAppearance_EventFlow_Body_Secondary, top = 8); return }
            val list = box.listCard(top = 8)
            shown.forEach { l ->
                val bill = l.kind == "bill"
                val row = list.addRow(
                    if (bill) R.drawable.ic_receipt_long else R.drawable.ic_payments,
                    l.line,
                    listOfNotNull(Dates.parseDate(l.entryDate)?.let(Dates::dayShort), l.method?.let { getString(AdminUi.payMethod(it)) }).joinToString(" · "),
                    end = (if (bill) "" else "−") + Money.inr(l.amount),
                    endColor = if (l.voided) R.color.ef_ink_3 else if (bill) R.color.ef_money_to_pay else R.color.ef_money_paid_out,
                    endLine = if (l.voided) getString(R.string.entry_cancelled) else getString(R.string.balance_after, Money.inr(l.balance)),
                    photo = if (l.hasPhoto) AdminUi.apiUrl(ctx, if (bill) "admin/hisaab/vendors/${v.id}/bills/${l.id}/photo" else "admin/hisaab/entries/${l.id}/photo") else null,
                ) { lineMenu(v, l) }
                if (l.voided) row.end.paintFlags = row.end.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
            }
        }
        chips.onChecked { filter = chips.checkedKey ?: "all"; rows() }
        rows()

        col.button(getString(R.string.download_statement), BrandButton.Role.TEXT, R.drawable.ic_download, top = 12) {
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { FileFetch.fetch(ctx, "admin/hisaab/vendors/${v.id}/statement.pdf", "statement-${v.id.take(8)}.pdf") }
                when (r) {
                    is ApiResult.Ok -> FileFetch.open(ctx, r.value, FileFetch.PDF)
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
    }

    private fun lineMenu(v: VendorOut, l: LedgerRow) {
        val ctx = requireContext()
        val bill = l.kind == "bill"
        val options = buildList {
            if (l.hasPhoto) add(getString(R.string.view_photo) to 1)
            if (canPay && !l.voided) add(getString(if (bill) R.string.cancel_bill else R.string.cancel_entry) to 2)
        }
        if (options.isEmpty()) return
        MaterialAlertDialogBuilder(ctx)
            .setTitle("${l.line} · ${Money.inr(l.amount)}")
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                when (options[which].second) {
                    1 -> HisaabUi.showPhoto(ctx, AdminUi.apiUrl(ctx, if (bill) "admin/hisaab/vendors/${v.id}/bills/${l.id}/photo" else "admin/hisaab/entries/${l.id}/photo"))
                    2 -> if (bill) cancelBill(v.id, l.id) else cancelEntry(l.id) { load() }
                }
            }
            .show()
    }

    private fun cancelBill(vendorId: String, billId: String) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val reason = box.input(getString(R.string.cancel_payment_reason), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val dialog = MaterialAlertDialogBuilder(ctx).setTitle(R.string.cancel_bill).setView(box)
            .setNegativeButton(R.string.action_keep, null).setPositiveButton(R.string.cancel_bill, null).show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (reason.value.length < 3) { reason.error = getString(R.string.cancel_payment_reason); return@setOnClickListener }
            dialog.dismiss()
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { ctx.container.hisaabApi.voidBill(vendorId, billId, HVoidIn(reason.value)) }) {
                    is ApiResult.Ok -> { acc = r.value; show(r.value); showSaved() }
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
        private var filter = "all"
    }
}

/** Add a vendor bill: what for, amount, date, booking, photo. */
class VendorBillSheet : BottomSheetDialogFragment() {

    private var photo: Uri? = null
    private var preview: ImageView? = null
    private var date: LocalDate = Dates.today()
    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { photo = uri; preview?.apply { isVisible = true; setImageURI(uri) } }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val args = requireArguments()
        val vendorId = args.getString(ARG_VENDOR)!!
        val before = args.getStringArray(ARG_BEFORE).orEmpty().toSet()
        val scroll = NestedScrollView(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, p / 2, p, p) }
        scroll.addView(col)
        col.text(getString(R.string.add_bill), R.style.TextAppearance_EventFlow_Title, bottom = 4)
        val what = col.input(getString(R.string.field_bill_what), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val amount = col.input("₹", null, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        lateinit var dateField: com.google.android.material.textfield.TextInputLayout
        dateField = col.pickerField(getString(R.string.field_bill_date), Dates.dayShort(date), R.drawable.ic_calendar_month) {
            pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d) }
        }
        val bookingBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; isVisible = false }
        col.addView(bookingBox)
        bookingBox.text(getString(R.string.for_booking_optional), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
        val booking = bookingBox.chipGroup(single = true, required = false)
        viewLifecycleOwner.lifecycleScope.launch {
            val today = Dates.today()
            val cards = (apiCall { ctx.container.adminApi.bookingCards() } as? ApiResult.Ok)?.value.orEmpty()
                .filter { it.status != "cancelled" && (Dates.parseDate(it.endDate) ?: today) >= today.minusDays(60) }.sortedBy { it.startDate }
            cards.forEach { bk -> booking.chip("${bk.title} · ${Dates.parseDate(bk.startDate)?.let(Dates::dayShort).orEmpty()}", bk.id) }
            bookingBox.isVisible = cards.isNotEmpty()
        }
        col.button(getString(R.string.add_bill_photo), BrandButton.Role.OUTLINE, R.drawable.ic_add_a_photo, top = 12) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        preview = ImageView(ctx).apply { isVisible = false; adjustViewBounds = true; maxHeight = ctx.dpInt(160) }
        col.addView(preview)
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false
        val save = col.button(getString(R.string.add), top = 16) {}
        save.setOnClickListener {
            if (what.value.length < 2) { what.error = getString(R.string.err_description); return@setOnClickListener }
            val value = moneyInput(amount.value)
            if (value.isBlank() || value.toBigDecimal().signum() <= 0) { amount.error = getString(R.string.err_amount); return@setOnClickListener }
            save.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val api = ctx.container.hisaabApi
                val r = apiCall { api.addBill(vendorId, VendorBillIn(what.value, value, date.toString(), booking.checkedKey)) }
                if (r is ApiResult.Ok) {
                    val newId = r.value.bills.map { it.id }.firstOrNull { it !in before }
                    val uri = photo
                    if (newId != null && uri != null) apiCall { api.billPhoto(vendorId, newId, ImageBytes.part(ImageBytes.fromUri(ctx, uri))) }
                }
                save.loading = false
                when (r) {
                    is ApiResult.Ok -> { parentFragmentManager.setFragmentResult(RESULT, bundleOf()); dismiss() }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
        return scroll
    }

    companion object {
        const val RESULT = "vendor_bill_added"
        private const val ARG_VENDOR = "vendor_id"
        private const val ARG_BEFORE = "before"
        fun add(vendorId: String, existing: List<String>) = VendorBillSheet().apply {
            arguments = bundleOf(ARG_VENDOR to vendorId, ARG_BEFORE to existing.toTypedArray())
        }
    }
}

/** A44 Pay vendor: tick unpaid bills (or Pay all), amount, paid by, date, proof; then the WhatsApp line. */
class PayVendorFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var photo: Uri? = null
    private var preview: ImageView? = null
    private var date: LocalDate = Dates.today()
    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { photo = uri; preview?.apply { isVisible = true; setImageURI(uri) } }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.pay_vendor))
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.hisaabApi.vendor(id) }) {
                is ApiResult.Ok -> { form(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { findNavController().navigateUp() }
            }
        }
    }

    private fun form(a: VendorAccountOut) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        val v = a.vendor
        col.chipGroup(single = false, required = false, top = 0).chip("${v.name} · ${getString(R.string.to_pay_amount, Money.inr(v.toPay))}", "v").isCheckable = false

        val amount = col.input("₹", null, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, top = 12)
        amount.editText?.apply { textSize = 32f; gravity = Gravity.CENTER }
        val quick = col.chipGroup(single = false, required = false, top = 4)
        quick.chip(getString(R.string.pay_all), "all").apply { isCheckable = false }.setOnClickListener {
            amount.value = Money.parse(v.toPay).stripTrailingZeros().toPlainString()
        }

        val unpaid = a.bills.filter { !it.voided && Money.parse(it.unpaid).signum() > 0 }
        val selected = mutableSetOf<String>()
        if (unpaid.isNotEmpty()) {
            col.sectionTitle(getString(R.string.unpaid_bills))
            val card = col.padCard(top = 0)
            unpaid.forEach { bl ->
                val cb = MaterialCheckBox(ctx)
                cb.text = "${bl.description} · ${Dates.parseDate(bl.billDate)?.let(Dates::dayShort).orEmpty()} · ${getString(R.string.unpaid_amount, Money.inr(bl.unpaid))}"
                cb.setOnCheckedChangeListener { _, on ->
                    if (on) selected += bl.id else selected -= bl.id
                    val sum = unpaid.filter { it.id in selected }.fold(BigDecimal.ZERO) { s, x -> s + Money.parse(x.unpaid) }
                    if (sum.signum() > 0) amount.value = sum.stripTrailingZeros().toPlainString()
                }
                card.addView(cb)
            }
        }
        val (method, reference) = col.methodPicker("upi")
        lateinit var dateField: com.google.android.material.textfield.TextInputLayout
        dateField = col.pickerField(getString(R.string.paid_on), Dates.dayShort(date), R.drawable.ic_calendar_month) {
            pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d) }
        }
        col.button(getString(R.string.add_payment_proof), BrandButton.Role.OUTLINE, R.drawable.ic_add_a_photo, top = 12) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        preview = ImageView(ctx).apply { isVisible = false; adjustViewBounds = true; maxHeight = ctx.dpInt(160) }
        col.addView(preview)
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.bottom.main.text = ctx.bilingual(R.string.save_payment)
        b.bottom.main.setOnClickListener {
            error.isVisible = false
            val value = moneyInput(amount.value)
            if (value.isBlank() || value.toBigDecimal().signum() <= 0) { amount.error = getString(R.string.err_amount); return@setOnClickListener }
            if (method() == "cheque" && reference.value.isBlank()) { reference.error = getString(R.string.err_reference_cheque); return@setOnClickListener }
            val body = VendorPayIn(value, method(), reference.value.takeIf { method() != "cash" && it.isNotBlank() }, date.toString(), null, selected.toList())
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val api = ctx.container.hisaabApi
                val r = apiCall { api.payVendor(v.id, body) }
                if (r is ApiResult.Ok) photo?.let { uri -> apiCall { api.entryPhoto(r.value.entry.id, ImageBytes.part(ImageBytes.fromUri(ctx, uri))) } }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> done(r.value)
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
    }

    private fun done(p: VendorPaid) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        col.character(R.drawable.ill_diya, top = 32, size = 96)
        col.text(getString(R.string.paid_to, Money.inr(p.entry.amount), p.vendor.name), R.style.TextAppearance_EventFlow_Headline, top = 8).gravity = Gravity.CENTER
        val left = Money.parse(p.vendor.toPay)
        col.text(if (left.signum() <= 0) getString(R.string.nothing_left) else getString(R.string.still_to_pay, Money.inr(left)), R.style.TextAppearance_EventFlow_Body_Secondary, top = 4).gravity = Gravity.CENTER
        col.button(getString(R.string.action_done), BrandButton.Role.TEXT, top = 24) { findNavController().navigateUp() }
        b.bottom.main.setIconResource(R.drawable.ic_chat)
        b.bottom.main.text = ctx.bilingual(R.string.share_on_whatsapp)
        b.bottom.main.setOnClickListener { AdminUi.whatsapp(ctx, p.share.whatsappUrl, p.vendor.phone) }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
