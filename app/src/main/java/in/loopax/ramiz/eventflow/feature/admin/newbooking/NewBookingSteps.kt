package `in`.loopax.ramiz.eventflow.feature.admin.newbooking

import android.os.Bundle
import android.text.InputType
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.character
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.BookingCreateIn
import `in`.loopax.ramiz.eventflow.feature.admin.EventIn
import `in`.loopax.ramiz.eventflow.feature.admin.RoomBlockIn
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.bill.BillFragment
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pair
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.sheets.EventSheet
import `in`.loopax.ramiz.eventflow.feature.admin.sheets.RoomBlockSheet
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.indianPhone
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch

/** Shared base: top bar 'New booking · Step n of 4', the content column and the fixed main button. */
abstract class StepFragment(private val step: Int, private val stepTitle: Int) : Fragment(R.layout.fragment_simple_list) {
    protected val b by viewBinding(FragmentSimpleListBinding::bind)
    protected val draft: NewBookingViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.new_booking), "$step / 4 · ${getString(stepTitle)}")
        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.state.showContent()
        render()
    }

    abstract fun render()

    protected fun mainButton(label: Int, onClick: () -> Unit) {
        b.bottom.main.text = requireContext().bilingual(label)
        b.bottom.main.setOnClickListener { onClick() }
    }

    protected fun spaceName(id: String) = draft.spaces.firstOrNull { it.id == id }?.name

    protected fun eventLine(e: EventIn): String = listOfNotNull(
        Dates.parseDate(e.eventDate)?.let(Dates::dayShort),
        AdminUi.timeRange(e.startTime, e.endTime),
        e.spaceIds.mapNotNull { spaceName(it) }.joinToString(", ").ifBlank { null },
    ).joinToString(" · ")

    protected fun roomsLine(r: RoomBlockIn): String = getString(
        R.string.rooms_line, r.rooms,
        spaceName(r.spaceId) ?: getString(R.string.rooms),
        AdminUi.dateSpan(r.checkIn, r.checkOut),
    )

    protected fun loadSpaces(then: () -> Unit) {
        if (draft.spaces.isNotEmpty()) return then()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            (apiCall { c.adminApi.spaces() } as? ApiResult.Ok)?.let { draft.spaces = it.value }
            then()
        }
    }
}

/** A15 Customer: booking name, customer, phone, notes, and hold the dates or confirm now. */
class NewBookingCustomerFragment : StepFragment(1, R.string.step_customer) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val args = arguments ?: return
        if (args.getBoolean(ARG_FRESH)) {
            draft.reset()
            draft.presetDate = Dates.parseDate(args.getString(ARG_DATE))
            draft.enquiryId = args.getString(ARG_ENQUIRY_ID)
            draft.customerName = args.getString(ARG_NAME).orEmpty()
            draft.phone = args.getString(ARG_PHONE).orEmpty()
            draft.presetType = args.getString(ARG_TYPE)
            draft.presetGuests = args.getInt(ARG_GUESTS, 0).takeIf { it > 0 }
            if (draft.customerName.isNotBlank()) {
                val type = draft.presetType?.let { getString(AdminUi.eventType(it)) }
                draft.title = listOfNotNull(draft.customerName.trim().split(" ").lastOrNull()?.let { "$it Family" }, type).joinToString(" ")
            }
            args.putBoolean(ARG_FRESH, false) // only once; Back to this step keeps the draft
        }
    }

    override fun render() {
        val col = b.content
        col.removeAllViews()
        col.text(getString(R.string.who_for), R.style.TextAppearance_EventFlow_Headline, bottom = 4)
        val title = col.input(getString(R.string.field_booking_name), draft.title, helper = getString(R.string.field_booking_name_hint))
        val name = col.input(getString(R.string.field_customer_name), draft.customerName)
        val phone = col.input(getString(R.string.field_phone), draft.phone, InputType.TYPE_CLASS_PHONE)
        val notes = col.input(getString(R.string.field_notes_optional), draft.notes, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 2)

        col.sectionTitle(getString(R.string.status))
        val status = col.chipGroup(single = true, top = 0)
        status.chip(getString(R.string.hold_dates), "tentative", draft.status == "tentative")
        status.chip(getString(R.string.confirm_now), "confirmed", draft.status == "confirmed")
        val line = col.text(null, R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
        fun showLine() {
            line.text = getString(if (status.checkedKey == "confirmed") R.string.confirm_now_line else R.string.status_tentative)
        }
        status.onChecked { showLine() }
        showLine()

        fun keep() {
            draft.title = title.value
            draft.customerName = name.value
            draft.phone = phone.value
            draft.notes = notes.value
            draft.status = status.checkedKey ?: "tentative"
        }
        mainButton(R.string.next_add_events) {
            keep()
            var ok = true
            if (draft.customerName.isBlank()) { name.error = getString(R.string.err_customer_name); ok = false }
            val p = indianPhone(draft.phone)
            if (p == null) { phone.error = getString(R.string.err_invalid_phone); ok = false } else draft.phone = p
            if (draft.title.isBlank() && draft.customerName.isNotBlank()) draft.title = draft.customerName
            if (draft.title.isBlank()) { title.error = getString(R.string.err_booking_name); ok = false }
            if (ok) AuthSession.push(findNavController(), R.id.newBookingEvents)
        }
    }

    companion object {
        const val ARG_FRESH = "fresh"
        const val ARG_DATE = "date"
        const val ARG_ENQUIRY_ID = "enquiry_id"
        const val ARG_NAME = "name"
        const val ARG_PHONE = "phone"
        const val ARG_TYPE = "event_type"
        const val ARG_GUESTS = "guests"
    }
}

/** A16 Events: the list of events, each opened in the event sheet with the live check. */
class NewBookingEventsFragment : StepFragment(2, R.string.step_events) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(EventSheet.RESULT, this) { _, _ -> if (view != null) render() }
    }

    override fun render() {
        loadSpaces { if (view != null) draw() }
    }

    private fun draw() {
        val col = b.content
        col.removeAllViews()
        col.text(getString(R.string.add_the_events), R.style.TextAppearance_EventFlow_Headline, bottom = 12)
        if (draft.events.isEmpty()) {
            col.text(getString(R.string.no_events_yet), R.style.TextAppearance_EventFlow_Body_Secondary, bottom = 8)
        } else {
            val list = col.listCard()
            draft.events.forEachIndexed { i, e ->
                list.addRow(R.drawable.ic_celebration, e.title, eventLine(e), endLine = e.guests?.let { getString(R.string.guests_n, it.toString()) }) {
                    EventSheet.forDraft(i).show(childFragmentManager, "event")
                }
            }
        }
        col.button(getString(R.string.add_event), BrandButton.Role.OUTLINE, R.drawable.ic_add, top = 16) {
            EventSheet.forDraft().show(childFragmentManager, "event")
        }
        val hasRooms = draft.spaces.any { it.isRooms }
        mainButton(if (hasRooms) R.string.next_rooms else R.string.next_review) {
            AuthSession.push(findNavController(), if (hasRooms) R.id.newBookingRooms else R.id.newBookingReview)
        }
    }
}

/** A17 Rooms: blocks of guest rooms with how many are free on those nights. */
class NewBookingRoomsFragment : StepFragment(3, R.string.step_rooms) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(RoomBlockSheet.RESULT, this) { _, _ -> if (view != null) render() }
    }

    override fun render() {
        loadSpaces { if (view != null) draw() }
    }

    private fun draw() {
        val col = b.content
        col.removeAllViews()
        col.text(getString(R.string.need_rooms), R.style.TextAppearance_EventFlow_Headline, bottom = 12)
        if (draft.rooms.isNotEmpty()) {
            val list = col.listCard()
            draft.rooms.toList().forEachIndexed { i, r ->
                val nights = AdminUi.days(r.checkIn, r.checkOut) - 1
                list.addRow(
                    R.drawable.ic_bed, roomsLine(r),
                    if (nights == 1) getString(R.string.one_night) else getString(R.string.n_nights, nights),
                    action = getString(R.string.remove),
                    onAction = { draft.rooms.removeAt(i); render() },
                )
            }
        }
        col.button(getString(R.string.add_rooms), BrandButton.Role.OUTLINE, R.drawable.ic_add, top = 16) {
            RoomBlockSheet.forDraft().show(childFragmentManager, "rooms")
        }
        if (draft.rooms.isEmpty()) {
            col.button(getString(R.string.no_rooms_needed), BrandButton.Role.TEXT, top = 8) {
                AuthSession.push(findNavController(), R.id.newBookingReview)
            }
        }
        mainButton(R.string.next_review) { AuthSession.push(findNavController(), R.id.newBookingReview) }
    }
}

/** A18 Review: everything on one page, then save. Clashes found at save are shown plainly. */
class NewBookingReviewFragment : StepFragment(4, R.string.step_review) {

    override fun render() {
        loadSpaces { if (view != null) draw() }
    }

    private fun draw() {
        val col = b.content
        col.removeAllViews()
        col.text(getString(R.string.check_and_save), R.style.TextAppearance_EventFlow_Headline, bottom = 12)

        val who = col.padCard()
        who.text(draft.title, R.style.TextAppearance_EventFlow_Title)
        who.text("${draft.customerName} · ${draft.phone}", R.style.TextAppearance_EventFlow_Body_Secondary)
        who.text(getString(if (draft.status == "confirmed") R.string.status_confirmed else R.string.status_tentative), R.style.TextAppearance_EventFlow_LabelLarge, top = 8)
        who.button(getString(R.string.edit), BrandButton.Role.TEXT, top = 4) { backTo(R.id.newBookingCustomer) }

        col.sectionTitle(getString(R.string.events))
        if (draft.events.isEmpty()) col.text(getString(R.string.no_events_yet), R.style.TextAppearance_EventFlow_Body_Secondary)
        else {
            val list = col.listCard()
            draft.events.forEach { e -> list.addRow(R.drawable.ic_celebration, e.title, eventLine(e)) { backTo(R.id.newBookingEvents) } }
        }
        if (draft.spaces.any { it.isRooms }) {
            col.sectionTitle(getString(R.string.rooms))
            if (draft.rooms.isEmpty()) col.text(getString(R.string.no_rooms), R.style.TextAppearance_EventFlow_Body_Secondary)
            else {
                val list = col.listCard()
                draft.rooms.forEach { r -> list.addRow(R.drawable.ic_bed, roomsLine(r)) { backTo(R.id.newBookingRooms) } }
            }
        }
        if (draft.notes.isNotBlank()) {
            col.sectionTitle(getString(R.string.notes))
            col.text(draft.notes, R.style.TextAppearance_EventFlow_Body)
        }
        val problem = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 16, colorRes = R.color.ef_status_stuck)
        problem.isVisible = false

        mainButton(R.string.save_booking) { save(problem) }
    }

    private fun backTo(dest: Int) {
        findNavController().popBackStack(dest, false)
    }

    private fun save(problem: android.widget.TextView) {
        if (draft.events.isEmpty() && draft.rooms.isEmpty()) {
            problem.text = getString(R.string.err_need_event); problem.isVisible = true; return
        }
        problem.isVisible = false
        val body = BookingCreateIn(
            title = draft.title,
            customerName = draft.customerName,
            customerPhone = draft.phone,
            status = draft.status,
            notes = draft.notes.ifBlank { null },
            events = draft.events.toList(),
            rooms = draft.rooms.toList(),
            enquiryId = draft.enquiryId,
        )
        val c = requireContext().container
        b.bottom.main.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.createBooking(body) }
            b.bottom.main.loading = false
            when (r) {
                is ApiResult.Ok -> {
                    val saved = r.value
                    draft.reset()
                    val opts = NavOptions.Builder().setPopUpTo(R.id.newBookingCustomer, true)
                        .setEnterAnim(R.anim.ef_enter).setExitAnim(R.anim.ef_exit)
                        .setPopEnterAnim(R.anim.ef_pop_enter).setPopExitAnim(R.anim.ef_pop_exit).build()
                    findNavController().navigate(
                        R.id.newBookingDone,
                        bundleOf(NewBookingDoneFragment.ARG_ID to saved.id, NewBookingDoneFragment.ARG_REF to saved.ref),
                        opts,
                    )
                }
                is ApiResult.Err -> {
                    val clashes = AdminUi.clashes(r.error)
                    problem.text = if (clashes.isNotEmpty()) {
                        clashes.joinToString("\n") { getString(R.string.clash_title, it.spaceName) + " · " + AdminUi.clashLine(requireContext(), it) }
                    } else ErrorText.of(requireContext(), r.error)
                    problem.isVisible = true
                    b.content.post { (b.content.parent?.parent as? androidx.core.widget.NestedScrollView)?.fullScroll(View.FOCUS_DOWN) }
                }
            }
        }
    }
}

/** A18 saved: the booking number and the three next steps. */
class NewBookingDoneFragment : Fragment(R.layout.fragment_simple_list) {
    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val id = requireArguments().getString(ARG_ID)!!
        val ref = requireArguments().getString(ARG_REF).orEmpty()
        b.bar.root.isVisible = false
        b.state.showContent()
        val col = b.content
        col.character(R.drawable.char_family, top = 32, size = 180)
        col.text(getString(R.string.booking_saved), R.style.TextAppearance_EventFlow_Headline, top = 8).gravity = android.view.Gravity.CENTER
        col.text(getString(R.string.booking_number, ref), R.style.TextAppearance_EventFlow_Body_Secondary, top = 4).gravity = android.view.Gravity.CENTER

        val list = col.listCard(top = 32)
        if (AdminSession.canEditMoney) list.addRow(R.drawable.ic_receipt_long, getString(R.string.add_costs)) {
            open(R.id.bill, bundleOf(BillFragment.ARG_ID to id))
        }
        list.addRow(R.drawable.ic_chat, getString(R.string.send_family_code)) {
            val c = requireContext().container
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { c.adminApi.clientAccess(id) }) {
                    is ApiResult.Ok -> AdminUi.whatsapp(requireContext(), r.value.invite.whatsappUrl)
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.bottom.main.text = requireContext().bilingual(R.string.action_done)
        b.bottom.main.setOnClickListener { open(R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to id)) }
    }

    /** Leave this screen out of Back: Back from the bill goes to the booking, not here. */
    private fun open(dest: Int, args: Bundle) {
        val nav: NavController = findNavController()
        val opts = NavOptions.Builder().setPopUpTo(R.id.newBookingDone, true)
            .setEnterAnim(R.anim.ef_enter).setExitAnim(R.anim.ef_exit)
            .setPopEnterAnim(R.anim.ef_pop_enter).setPopExitAnim(R.anim.ef_pop_exit).build()
        if (dest == R.id.bill) {
            nav.navigate(R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to args.getString(BillFragment.ARG_ID)), opts)
            AuthSession.push(nav, R.id.bill, args)
        } else {
            nav.navigate(dest, args, opts)
        }
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_REF = "ref"
    }
}
