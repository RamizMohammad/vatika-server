package `in`.loopax.ramiz.eventflow.feature.admin.people

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.appcompat.widget.PopupMenu
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import coil.load
import coil.transform.CircleCropTransformation
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.character
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.BookingCard
import `in`.loopax.ramiz.eventflow.feature.admin.Choice
import `in`.loopax.ramiz.eventflow.feature.admin.DepartmentOut
import `in`.loopax.ramiz.eventflow.feature.admin.WorkerCreate
import `in`.loopax.ramiz.eventflow.feature.admin.WorkerCreated
import `in`.loopax.ramiz.eventflow.feature.admin.WorkerOut
import `in`.loopax.ramiz.eventflow.feature.admin.WorkerPatch
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.choiceCards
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
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.indianPhone
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.async
import `in`.loopax.ramiz.eventflow.feature.admin.events.TasksFragment
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import java.time.LocalDate

private fun Fragment.payText(amount: String?, unit: String?): String? {
    if (amount == null) return null
    val money = Money.inr(amount)
    return when (unit) {
        "per_day" -> "$money ${getString(R.string.unit_per_day)}"
        "per_event" -> "$money ${getString(R.string.unit_per_event)}"
        "per_month" -> "$money ${getString(R.string.unit_per_month)}"
        else -> money
    }
}

private fun Fragment.typeText(w: WorkerOut) = getString(if (w.oneTime) R.string.one_time else R.string.full_time)

/** A48 Add worker (and change one: name, department, job, vendor, pay, until when). */
class AddWorkerFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val editId get() = arguments?.getString(ARG_ID)
    private var until: LocalDate? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(if (editId == null) R.string.add_a_worker else R.string.edit_worker))
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val deps = async { (apiCall { c.adminApi.departments() } as? ApiResult.Ok)?.value.orEmpty().filter { it.isActive } }
            val cards = async { (apiCall { c.adminApi.bookingCards() } as? ApiResult.Ok)?.value.orEmpty() }
            val id = editId
            val existing = if (id != null) when (val r = apiCall { c.adminApi.worker(id) }) {
                is ApiResult.Ok -> r.value
                is ApiResult.Err -> {
                    b.state.showError(r.error) { findNavController().navigateUp() }; return@launch
                }
            } else null
            val today = Dates.today()
            val upcoming = cards.await().filter { it.status in setOf("tentative", "confirmed") && (Dates.parseDate(it.endDate) ?: today) >= today }
            form(existing, deps.await(), upcoming)
            b.state.showContent()
        }
    }

    private fun form(w: WorkerOut?, deps: List<DepartmentOut>, upcoming: List<BookingCard>) {
        val col = b.content
        col.removeAllViews()
        val type: () -> String
        if (w == null) {
            type = col.choiceCards(
                listOf(
                    Choice("full_time", R.string.full_time, R.string.full_time_line, R.drawable.ic_badge),
                    Choice("one_time", R.string.one_time, R.string.one_time_line, R.drawable.ic_event),
                ),
                "full_time",
            ) { refresh() }
        } else {
            type = { w.employmentType }
            col.text("${typeText(w)} · ${w.code}", R.style.TextAppearance_EventFlow_LabelLarge)
        }
        typeOf = type

        val name = col.input(getString(R.string.field_full_name), w?.name)
        val phone = if (w == null) col.input(getString(R.string.field_phone), null, InputType.TYPE_CLASS_PHONE) else null

        val depBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; isVisible = deps.isNotEmpty() }
        col.addView(depBox)
        depBox.text(getString(R.string.department), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val dep = depBox.chipGroup(single = true, required = false)
        deps.forEach { d -> dep.chip(d.name, d.id, checked = d.id == w?.departmentId) }

        val job = col.input(getString(R.string.field_job_title), w?.jobTitle, helper = getString(R.string.field_job_title_hint))
        var vendor = w?.isOutsideVendor ?: false
        lateinit var vendorName: com.google.android.material.textfield.TextInputLayout
        col.switchRow(getString(R.string.outside_vendor), vendor, top = 16) { vendor = it; vendorName.isVisible = it }
        vendorName = col.input(getString(R.string.vendor_name), w?.vendorName)
        vendorName.isVisible = vendor

        // One-time: until when
        val oneBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        this.oneBox = oneBox
        col.addView(oneBox)
        oneBox.sectionTitle(getString(R.string.works_until_label))
        val untilKind = oneBox.chipGroup(single = true, top = 0)
        val startEvent = w?.bookingId != null || (w == null && upcoming.isNotEmpty())
        untilKind.chip(getString(R.string.until_event), "event", checked = startEvent)
        untilKind.chip(getString(R.string.until_date), "date", checked = !startEvent)
        val eventBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        oneBox.addView(eventBox)
        val booking = eventBox.chipGroup(single = true, required = false)
        upcoming.sortedBy { it.startDate }.forEach { bk ->
            booking.chip("${bk.title} · ${AdminUi.dateSpan(bk.startDate, bk.endDate)}", bk.id, checked = bk.id == w?.bookingId)
        }
        if (upcoming.isEmpty()) eventBox.text(getString(R.string.no_upcoming_bookings), R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
        until = Dates.parseInstant(w?.validUntil)?.let { Dates.local(it).toLocalDate() }
        lateinit var dateField: com.google.android.material.textfield.TextInputLayout
        dateField = oneBox.pickerField(getString(R.string.field_date), until?.let(Dates::dayShort), R.drawable.ic_calendar_month) {
            pickDate(until ?: Dates.today()) { d -> until = d; dateField.value = Dates.dayShort(d); dateField.error = null }
        }
        fun showUntil() {
            eventBox.isVisible = untilKind.checkedKey == "event"
            dateField.isVisible = untilKind.checkedKey == "date"
        }
        untilKind.onChecked { showUntil() }
        showUntil()

        // Pay (money people only)
        val payBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; isVisible = AdminSession.canSeeMoney }
        this.payBox = payBox
        col.addView(payBox)
        payBox.sectionTitle(getString(R.string.pay))
        val amount = payBox.input(getString(R.string.pay_amount), w?.payAmount?.let { Money.parse(it).stripTrailingZeros().toPlainString() }, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, top = 0)
        val unit = payBox.chipGroup(single = true)
        listOf("per_day" to R.string.unit_per_day, "per_event" to R.string.unit_per_event, "fixed" to R.string.unit_fixed)
            .forEach { (k, l) -> unit.chip(getString(l), k, checked = k == (w?.payUnit ?: "per_day")) }
        unitGroup = unit
        amountField = amount
        refresh()

        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 12, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.bottom.main.text = requireContext().bilingual(if (w == null) R.string.create_worker else R.string.save_changes)
        b.bottom.main.setOnClickListener {
            error.isVisible = false
            val one = type() == "one_time"
            if (name.value.length < 2) { name.error = getString(R.string.err_name_short); return@setOnClickListener }
            val p = phone?.let { indianPhone(it.value) }
            if (phone != null && p == null) { phone.error = getString(R.string.err_invalid_phone); return@setOnClickListener }
            var bookingId: String? = null
            var untilDate: String? = null
            if (one) {
                if (untilKind.checkedKey == "event") {
                    bookingId = booking.checkedKey ?: run { error.text = getString(R.string.err_pick_booking); error.isVisible = true; return@setOnClickListener }
                } else {
                    untilDate = until?.toString() ?: run { dateField.error = getString(R.string.err_pick_date); return@setOnClickListener }
                }
            }
            val pay = moneyInput(amount.value).ifBlank { null }.takeIf { AdminSession.canSeeMoney }
            val payUnit = if (pay == null) null else if (one) unit.checkedKey ?: "per_day" else "per_month"
            val c = requireContext().container
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                if (w == null) {
                    val body = WorkerCreate(
                        employmentType = type(), name = name.value, phone = p!!,
                        departmentId = dep.checkedKey, jobTitle = job.value.ifBlank { null },
                        isOutsideVendor = vendor, vendorName = vendorName.value.ifBlank { null }.takeIf { vendor },
                        bookingId = bookingId, validUntilDate = untilDate, payAmount = pay, payUnit = payUnit,
                    )
                    val r = apiCall { c.adminApi.addWorker(body) }
                    b.bottom.main.loading = false
                    when (r) {
                        is ApiResult.Ok -> showCode(r.value)
                        is ApiResult.Err -> { error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true }
                    }
                } else {
                    val body = WorkerPatch(
                        name = name.value, departmentId = dep.checkedKey, jobTitle = job.value.ifBlank { null },
                        isOutsideVendor = vendor, vendorName = vendorName.value.ifBlank { null }.takeIf { vendor },
                        bookingId = bookingId, validUntilDate = untilDate,
                        payAmount = pay, payUnit = payUnit,
                    )
                    val r = apiCall { c.adminApi.editWorker(w.id, body) }
                    b.bottom.main.loading = false
                    when (r) {
                        is ApiResult.Ok -> { showSaved(); findNavController().navigateUp() }
                        is ApiResult.Err -> { error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true }
                    }
                }
            }
        }
    }

    private var typeOf: () -> String = { "full_time" }
    private var oneBox: LinearLayout? = null
    private var payBox: LinearLayout? = null
    private var unitGroup: com.google.android.material.chip.ChipGroup? = null
    private var amountField: com.google.android.material.textfield.TextInputLayout? = null

    /** One-time shows 'Works until' and per day / per event pay; full-time asks only for monthly pay. */
    private fun refresh() {
        val one = typeOf() == "one_time"
        oneBox?.isVisible = one
        unitGroup?.isVisible = one
        amountField?.hint = getString(if (one) R.string.pay_amount else R.string.monthly_pay_optional)
    }

    private fun showCode(created: WorkerCreated) {
        val opts = NavOptions.Builder().setPopUpTo(R.id.addWorker, true)
            .setEnterAnim(R.anim.ef_enter).setExitAnim(R.anim.ef_exit)
            .setPopEnterAnim(R.anim.ef_pop_enter).setPopExitAnim(R.anim.ef_pop_exit).build()
        findNavController().navigate(R.id.workerCode, bundleOf(WorkerCodeFragment.ARG_CREATED to EfJson.encodeToString(created)), opts)
    }

    companion object {
        const val ARG_ID = "id"
    }
}

/** A49 Worker code ready: the code on a ticket card, the WhatsApp message, send it. */
class WorkerCodeFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val created = EfJson.decodeFromString(WorkerCreated.serializer(), requireArguments().getString(ARG_CREATED)!!)
        val w = created.worker
        b.bar.setUp(this, getString(R.string.worker_created))
        b.state.showContent()
        val col = b.content
        col.character(R.drawable.char_worker, top = 8)
        col.text(w.name, R.style.TextAppearance_EventFlow_Headline, top = 4).gravity = Gravity.CENTER
        col.text(listOfNotNull(typeText(w), w.departmentName).joinToString(" · "), R.style.TextAppearance_EventFlow_Body_Secondary).gravity = Gravity.CENTER

        val ticket = col.padCard(top = 24)
        ticket.text(getString(R.string.employee_code), R.style.TextAppearance_EventFlow_Label_Secondary).gravity = Gravity.CENTER
        ticket.text(w.code, R.style.TextAppearance_EventFlow_MetricLarge, top = 4).apply {
            gravity = Gravity.CENTER; letterSpacing = 0.15f; fontFeatureSettings = "tnum"
        }
        ticket.text(getString(R.string.signs_in_with, w.name.split(" ").first()), R.style.TextAppearance_EventFlow_Label, top = 8).gravity = Gravity.CENTER
        if (w.oneTime) Dates.parseInstant(w.validUntil)?.let {
            ticket.text(getString(R.string.works_till_date, Dates.date(it)), R.style.TextAppearance_EventFlow_LabelLarge, top = 8, colorRes = R.color.ef_accent).gravity = Gravity.CENTER
        }
        ticket.button(getString(R.string.action_copy), BrandButton.Role.TEXT, R.drawable.ic_content_copy, top = 8) {
            copy(requireContext(), w.code); showSaved(getString(R.string.toast_copied))
        }

        col.sectionTitle(getString(R.string.message_preview))
        col.note(created.invite.message, top = 0)

        col.button(getString(R.string.add_another_worker), BrandButton.Role.TEXT, R.drawable.ic_person_add, top = 16) {
            val opts = NavOptions.Builder().setPopUpTo(R.id.workerCode, true).build()
            findNavController().navigate(R.id.addWorker, null, opts)
        }
        b.bottom.root.isVisible = true
        b.bottom.main.setIconResource(R.drawable.ic_chat)
        b.bottom.main.text = requireContext().bilingual(R.string.send_on_whatsapp)
        b.bottom.main.setOnClickListener { AdminUi.whatsapp(requireContext(), created.invite.whatsappUrl, w.phone) }
    }

    companion object {
        const val ARG_CREATED = "created"
    }
}

internal fun copy(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("EventFlow", text))
}

/** A50 Worker profile: photo, code, call / WhatsApp, pay (money people), phone, and the account menu. */
class WorkerProfileFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.worker))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.worker(id) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(w: WorkerOut) {
        val ctx = requireContext()
        b.bar.setUp(this, w.name, null, R.drawable.ic_more_vert, getString(R.string.tab_more)) { menu(w) }
        val col = b.content
        col.removeAllViews()

        val head = col.padCard()
        val photo = ImageView(ctx)
        val size = ctx.dpInt(96)
        head.addView(photo, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
        photo.setBackgroundResource(R.drawable.bg_tint_circle)
        photo.scaleType = ImageView.ScaleType.CENTER
        photo.setImageResource(R.drawable.ic_person)
        if (w.hasPhoto) photo.load(AdminUi.apiUrl(ctx, "admin/workers/${w.id}/photo")) {
            transformations(CircleCropTransformation())
            listener(onSuccess = { _, _ -> photo.scaleType = ImageView.ScaleType.CENTER_CROP })
        }
        photo.contentDescription = w.name
        head.text(w.name, R.style.TextAppearance_EventFlow_Headline, top = 8).gravity = Gravity.CENTER
        head.text(listOfNotNull(w.departmentName, w.jobTitle, typeText(w)).joinToString(" · "), R.style.TextAppearance_EventFlow_Body_Secondary).gravity = Gravity.CENTER
        head.text(getString(R.string.code_label, w.code), R.style.TextAppearance_EventFlow_LabelLarge, top = 4).apply {
            gravity = Gravity.CENTER; letterSpacing = 0.08f
        }
        if (w.oneTime) Dates.parseInstant(w.validUntil)?.let {
            head.text(getString(R.string.works_till_date, Dates.date(it)), R.style.TextAppearance_EventFlow_Label, colorRes = R.color.ef_accent).gravity = Gravity.CENTER
        }
        if (w.isOutsideVendor) head.text(w.vendorName ?: getString(R.string.outside_vendor), R.style.TextAppearance_EventFlow_Label_Secondary).gravity = Gravity.CENTER
        val actions = head.row(top = 12)
        actions.button(getString(R.string.call), BrandButton.Role.OUTLINE, R.drawable.ic_call) { AdminUi.call(ctx, w.phone) }
        actions.button(getString(R.string.whatsapp), BrandButton.Role.OUTLINE, R.drawable.ic_chat) { AdminUi.whatsapp(ctx, null, w.phone) }

        if (w.status == "disabled") col.note(getString(R.string.account_off), warn = true)
        else if (w.isExpired) col.note(getString(R.string.code_ended), warn = true)

        col.sectionTitle(getString(R.string.tab_tasks))
        col.listCard().addRow(R.drawable.ic_task_alt, getString(R.string.see_tasks), getString(R.string.their_tasks)) {
            AuthSession.push(findNavController(), R.id.taskList, TasksFragment.forWorker(w.id, w.name))
        }

        if (AdminSession.canSeeMoney) {
            col.sectionTitle(getString(R.string.pay))
            col.listCard().addRow(R.drawable.ic_payments, payText(w.payAmount, w.payUnit) ?: "—", chevron = false)
        }

        col.sectionTitle(getString(R.string.phone_card))
        val phone = col.listCard()
        phone.addRow(
            R.drawable.ic_phone_in_talk,
            when {
                w.deviceName != null -> getString(R.string.signed_in_on, w.deviceName)
                w.lastLoginAt != null -> getString(R.string.signed_in_phone)
                else -> getString(R.string.not_signed_in)
            },
            listOfNotNull(
                w.phone,
                Dates.parseInstant(w.lastLoginAt)?.let { getString(R.string.last_seen, Dates.ago(it)) },
                if (w.hasPin) getString(R.string.pin_set) else null,
            ).joinToString(" · "),
            chevron = false,
        )

        col.button(getString(R.string.send_code_again), BrandButton.Role.OUTLINE, R.drawable.ic_chat, top = 24) {
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { ctx.container.adminApi.workerInvite(w.id) }) {
                    is ApiResult.Ok -> AdminUi.whatsapp(ctx, r.value.whatsappUrl, w.phone)
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
    }

    private fun menu(w: WorkerOut) {
        val popup = PopupMenu(requireContext(), b.bar.barAction)
        popup.menu.add(0, 1, 0, R.string.edit)
        popup.menu.add(0, 2, 0, R.string.make_new_code)
        popup.menu.add(0, 3, 0, if (w.status == "disabled") R.string.turn_on_account else R.string.turn_off_account)
        popup.setOnMenuItemClickListener {
            val ctx = requireContext()
            when (it.itemId) {
                1 -> AuthSession.push(findNavController(), R.id.addWorker, bundleOf(AddWorkerFragment.ARG_ID to w.id))
                2 -> ctx.confirm(getString(R.string.make_new_code_worker_q), getString(R.string.make_new_code_worker_line, w.name), getString(R.string.make_new_code)) {
                    viewLifecycleOwner.lifecycleScope.launch {
                        when (val r = apiCall { ctx.container.adminApi.newWorkerCode(w.id) }) {
                            is ApiResult.Ok -> AuthSession.push(findNavController(), R.id.workerCode, bundleOf(WorkerCodeFragment.ARG_CREATED to EfJson.encodeToString(r.value)))
                            is ApiResult.Err -> b.root.showError(r.error)
                        }
                    }
                }
                3 -> if (w.status == "disabled") setStatus(w, "active") else ctx.confirm(
                    getString(R.string.turn_off_q, w.name), getString(R.string.turn_off_line), getString(R.string.turn_off_account),
                ) { setStatus(w, "disabled") }
            }
            true
        }
        popup.show()
    }

    private fun setStatus(w: WorkerOut, status: String) {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.editWorker(w.id, WorkerPatch(status = status)) }) {
                is ApiResult.Ok -> { showSaved(); show(r.value) }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
