package `in`.loopax.ramiz.eventflow.feature.admin.enquiries

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavOptions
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
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.EnquiryIn
import `in`.loopax.ramiz.eventflow.feature.admin.EnquiryOut
import `in`.loopax.ramiz.eventflow.feature.admin.EnquiryPatchIn
import `in`.loopax.ramiz.eventflow.feature.admin.EnquirySummary
import `in`.loopax.ramiz.eventflow.feature.admin.NoteIn
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.newbooking.NewBookingCustomerFragment
import `in`.loopax.ramiz.eventflow.feature.admin.note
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
import `in`.loopax.ramiz.eventflow.ui.widget.StatusPillView
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

private fun pillFor(status: String) = when (status) {
    "new" -> StatusPillView.Status.DOING
    "called", "visit_planned" -> StatusPillView.Status.WAITING
    "booked" -> StatusPillView.Status.DONE
    else -> StatusPillView.Status.TODO
}

private fun Fragment.wantLine(e: EnquiryOut): String = listOfNotNull(
    e.occasion?.let { o -> if (o in AdminUi.EVENT_TYPES) getString(AdminUi.eventType(o)) else o },
    Dates.parseDate(e.eventDate)?.let(Dates::dayShort),
    e.guests?.let { getString(R.string.guests_n, Money.count(it.toLong())) },
).joinToString(" · ")

/** A36 Enquiries: counts by status as filters, search, the list, and 'Add enquiry'. */
class EnquiriesFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var search: Job? = null
    private lateinit var listBox: LinearLayout

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.enquiries))
        b.bottom.root.isVisible = AdminSession.canCreate
        b.bottom.main.text = requireContext().bilingual(R.string.add_enquiry)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.addEnquiry) }
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val sum = (apiCall { c.adminApi.enquirySummary() } as? ApiResult.Ok)?.value ?: EnquirySummary()
            build(sum)
            b.state.showContent()
        }
    }

    private fun build(sum: EnquirySummary) {
        val col = b.content
        col.removeAllViews()
        val q = col.input(getString(R.string.search_bookings), query, InputType.TYPE_CLASS_TEXT, top = 0)
        q.setStartIconDrawable(R.drawable.ic_search)
        val chips = col.chipGroup(single = true)
        listOf(
            "new" to getString(R.string.enq_new) + " · " + sum.new,
            "called" to getString(R.string.enq_called) + " · " + sum.called,
            "visit_planned" to getString(R.string.enq_visit) + " · " + sum.visitPlanned,
            "booked" to getString(R.string.enq_booked) + " · " + sum.booked,
            "lost" to getString(R.string.enq_lost) + " · " + sum.lost,
            "" to getString(R.string.all_spaces),
        ).forEach { (k, label) -> chips.chip(label, k, checked = k == status) }
        listBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)
        chips.onChecked {
            status = chips.checkedKey.orEmpty(); load()
        }
        q.editText?.doAfterTextChanged {
            query = q.value
            search?.cancel()
            search = viewLifecycleOwner.lifecycleScope.launch { delay(350); load() }
        }
        load()
    }

    private fun load() {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.enquiries(status.ifBlank { null }, query.ifBlank { null }) }
            listBox.removeAllViews()
            when (r) {
                is ApiResult.Ok -> if (r.value.isEmpty()) {
                    listBox.emptyArt(R.drawable.ill_enquiries, getString(R.string.no_enquiries), getString(R.string.no_enquiries_line))
                } else {
                    val list = listBox.listCard(top = 12)
                    r.value.forEach { e ->
                        list.addRow(
                            R.drawable.ic_person, e.name,
                            listOf(wantLine(e), getString(AdminUi.source(e.source))).filter { it.isNotBlank() }.joinToString(" · "),
                            endLine = getString(AdminUi.enquiryStatus(e.status)),
                            tone = if (e.status == "new") R.color.ef_status_doing else null,
                        ) { AuthSession.push(findNavController(), R.id.enquiryDetail, bundleOf(EnquiryDetailFragment.ARG_ID to e.id)) }
                    }
                }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    companion object {
        private var status = "new"
        private var query = ""
    }
}

/** A37 One enquiry: who and what, is the date free, status, notes, and Make booking. */
class EnquiryDetailFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.enquiries))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.enquiry(id) }) {
                is ApiResult.Ok -> {
                    show(r.value); b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(e: EnquiryOut) {
        b.bar.setUp(this, e.name, Dates.parseInstant(e.createdAt)?.let { getString(R.string.from_source, getString(AdminUi.source(e.source)), Dates.ago(it)) })
        val col = b.content
        col.removeAllViews()

        val head = col.padCard()
        val pill = StatusPillView(requireContext())
        pill.set(pillFor(e.status), AdminUi.enquiryStatus(e.status))
        head.addView(pill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        head.text(e.phone, R.style.TextAppearance_EventFlow_Title, top = 8)
        e.email?.let { head.text(it, R.style.TextAppearance_EventFlow_Body_Secondary) }
        val actions = head.row(top = 12)
        actions.button(getString(R.string.call), BrandButton.Role.OUTLINE, R.drawable.ic_call) { AdminUi.call(requireContext(), e.phone) }
        actions.button(getString(R.string.whatsapp), BrandButton.Role.OUTLINE, R.drawable.ic_chat) { AdminUi.whatsapp(requireContext(), e.whatsappUrl, e.phone) }

        col.sectionTitle(getString(R.string.what_they_want))
        val want = col.padCard()
        want.pair(getString(R.string.occasion), e.occasion?.let { if (it in AdminUi.EVENT_TYPES) getString(AdminUi.eventType(it)) else it } ?: "—", top = 0)
        want.pair(getString(R.string.event_date), Dates.parseDate(e.eventDate)?.let(Dates::dayShort) ?: getString(R.string.no_date_yet))
        want.pair(getString(R.string.guests), e.guests?.let { Money.count(it.toLong()) } ?: "—")
        e.spacePref?.let { want.pair(getString(R.string.place_pref), it) }
        e.message?.takeIf { it.isNotBlank() }?.let { want.text("“$it”", R.style.TextAppearance_EventFlow_Body, top = 12) }

        val date = Dates.parseDate(e.eventDate)
        if (date != null && (e.freeSpaces.isNotEmpty() || e.bookedSpaces.isNotEmpty())) {
            col.sectionTitle(getString(R.string.availability))
            val list = col.listCard()
            e.freeSpaces.forEach { list.addRow(R.drawable.ic_event_available, getString(R.string.free_on, it, Dates.dayShort(date)), tone = R.color.ef_status_done) }
            e.bookedSpaces.forEach { list.addRow(R.drawable.ic_event_busy, getString(R.string.booked_on, it, Dates.dayShort(date)), tone = R.color.ef_status_stuck) }
        }

        val canEdit = AdminSession.canCreate
        if (canEdit && e.status != "booked") {
            col.sectionTitle(getString(R.string.status))
            val st = col.chipGroup(single = true, top = 0)
            listOf("new", "called", "visit_planned", "lost").forEach { s -> st.chip(getString(AdminUi.enquiryStatus(s)), s, checked = s == e.status) }
            st.onChecked {
                val s = st.checkedKey ?: return@onChecked
                if (s == e.status) return@onChecked
                if (s == "lost") lost(e) else patch(EnquiryPatchIn(status = s))
            }
            e.lostReason?.takeIf { e.status == "lost" }?.let { col.note(it) }
        }

        col.sectionTitle(getString(R.string.notes))
        if (e.notes.isNotEmpty()) {
            val list = col.listCard()
            e.notes.sortedByDescending { it.createdAt }.forEach { n ->
                list.addRow(
                    R.drawable.ic_sticky_note_2, n.text,
                    listOfNotNull(n.authorName, Dates.parseInstant(n.createdAt)?.let(Dates::dateTime)).joinToString(" · "),
                    chevron = false,
                ).title.maxLines = 6
            }
        }
        if (canEdit) {
            val noteField = col.input(getString(R.string.note_hint), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 2)
            col.button(getString(R.string.add_note), BrandButton.Role.TEXT, R.drawable.ic_add, top = 4) {
                val text = noteField.value
                if (text.isBlank()) return@button
                val c = requireContext().container
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { c.adminApi.addNote(id, NoteIn(text)) }) {
                        is ApiResult.Ok -> {
                            showSaved(); show(r.value)
                        }
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }
        }

        val booked = e.bookingId
        b.bottom.root.isVisible = booked != null || (canEdit && e.status != "lost")
        b.bottom.main.icon = null
        if (booked != null) {
            b.bottom.main.text = requireContext().bilingual(R.string.open_booking)
            b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to booked)) }
        } else {
            b.bottom.main.text = requireContext().bilingual(R.string.make_booking)
            b.bottom.main.setOnClickListener {
                AuthSession.push(
                    findNavController(), R.id.newBookingCustomer,
                    bundleOf(
                        NewBookingCustomerFragment.ARG_FRESH to true,
                        NewBookingCustomerFragment.ARG_ENQUIRY_ID to e.id,
                        NewBookingCustomerFragment.ARG_NAME to e.name,
                        NewBookingCustomerFragment.ARG_PHONE to e.phone,
                        NewBookingCustomerFragment.ARG_DATE to e.eventDate,
                        NewBookingCustomerFragment.ARG_TYPE to e.occasion?.takeIf { it in AdminUi.EVENT_TYPES },
                        NewBookingCustomerFragment.ARG_GUESTS to (e.guests ?: 0),
                    ),
                )
            }
        }
    }

    private fun lost(e: EnquiryOut) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val reason = box.input(getString(R.string.lost_reason_hint), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.lost_reason_q)
            .setView(box)
            .setNegativeButton(R.string.action_cancel) { _, _ -> show(e) }
            .setOnCancelListener { show(e) }
            .setPositiveButton(R.string.action_save) { _, _ -> patch(EnquiryPatchIn(status = "lost", lostReason = reason.value.ifBlank { null })) }
            .show()
    }

    private fun patch(body: EnquiryPatchIn) {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.editEnquiry(id, body) }) {
                is ApiResult.Ok -> {
                    showSaved(); show(r.value)
                }
                is ApiResult.Err -> {
                    b.root.showError(r.error); load()
                }
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}

/** A38 Add enquiry (phone call, walk-in, WhatsApp): who, occasion, date, guests, place, message. */
class AddEnquiryFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var date: LocalDate? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.new_enquiry))
        b.state.showContent()
        val col = b.content
        col.removeAllViews()

        val source = col.chipGroup(single = true, top = 0)
        listOf("phone", "walk_in", "whatsapp", "website", "other").forEach { s -> source.chip(getString(AdminUi.source(s)), s, checked = s == "phone") }
        val name = col.input(getString(R.string.field_name))
        val phone = col.input(getString(R.string.field_phone), null, InputType.TYPE_CLASS_PHONE)

        col.text(getString(R.string.occasion), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val occasion = col.chipGroup(single = true, required = false)
        AdminUi.EVENT_TYPES.forEach { t -> occasion.chip(getString(AdminUi.eventType(t)), t) }

        lateinit var dateField: com.google.android.material.textfield.TextInputLayout
        dateField = col.pickerField(getString(R.string.event_date), null, R.drawable.ic_calendar_month) {
            pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d) }
        }
        val guests = col.input(getString(R.string.guests), null, InputType.TYPE_CLASS_NUMBER)

        val placeBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; isVisible = false }
        col.addView(placeBox)
        placeBox.text(getString(R.string.place_pref), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val place = placeBox.chipGroup(single = true, required = false)
        val message = col.input(getString(R.string.field_notes_optional), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 3)
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val spaces = (apiCall { c.adminApi.spaces() } as? ApiResult.Ok)?.value.orEmpty().filterNot { it.isRooms }
            spaces.forEach { s -> place.chip(s.name, s.name) }
            placeBox.isVisible = spaces.isNotEmpty()
        }

        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.bottom.main.text = requireContext().bilingual(R.string.save_enquiry)
        b.bottom.main.setOnClickListener {
            error.isVisible = false
            val p = indianPhone(phone.value)
            if (name.value.isBlank()) { name.error = getString(R.string.err_customer_name); return@setOnClickListener }
            if (p == null) { phone.error = getString(R.string.err_invalid_phone); return@setOnClickListener }
            val body = EnquiryIn(
                source = source.checkedKey ?: "phone",
                name = name.value,
                phone = p,
                occasion = occasion.checkedKey,
                eventDate = date?.toString(),
                guests = guests.value.toIntOrNull(),
                spacePref = place.checkedKey,
                message = message.value.ifBlank { null },
            )
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { c.adminApi.addEnquiry(body) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> {
                        val opts = NavOptions.Builder().setPopUpTo(R.id.addEnquiry, true)
                            .setEnterAnim(R.anim.ef_enter).setExitAnim(R.anim.ef_exit)
                            .setPopEnterAnim(R.anim.ef_pop_enter).setPopExitAnim(R.anim.ef_pop_exit).build()
                        findNavController().navigate(R.id.enquiryDetail, bundleOf(EnquiryDetailFragment.ARG_ID to r.value.id), opts)
                    }
                    is ApiResult.Err -> {
                        error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true
                    }
                }
            }
        }
    }
}
