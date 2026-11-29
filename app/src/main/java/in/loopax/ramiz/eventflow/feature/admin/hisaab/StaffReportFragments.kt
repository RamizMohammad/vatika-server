package `in`.loopax.ramiz.eventflow.feature.admin.hisaab

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.util.Pair as APair
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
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
import `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabUi.methodPicker
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pickDate
import `in`.loopax.ramiz.eventflow.feature.admin.pickerField
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.widget.BarChartView
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

// ---------------------------------------------------------------- A45 staff pay

/** 'Monthly ₹12,000 · Paid till Jan' / '3 days × ₹800' / 'For the event ₹800'. */
private fun Fragment.payLine(r: StaffPayRow): String = when (r.payUnit) {
    "per_month" -> listOfNotNull(getString(R.string.monthly_pay_line, Money.inr(r.payAmount)), r.paidTill?.let { getString(R.string.paid_till, it) }).joinToString(" · ")
    "per_day" -> getString(R.string.days_times, r.units, Money.inr(r.payAmount))
    "per_event" -> getString(R.string.event_pay, Money.inr(r.payAmount))
    else -> getString(R.string.fixed_pay, Money.inr(r.payAmount))
}

class StaffPayFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var data: StaffPayOut? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(PayStaffSheet.RESULT, this) { _, _ -> if (view != null) load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.staff_pay))
        b.bottom.root.isVisible = AdminSession.can("money.pay")
        b.bottom.main.text = requireContext().bilingual(R.string.pay_staff)
        b.bottom.main.setOnClickListener { pickPerson() }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.hisaabApi.staff() }) {
                is ApiResult.Ok -> { data = r.value; build(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun build(d: StaffPayOut) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        if (d.rows.isEmpty()) {
            col.emptyArt(R.drawable.ill_people, getString(R.string.no_staff_pay), getString(R.string.no_staff_pay_line))
            return
        }
        col.padCard().text(getString(R.string.staff_to_pay_line, Money.inr(d.toPay)), R.style.TextAppearance_EventFlow_Title, colorRes = R.color.ef_money_to_pay)
        val chips = col.chipGroup(single = true)
        chips.chip(getString(R.string.chip_full_time), "full_time", type == "full_time")
        chips.chip(getString(R.string.chip_one_time), "one_time", type == "one_time")
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(box)
        fun rows() {
            box.removeAllViews()
            val shown = d.rows.filter { it.employmentType == type }
            if (shown.isEmpty()) { box.text(getString(R.string.no_people), R.style.TextAppearance_EventFlow_Body_Secondary, top = 12); return }
            val list = box.listCard(top = 12)
            shown.forEach { r ->
                val due = Money.parse(r.due).signum() > 0
                val adv = Money.parse(r.advance).signum() > 0
                list.addRow(
                    R.drawable.ic_person, r.name,
                    listOfNotNull(r.department, r.bookingTitle, payLine(r), if (adv) getString(R.string.advance_taken, Money.inr(r.advance)) else null).joinToString(" · "),
                    end = if (due) Money.inr(r.due) else "✓",
                    endColor = if (due) R.color.ef_money_to_pay else R.color.ef_money_received,
                    action = if (due && AdminSession.can("money.pay")) getString(R.string.pay_short) else null,
                    onAction = { PayStaffSheet.forRow(r).show(childFragmentManager, "pay") },
                    photo = if (r.hasPhoto) AdminUi.apiUrl(ctx, "admin/workers/${r.workerId}/photo") else null,
                ) { if (AdminSession.can("money.pay")) PayStaffSheet.forRow(r).show(childFragmentManager, "pay") }
            }
        }
        chips.onChecked { type = chips.checkedKey ?: "full_time"; rows() }
        rows()
    }

    private fun pickPerson() {
        val rows = data?.rows.orEmpty()
        if (rows.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pay_staff)
            .setItems(rows.map { "${it.name} · ${Money.inr(it.due)}" }.toTypedArray()) { _, which -> PayStaffSheet.forRow(rows[which]).show(childFragmentManager, "pay") }
            .show()
    }

    companion object {
        private var type = "full_time"
    }
}

/** Pay one person (or give an advance), then offer the WhatsApp line. */
class PayStaffSheet : BottomSheetDialogFragment() {

    private var date: LocalDate = Dates.today()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val a = requireArguments()
        val workerId = a.getString(ARG_ID)!!
        val name = a.getString(ARG_NAME).orEmpty()
        val due = a.getString(ARG_DUE).orEmpty()
        val scroll = NestedScrollView(ctx)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, p / 2, p, p) }
        scroll.addView(col)
        col.text(getString(R.string.pay_name, name), R.style.TextAppearance_EventFlow_Title, bottom = 4)
        val kind = col.chipGroup(single = true)
        kind.chip(getString(R.string.kind_pay), "pay", true)
        kind.chip(getString(R.string.kind_advance_staff), "advance")
        val amount = col.input("₹", Money.parse(due).takeIf { it.signum() > 0 }?.stripTrailingZeros()?.toPlainString(), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        amount.editText?.apply { textSize = 28f; gravity = Gravity.CENTER }
        val (method, reference) = col.methodPicker()
        lateinit var dateField: com.google.android.material.textfield.TextInputLayout
        dateField = col.pickerField(getString(R.string.paid_on), Dates.dayShort(date), R.drawable.ic_calendar_month) {
            pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d) }
        }
        val note = col.input(getString(R.string.field_notes_optional), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false
        val save = col.button(getString(R.string.save_payment), top = 16) {}
        save.setOnClickListener {
            val value = moneyInput(amount.value)
            if (value.isBlank() || value.toBigDecimal().signum() <= 0) { amount.error = getString(R.string.err_amount); return@setOnClickListener }
            if (method() == "cheque" && reference.value.isBlank()) { reference.error = getString(R.string.err_reference_cheque); return@setOnClickListener }
            save.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val api = ctx.container.hisaabApi
                val r = apiCall {
                    api.payStaff(StaffPayIn(workerId, value, kind.checkedKey ?: "pay", method(), reference.value.takeIf { method() != "cash" && it.isNotBlank() }, date.toString(), note.value.ifBlank { null }))
                }
                save.loading = false
                when (r) {
                    is ApiResult.Ok -> {
                        parentFragmentManager.setFragmentResult(RESULT, bundleOf())
                        col.removeAllViews()
                        col.character(R.drawable.ill_diya, top = 8, size = 96)
                        col.text(getString(R.string.staff_paid_done, Money.inr(r.value.amount), name), R.style.TextAppearance_EventFlow_Title, top = 4).gravity = Gravity.CENTER
                        col.button(getString(R.string.share_on_whatsapp), icon = R.drawable.ic_chat, top = 16) {
                            lifecycleScope.launch {
                                val s = apiCall { api.staffShare(workerId, r.value.id) }
                                AdminUi.whatsapp(ctx, (s as? ApiResult.Ok)?.value?.whatsappUrl)
                                dismiss()
                            }
                        }
                        col.button(getString(R.string.action_done), BrandButton.Role.TEXT, top = 4) { dismiss() }
                    }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
        return scroll
    }

    companion object {
        const val RESULT = "staff_paid"
        private const val ARG_ID = "worker_id"
        private const val ARG_NAME = "name"
        private const val ARG_DUE = "due"
        fun forRow(r: StaffPayRow) = PayStaffSheet().apply { arguments = bundleOf(ARG_ID to r.workerId, ARG_NAME to r.name, ARG_DUE to r.due) }
    }
}

// ---------------------------------------------------------------- A46 reports

private data class ReportDef(val kind: String, val label: Int, val line: Int, val icon: Int)

private val REPORTS = listOf(
    ReportDef("income_expenses", R.string.r_income_expenses, R.string.r_income_expenses_line, R.drawable.ic_account_balance),
    ReportDef("profit_per_event", R.string.r_profit_per_event, R.string.r_profit_per_event_line, R.drawable.ic_celebration),
    ReportDef("customer_dues", R.string.r_customer_dues, R.string.r_customer_dues_line, R.drawable.ic_groups),
    ReportDef("vendor_dues", R.string.r_vendor_dues, R.string.r_vendor_dues_line, R.drawable.ic_storefront),
    ReportDef("staff_payments", R.string.r_staff_payments, R.string.r_staff_payments_line, R.drawable.ic_badge),
    ReportDef("bookings", R.string.r_bookings, R.string.r_bookings_line, R.drawable.ic_event),
    ReportDef("day_book", R.string.r_day_book, R.string.r_day_book_line, R.drawable.ic_receipt_long),
    ReportDef("dg_diesel", R.string.r_dg_diesel, R.string.r_dg_diesel_line, R.drawable.ic_light_mode),
)

/** A46 Reports: a period, then one of the reports. */
class ReportsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.reports))
        b.state.showContent()
        build()
    }

    private fun range(key: String): kotlin.Pair<LocalDate, LocalDate> {
        val t = Dates.today()
        return when (key) {
            "last_month" -> {
                val s = t.withDayOfMonth(1).minusMonths(1)
                s to s.plusMonths(1).minusDays(1)
            }
            // Wedding season: October to March; the rest of the year is the off season.
            "season" -> when {
                t.monthValue >= 10 -> LocalDate.of(t.year, 10, 1) to t
                t.monthValue <= 3 -> LocalDate.of(t.year - 1, 10, 1) to t
                else -> LocalDate.of(t.year, 4, 1) to t
            }
            "custom" -> (start ?: t.withDayOfMonth(1)) to (end ?: t)
            else -> t.withDayOfMonth(1) to t
        }
    }

    private fun build() {
        val col = b.content
        col.removeAllViews()
        val chips = col.chipGroup(single = true, top = 0)
        listOf("this_month" to R.string.this_month_chip, "last_month" to R.string.last_month_chip, "season" to R.string.this_season, "custom" to R.string.pick_dates)
            .forEach { (k, l) -> chips.chip(getString(l), k, checked = k == period) }
        val (s, e) = range(period)
        col.text("${Dates.dayShort(s)} – ${Dates.dayShort(e)}", R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
        chips.onChecked {
            val k = chips.checkedKey ?: "this_month"
            if (k == "custom") pickRange() else { period = k; build() }
        }
        val list = col.listCard(top = 12)
        REPORTS.forEach { r ->
            list.addRow(r.icon, getString(r.label), getString(r.line)) {
                val (a, z) = range(period)
                AuthSession.push(findNavController(), R.id.report, bundleOf(ReportFragment.ARG_KIND to r.kind, ReportFragment.ARG_START to a.toString(), ReportFragment.ARG_END to z.toString()))
            }
        }
    }

    private fun pickRange() {
        val t = Dates.today()
        val toMs = { d: LocalDate -> d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }
        val picker = MaterialDatePicker.Builder.dateRangePicker()
            .setSelection(APair(toMs(start ?: t.withDayOfMonth(1)), toMs(end ?: t)))
            .build()
        picker.addOnPositiveButtonClickListener { sel ->
            val a = sel.first?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
            val z = sel.second?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
            if (a != null && z != null) {
                start = a; end = z; period = "custom"
            }
            if (view != null) build()
        }
        picker.addOnNegativeButtonClickListener { if (view != null) build() }
        picker.addOnCancelListener { if (view != null) build() }
        picker.show(childFragmentManager, "range")
    }

    companion object {
        private var period = "this_month"
        private var start: LocalDate? = null
        private var end: LocalDate? = null
    }
}

/** One report: three figures, a bar chart, the first rows, and Excel / PDF / WhatsApp. */
class ReportFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val kind get() = requireArguments().getString(ARG_KIND)!!
    private val start get() = requireArguments().getString(ARG_START)!!
    private val end get() = requireArguments().getString(ARG_END)!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val def = REPORTS.firstOrNull { it.kind == kind }
        b.bar.setUp(this, def?.let { getString(it.label) } ?: getString(R.string.reports))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.hisaabApi.report(kind, start, end) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(r: ReportOut) {
        val ctx = requireContext()
        b.bar.setUp(this, b.bar.title.text, "${Dates.parseDate(r.start)?.let(Dates::dayShort)} – ${Dates.parseDate(r.end)?.let(Dates::dayShort)}")
        val col = b.content
        col.removeAllViews()
        val figs = col.padCard().row(top = 0)
        r.figures.forEach { f ->
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            figs.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            box.text(f.label, R.style.TextAppearance_EventFlow_Label_Secondary)
            box.text(f.value, R.style.TextAppearance_EventFlow_LabelLarge).fontFeatureSettings = "tnum"
        }
        if (r.bars.isNotEmpty()) {
            val chart = BarChartView(ctx)
            chart.items = r.bars.map { BarChartView.Item(it.label, Money.parse(it.value), it.value2?.let(Money::parse)) }
            col.padCard(top = 12).addView(chart)
            if (r.bars.any { it.value2 != null }) {
                col.text("■ ${getString(R.string.came_in_short)}   ■ ${getString(R.string.went_out_short)}", R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
            }
        }

        if (AdminSession.can("reports.download")) {
            val actions = col.row(top = 16)
            actions.button(getString(R.string.excel), BrandButton.Role.OUTLINE, R.drawable.ic_download) { file("xlsx", FileFetch.XLSX) }
            actions.button(getString(R.string.pdf), BrandButton.Role.OUTLINE, R.drawable.ic_description) { file("pdf", FileFetch.PDF) }
            actions.button(getString(R.string.whatsapp), icon = R.drawable.ic_chat) {
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val s = apiCall { ctx.container.hisaabApi.reportShare(kind, start, end) }) {
                        is ApiResult.Ok -> AdminUi.whatsapp(ctx, s.value.whatsappUrl)
                        is ApiResult.Err -> b.root.showError(s.error)
                    }
                }
            }
        }

        col.sectionTitle(r.title)
        if (r.rows.isEmpty()) { col.emptyArt(R.drawable.ill_reports, getString(R.string.no_report_rows), top = 8); return }
        val list = col.listCard()
        r.rows.take(PREVIEW).forEach { row ->
            val money = row.drop(1).filter { it.startsWith("₹") || it.startsWith("-₹") }
            val rest = row.drop(1).filter { it.isNotBlank() && it !in money }
            list.addRow(null, row.first(), rest.joinToString(" · ").ifBlank { null }, end = money.lastOrNull(), endLine = money.dropLast(1).joinToString(" · ").ifBlank { null })
        }
        if (r.rows.size > PREVIEW) col.text(getString(R.string.report_rows_more, r.rows.size - PREVIEW), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)
    }

    private fun file(format: String, mime: String) {
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { FileFetch.fetch(ctx, "admin/reports/$kind/file?start=$start&end=$end&format=$format", "$kind-$start-$end.$format") }
            when (r) {
                is ApiResult.Ok -> FileFetch.open(ctx, r.value, mime)
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    companion object {
        const val ARG_KIND = "kind"
        const val ARG_START = "start"
        const val ARG_END = "end"
        private const val PREVIEW = 20
    }
}
