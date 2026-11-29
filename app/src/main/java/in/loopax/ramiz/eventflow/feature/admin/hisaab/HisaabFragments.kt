package `in`.loopax.ramiz.eventflow.feature.admin.hisaab

import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.ImageBytes
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.BookingCard
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.bill.PaymentFragment
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabUi.methodPicker
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.note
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
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/** Asks for a reason, then cancels a money entry (never deleted). */
internal fun Fragment.cancelEntry(id: String, onDone: () -> Unit) {
    val ctx = requireContext()
    val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
    val reason = box.input(getString(R.string.cancel_payment_reason), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
    val dialog = MaterialAlertDialogBuilder(ctx)
        .setTitle(R.string.cancel_entry)
        .setView(box)
        .setNegativeButton(R.string.action_keep, null)
        .setPositiveButton(R.string.cancel_entry, null)
        .show()
    dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
        if (reason.value.length < 3) { reason.error = getString(R.string.cancel_payment_reason); return@setOnClickListener }
        dialog.dismiss()
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { ctx.container.hisaabApi.voidEntry(id, HVoidIn(reason.value)) }) {
                is ApiResult.Ok -> { showSaved(); onDone() }
                is ApiResult.Err -> view?.showError(r.error)
            }
        }
    }
}

/** A39 Hisaab: day or month, came in / went out, cash in hand, dues, and the entries. */
class HisaabFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        b.bar.root.isVisible = false
        b.tabBar.root.isVisible = true
        b.tabBar.setUp(this, requireContext().bilingual(R.string.hisaab))
        b.bottom.main.text = requireContext().bilingual(R.string.add_entry)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.addEntry) }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            b.tabBar.setUp(this@HisaabFragment, requireContext().bilingual(R.string.hisaab))
            if (!AdminSession.canSeeMoney) {
                b.bottom.root.isVisible = false
                b.state.showEmpty(R.string.not_money_user, art = R.drawable.ill_lock)
                return@launch
            }
            b.bottom.root.isVisible = AdminSession.canEditMoney || AdminSession.can("money.pay")
            when (val r = apiCall { c.hisaabApi.summary(day.toString(), period) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun periodLabel(): String = if (period == "month") {
        YearMonth.from(day).format(DateTimeFormatter.ofPattern("MMMM yyyy"))
    } else {
        (if (day == Dates.today()) getString(R.string.today) + ", " else "") + Dates.dayShort(day)
    }

    private fun show(h: HisaabOut) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()

        val nav = col.row(top = 0)
        nav.button("", BrandButton.Role.TEXT, R.drawable.ic_chevron_left) { move(-1) }.apply {
            contentDescription = getString(R.string.prev_period)
            (layoutParams as LinearLayout.LayoutParams).weight = 0.25f
        }
        nav.text(periodLabel(), R.style.TextAppearance_EventFlow_Title).apply {
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        nav.button("", BrandButton.Role.TEXT, R.drawable.ic_chevron_right) { move(1) }.apply {
            contentDescription = getString(R.string.next_period)
            (layoutParams as LinearLayout.LayoutParams).weight = 0.25f
            isEnabled = if (period == "month") YearMonth.from(day) < YearMonth.from(Dates.today()) else day < Dates.today()
        }
        val per = col.chipGroup(single = true, top = 0)
        per.chip(getString(R.string.period_day), "day", period == "day")
        per.chip(getString(R.string.period_month), "month", period == "month")
        per.onChecked { period = per.checkedKey ?: "day"; load() }

        val hero = col.padCard(top = 8)
        val figures = hero.row(top = 0)
        listOf(
            Triple(R.string.came_in, "↓ " + Money.inr(h.cameIn), R.color.ef_money_received),
            Triple(R.string.went_out, "↑ " + Money.inr(h.wentOut), R.color.ef_money_paid_out),
        ).forEach { (label, value, color) ->
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            figures.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            box.text(getString(label), R.style.TextAppearance_EventFlow_Label_Secondary)
            box.text(value, R.style.TextAppearance_EventFlow_Metric, colorRes = color).fontFeatureSettings = "tnum"
        }
        hero.text(getString(R.string.cash_in_hand, Money.inr(h.cashInHand)), R.style.TextAppearance_EventFlow_LabelLarge, top = 12)

        val links = col.listCard(top = 12)
        links.addRow(R.drawable.ic_groups, getString(R.string.customers), end = getString(R.string.to_receive_amount, Money.inr(h.customersToReceive)), endColor = R.color.ef_money_to_receive) {
            AuthSession.push(findNavController(), R.id.dues)
        }
        links.addRow(R.drawable.ic_storefront, getString(R.string.vendors), end = getString(R.string.to_pay_amount, Money.inr(h.vendorsToPay)), endColor = R.color.ef_money_to_pay) {
            AuthSession.push(findNavController(), R.id.vendors)
        }
        links.addRow(R.drawable.ic_badge, getString(R.string.staff_pay), end = getString(R.string.to_pay_amount, Money.inr(h.staffToPay)), endColor = R.color.ef_money_to_pay) {
            AuthSession.push(findNavController(), R.id.staffPay)
        }
        links.addRow(R.drawable.ic_description, getString(R.string.reports)) { AuthSession.push(findNavController(), R.id.reports) }

        col.sectionTitle(getString(if (period == "day" && day == Dates.today()) R.string.entries_today else R.string.entries_period))
        if (h.entries.isEmpty()) {
            col.emptyArt(R.drawable.ill_ledger, getString(R.string.no_entries), getString(R.string.no_entries_line), top = 8)
            return
        }
        val list = col.listCard()
        h.entries.forEach { e ->
            val title = "${getString(HisaabUi.label(e.category))} · ${e.title} · ${getString(AdminUi.payMethod(e.method))}"
            val row = list.addRow(
                HisaabUi.icon(e.category), title,
                listOfNotNull(e.bookingTitle, if (period == "month") Dates.parseDate(e.entryDate)?.let(Dates::dayShort) else null, e.note).joinToString(" · ").ifBlank { null },
                end = HisaabUi.signed(e.direction, e.amount),
                endColor = if (e.voided) R.color.ef_ink_3 else HisaabUi.color(e.direction),
                endLine = if (e.voided) getString(R.string.entry_cancelled) else null,
                tone = if (e.voided) R.color.ef_ink_3 else HisaabUi.color(e.direction),
            ) { open(e) }
            if (e.voided) row.end.paintFlags = row.end.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        }
    }

    private fun open(e: DayRow) {
        if (e.source == "payment") {
            e.bookingId?.let { AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to it)) }
            return
        }
        val ctx = requireContext()
        val canCancel = !e.voided && (if (e.direction == "in") AdminSession.canEditMoney else AdminSession.can("money.pay"))
        val options = buildList {
            if (e.hasPhoto) add(getString(R.string.view_photo) to 1)
            e.bookingId?.let { add(getString(R.string.open_booking) to 2) }
            if (canCancel) add(getString(R.string.cancel_entry) to 3)
        }
        if (options.isEmpty()) return
        MaterialAlertDialogBuilder(ctx)
            .setTitle("${getString(HisaabUi.label(e.category))} · ${Money.inr(e.amount)}")
            .setItems(options.map { it.first }.toTypedArray()) { _, which ->
                when (options[which].second) {
                    1 -> HisaabUi.showPhoto(ctx, AdminUi.apiUrl(ctx, "admin/hisaab/entries/${e.id}/photo"))
                    2 -> AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to e.bookingId))
                    3 -> cancelEntry(e.id) { load() }
                }
            }
            .show()
    }

    private fun move(step: Long) {
        day = if (period == "month") day.plusMonths(step).withDayOfMonth(1) else day.plusDays(step)
        if (day > Dates.today()) day = Dates.today()
        load()
    }

    companion object {
        private var day: LocalDate = Dates.today()
        private var period = "day"
    }
}

/** A40 Add entry: money in or out, amount, what for, paid by, booking, date, note, bill photo. */
class AddEntryFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var photo: Uri? = null
    private var photoView: ImageView? = null
    private var date: LocalDate = Dates.today()
    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            photo = uri
            photoView?.apply { isVisible = true; setImageURI(uri) }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.add_entry))
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            val cards = (apiCall { c.adminApi.bookingCards() } as? ApiResult.Ok)?.value.orEmpty()
            val today = Dates.today()
            val recent = cards.filter { it.status != "cancelled" && (Dates.parseDate(it.endDate) ?: today) >= today.minusDays(30) }.sortedBy { it.startDate }
            form(recent)
            b.state.showContent()
        }
    }

    private fun form(bookings: List<BookingCard>) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        val canIn = AdminSession.canEditMoney
        val canOut = AdminSession.can("money.pay")

        val dir = col.chipGroup(single = true, top = 0)
        if (canIn) dir.chip(ctx.bilingual(R.string.money_in), "in", checked = !canOut || arguments?.getString(ARG_DIRECTION) == "in")
        if (canOut) dir.chip(ctx.bilingual(R.string.money_out), "out", checked = arguments?.getString(ARG_DIRECTION) != "in")

        val amount = col.input("₹", null, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        amount.editText?.apply { textSize = 32f; gravity = Gravity.CENTER }

        col.text(getString(R.string.what_for), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val cats = col.chipGroup(single = true)
        fun fillCats() {
            cats.removeAllViews()
            val list = if (dir.checkedKey == "in") HisaabUi.IN else HisaabUi.OUT
            list.forEach { c ->
                cats.chip(getString(c.label), c.key).apply { setChipIconResource(c.icon); isChipIconVisible = true }
            }
            // The fixed screens for these come first; default to the first plain category.
            (cats.getChildAt(if (dir.checkedKey == "in") 1 else 2) as? com.google.android.material.chip.Chip)?.isChecked = true
        }
        fillCats()

        val (method, reference) = col.methodPicker()

        val bookingBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; isVisible = bookings.isNotEmpty() }
        col.addView(bookingBox)
        bookingBox.text(getString(R.string.for_booking_optional), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val booking = bookingBox.chipGroup(single = true, required = false)
        bookings.forEach { bk -> booking.chip("${bk.title} · ${Dates.parseDate(bk.startDate)?.let(Dates::dayShort).orEmpty()}", bk.id) }

        lateinit var dateField: com.google.android.material.textfield.TextInputLayout
        dateField = col.pickerField(getString(R.string.paid_on), Dates.dayShort(date), R.drawable.ic_calendar_month) {
            pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d) }
        }
        val note = col.input(getString(R.string.field_notes_optional), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)

        val photoBtn = col.button(getString(R.string.add_bill_photo), BrandButton.Role.OUTLINE, R.drawable.ic_add_a_photo, top = 16) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        photoView = ImageView(ctx).apply { isVisible = false; adjustViewBounds = true; maxHeight = ctx.dpInt(200) }
        col.addView(photoView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpInt(8) })
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        dir.onChecked { fillCats() }
        cats.onChecked {
            // These open their own screens, which know the vendor, worker or booking.
            when (cats.checkedKey) {
                "vendor_bill" -> AuthSession.push(findNavController(), R.id.vendors)
                "staff_pay" -> AuthSession.push(findNavController(), R.id.staffPay)
                "booking_payment" -> pickBookingToPay(bookings)
                else -> Unit
            }
            photoBtn.isVisible = dir.checkedKey == "out"
        }

        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.bottom.main.text = ctx.bilingual(R.string.save_entry)
        b.bottom.main.setOnClickListener {
            error.isVisible = false
            val value = moneyInput(amount.value)
            if (value.isBlank() || value.toBigDecimal().signum() <= 0) { amount.error = getString(R.string.err_amount); return@setOnClickListener }
            val category = cats.checkedKey?.takeUnless { it in setOf("vendor_bill", "staff_pay", "booking_payment") }
                ?: run { error.text = getString(R.string.what_for); error.isVisible = true; return@setOnClickListener }
            if (method() == "cheque" && reference.value.isBlank()) { reference.error = getString(R.string.err_reference_cheque); return@setOnClickListener }
            val body = EntryIn(
                direction = dir.checkedKey ?: "out", category = category, amount = value, method = method(),
                reference = reference.value.takeIf { method() != "cash" && it.isNotBlank() },
                entryDate = date.toString(), note = note.value.ifBlank { null }, bookingId = booking.checkedKey,
            )
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { ctx.container.hisaabApi.addEntry(body) }
                if (r is ApiResult.Ok) photo?.let { uri ->
                    apiCall { ctx.container.hisaabApi.entryPhoto(r.value.id, ImageBytes.part(ImageBytes.fromUri(ctx, uri))) }
                }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> { showSaved(getString(R.string.entry_saved)); findNavController().navigateUp() }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
    }

    private fun pickBookingToPay(bookings: List<BookingCard>) {
        if (bookings.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pick_booking_to_pay)
            .setItems(bookings.map { "${it.title} · ${it.customerName}" }.toTypedArray()) { _, which ->
                AuthSession.push(findNavController(), R.id.payment, bundleOf(PaymentFragment.ARG_ID to bookings[which].id))
            }
            .show()
    }

    companion object {
        const val ARG_DIRECTION = "direction"
    }
}

/** A41 To receive: bookings with what is still due, overdue ones in red, Remind on WhatsApp. */
class DuesFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var data: DuesOut? = null
    private lateinit var listBox: LinearLayout

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.to_receive_title))
        b.bottom.root.isVisible = AdminSession.canEditMoney
        b.bottom.main.text = requireContext().bilingual(R.string.add_payment)
        b.bottom.main.setOnClickListener { pickBooking() }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.hisaabApi.dues() }) {
                is ApiResult.Ok -> { data = r.value; build(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun build(d: DuesOut) {
        val col = b.content
        col.removeAllViews()
        val hero = col.padCard()
        hero.text(getString(R.string.will_receive, Money.inr(d.total), d.bookings), R.style.TextAppearance_EventFlow_Title, colorRes = R.color.ef_money_to_receive)
        if (Money.parse(d.dueThisWeek).signum() > 0) hero.text(getString(R.string.due_this_week_amount, Money.inr(d.dueThisWeek)), R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
        val chips = col.chipGroup(single = true)
        listOf("soon" to R.string.chip_due_soon, "overdue" to R.string.chip_overdue, "all" to R.string.chip_all, "paid" to R.string.chip_fully_paid)
            .forEach { (k, l) -> chips.chip(getString(l), k, checked = k == filter) }
        listBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)
        chips.onChecked { filter = chips.checkedKey ?: "soon"; showRows() }
        showRows()
    }

    private fun showRows() {
        val d = data ?: return
        val ctx = requireContext()
        listBox.removeAllViews()
        val rows = d.rows.filter {
            val bal = Money.parse(it.balance).signum()
            when (filter) {
                "overdue" -> bal > 0 && it.overdueDays > 0
                "paid" -> bal <= 0
                "all" -> true
                else -> bal > 0
            }
        }
        if (rows.isEmpty()) { listBox.emptyArt(R.drawable.ill_ledger, getString(R.string.no_dues)); return }
        val list = listBox.listCard(top = 12)
        rows.forEach { r ->
            val owing = Money.parse(r.balance).signum() > 0
            val total = Money.parse(r.total)
            val pct = if (total.signum() > 0) (Money.parse(r.received).toDouble() / total.toDouble() * 100).toInt().coerceIn(0, 100) else 100
            list.addRow(
                R.drawable.ic_person, r.customerName,
                "${r.ref} · ${AdminUi.dateSpan(r.startDate, r.endDate)} · ${bar(pct)}",
                end = if (owing) getString(R.string.due_amount, Money.inr(r.balance)) else getString(R.string.paid_full),
                endColor = when {
                    !owing -> R.color.ef_money_received
                    r.overdueDays > 0 -> R.color.ef_status_stuck
                    else -> R.color.ef_money_to_receive
                },
                endLine = if (owing && r.overdueDays > 0) getString(R.string.overdue_days, r.overdueDays) else null,
                action = if (owing && r.customerPhone != null) getString(R.string.remind) else null,
                onAction = {
                    viewLifecycleOwner.lifecycleScope.launch {
                        val share = apiCall { ctx.container.adminApi.share(r.bookingId, "invoice") }
                        AdminUi.whatsapp(ctx, (share as? ApiResult.Ok)?.value?.whatsappUrl, r.customerPhone)
                    }
                },
            ) { AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to r.bookingId)) }
        }
    }

    /** Ten small blocks: ▰▰▰▰▱▱▱▱▱▱ paid vs total. */
    private fun bar(pct: Int): String {
        val n = (pct + 5) / 10
        return "▰".repeat(n) + "▱".repeat(10 - n)
    }

    private fun pickBooking() {
        val rows = data?.rows.orEmpty().filter { Money.parse(it.balance).signum() > 0 }
        if (rows.isEmpty()) return
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pick_booking_to_pay)
            .setItems(rows.map { "${it.customerName} · ${Money.inr(it.balance)}" }.toTypedArray()) { _, which ->
                AuthSession.push(findNavController(), R.id.payment, bundleOf(PaymentFragment.ARG_ID to rows[which].bookingId))
            }
            .show()
    }

    companion object {
        private var filter = "soon"
    }
}
