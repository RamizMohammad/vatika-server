package `in`.loopax.ramiz.eventflow.feature.admin.detail

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.appcompat.widget.PopupMenu
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.BillOut
import `in`.loopax.ramiz.eventflow.feature.admin.BookingDetail
import `in`.loopax.ramiz.eventflow.feature.admin.BookingPatchIn
import `in`.loopax.ramiz.eventflow.feature.admin.EventIn
import `in`.loopax.ramiz.eventflow.feature.admin.EventOut
import `in`.loopax.ramiz.eventflow.feature.admin.HoldIn
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.bill.BillFragment
import `in`.loopax.ramiz.eventflow.feature.admin.bill.DocumentsFragment
import `in`.loopax.ramiz.eventflow.feature.admin.bill.PaymentFragment
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pair
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.sheets.EventSheet
import `in`.loopax.ramiz.eventflow.feature.admin.sheets.RoomBlockSheet
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import `in`.loopax.ramiz.eventflow.ui.widget.StatusPillView
import kotlinx.coroutines.async
import `in`.loopax.ramiz.eventflow.feature.admin.events.EventFragment
import kotlinx.coroutines.launch

/** A19 Booking details, with the A20 event edit sheet and the booking actions menu. */
class BookingDetailFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var booking: BookingDetail? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(EventSheet.RESULT, this) { _, _ -> load() }
        childFragmentManager.setFragmentResultListener(RoomBlockSheet.RESULT, this) { _, _ -> load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, booking?.title ?: getString(R.string.tab_bookings))
        load()
    }

    private fun load() {
        if (view == null) return
        if (booking == null) b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            val billJob = if (AdminSession.canSeeMoney) async { apiCall { c.adminApi.bill(id) } } else null
            val r = apiCall { c.adminApi.booking(id) }
            val bill = (billJob?.await() as? ApiResult.Ok)?.value
            when (r) {
                is ApiResult.Ok -> {
                    booking = r.value
                    show(r.value, bill)
                    b.state.showContent()
                }
                is ApiResult.Err -> if (booking == null) b.state.showError(r.error) { load() } else b.root.showError(r.error)
            }
        }
    }

    private fun show(d: BookingDetail, bill: BillOut?) {
        val open = d.status == "tentative" || d.status == "confirmed"
        val canEdit = AdminSession.canCreate && open
        b.bar.setUp(this, d.title, d.ref, R.drawable.ic_more_vert, getString(R.string.tab_more)) { menu(d) }
        b.bar.barAction.visibility = if (AdminSession.canCreate && d.status != "cancelled") View.VISIBLE else View.GONE

        val col = b.content
        col.removeAllViews()

        // Hero: status, dates, customer, call / WhatsApp
        val hero = col.padCard()
        val pill = StatusPillView(requireContext())
        hero.addView(pill, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        AdminUi.bookingPill(pill, d.status, d.holdUntil, d.holdExpired)
        val days = AdminUi.days(d.startDate, d.endDate)
        hero.text(
            "${AdminUi.dateSpan(d.startDate, d.endDate)} · ${if (days == 1) getString(R.string.one_day) else getString(R.string.n_days, days)}",
            R.style.TextAppearance_EventFlow_Title, top = 8,
        )
        val primary = d.primary
        hero.text(listOfNotNull(d.customerName, primary?.phone).joinToString(" · "), R.style.TextAppearance_EventFlow_Body_Secondary, top = 2)
        if (primary != null) {
            val actions = hero.row(top = 12)
            actions.button(getString(R.string.call), BrandButton.Role.OUTLINE, R.drawable.ic_call) { AdminUi.call(requireContext(), primary.phone) }
            actions.button(getString(R.string.whatsapp), BrandButton.Role.OUTLINE, R.drawable.ic_chat) { AdminUi.whatsapp(requireContext(), null, primary.phone) }
        }
        if (d.status == "tentative") {
            val until = Dates.parseInstant(d.holdUntil)
            if (d.holdExpired) col.note(getString(R.string.status_hold_lapsed), warn = true)
            else if (until != null) col.note(getString(R.string.dates_held_till, Dates.dateTime(until)))
        }

        // Money
        if (bill != null) {
            col.sectionTitle(getString(R.string.money))
            val m = col.padCard()
            m.pair(getString(R.string.total), Money.inr(bill.totals.total), strong = true, top = 0)
            m.pair(getString(R.string.received), Money.inr(bill.totals.received), valueColor = R.color.ef_money_received)
            val bal = Money.parse(bill.totals.balance)
            m.pair(getString(R.string.balance), Money.inr(bal), strong = true, valueColor = if (bal.signum() > 0) R.color.ef_money_to_receive else null)
            val row = m.row(top = 12)
            row.button(getString(R.string.open_bill), BrandButton.Role.OUTLINE) { push(R.id.bill, BillFragment.ARG_ID) }
            if (AdminSession.canEditMoney && d.status != "cancelled") row.button(getString(R.string.add_payment)) { push(R.id.payment, PaymentFragment.ARG_ID) }
        }

        // Events
        col.sectionTitle(getString(R.string.events))
        val events = col.listCard()
        d.events.sortedBy { it.startsAt }.forEach { e ->
            events.addRow(
                R.drawable.ic_celebration,
                e.title.ifBlank { getString(AdminUi.eventType(e.eventType)) },
                listOfNotNull(
                    Dates.parseDate(e.eventDate)?.let(Dates::dayShort),
                    AdminUi.timeRangeInstants(e.startsAt, e.endsAt),
                    e.spaces.joinToString(", ") { it.name }.ifBlank { null },
                ).joinToString(" · "),
                endLine = e.guests?.let { getString(R.string.guests_n, Money.count(it.toLong())) },
                onClick = if (canEdit) ({ EventSheet.forBooking(id, e.id, e.toIn()).show(childFragmentManager, "event") }) else null,
            )
        }
        if (d.events.isEmpty()) events.addRow(null, getString(R.string.no_events_yet), chevron = false)
        if (canEdit) col.button(getString(R.string.add_event), BrandButton.Role.TEXT, R.drawable.ic_add, top = 4) {
            EventSheet.forBooking(id, date = d.startDate).show(childFragmentManager, "event")
        }

        // Rooms
        if (d.rooms.isNotEmpty() || canEdit) {
            col.sectionTitle(getString(R.string.rooms))
            if (d.rooms.isNotEmpty()) {
                val rooms = col.listCard()
                d.rooms.forEach { r ->
                    rooms.addRow(
                        R.drawable.ic_bed,
                        getString(R.string.rooms_line, r.rooms, r.spaceName, AdminUi.dateSpan(r.checkIn, r.checkOut)),
                        if (r.nights == 1) getString(R.string.one_night) else getString(R.string.n_nights, r.nights),
                        action = if (canEdit) getString(R.string.remove) else null,
                        onAction = { removeRooms(r.id) },
                    )
                }
            }
            if (canEdit) col.button(getString(R.string.add_rooms), BrandButton.Role.TEXT, R.drawable.ic_add, top = 4) {
                RoomBlockSheet.forBooking(id, d.startDate).show(childFragmentManager, "rooms")
            }
        }

        // More
        col.sectionTitle(getString(R.string.tab_more))
        val more = col.listCard()
        more.addRow(R.drawable.ic_description, getString(R.string.documents)) { push(R.id.documents, DocumentsFragment.ARG_ID) }
        more.addRow(R.drawable.ic_groups, getString(R.string.family_app), getString(R.string.family_code) + " " + d.clientCode) {
            push(R.id.familyAccess, FamilyAccessFragment.ARG_ID)
        }
        if (d.events.isNotEmpty()) more.addRow(R.drawable.ic_task_alt, getString(R.string.team_tasks), getString(R.string.team_tasks_line)) {
            val evs = d.events.sortedBy { it.startsAt }
            fun open(eventId: String) = AuthSession.push(findNavController(), R.id.event, bundleOf(EventFragment.ARG_ID to eventId))
            if (evs.size == 1) open(evs[0].id)
            else com.google.android.material.dialog.MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.which_event)
                .setItems(evs.map { e -> e.title.ifBlank { getString(AdminUi.eventType(e.eventType)) } }.toTypedArray()) { _, which -> open(evs[which].id) }
                .show()
        }

        if (!d.notes.isNullOrBlank()) {
            col.sectionTitle(getString(R.string.notes))
            col.text(d.notes, R.style.TextAppearance_EventFlow_Body)
        }
    }

    private fun EventOut.toIn() = EventIn(
        title = title, eventType = eventType, eventDate = eventDate, startTime = startTime, endTime = endTime,
        guests = guests, notes = notes, spaceIds = spaces.map { it.spaceId },
    )

    private fun push(dest: Int, key: String) = AuthSession.push(findNavController(), dest, bundleOf(key to id))

    // ---------------------------------------------------------------- actions

    private fun menu(d: BookingDetail) {
        val popup = PopupMenu(requireContext(), b.bar.barAction)
        val m = popup.menu
        if (d.status == "tentative") {
            m.add(0, 1, 0, R.string.confirm_booking)
            m.add(0, 2, 0, R.string.keep_dates_more)
        }
        m.add(0, 3, 0, R.string.rename_booking)
        if (d.status == "confirmed") m.add(0, 4, 0, R.string.mark_completed)
        if (AdminSession.canCancel && (d.status == "tentative" || d.status == "confirmed")) m.add(0, 5, 0, R.string.cancel_booking)
        popup.setOnMenuItemClickListener {
            when (it.itemId) {
                1 -> patch(BookingPatchIn(status = "confirmed"))
                2 -> run { val c = requireContext().container; act { c.adminApi.extendHold(id, HoldIn(7)) } }
                3 -> rename(d)
                4 -> patch(BookingPatchIn(status = "completed"))
                5 -> requireContext().confirm(
                    getString(R.string.cancel_booking_q), getString(R.string.cancel_booking_line),
                    getString(R.string.cancel_booking), keepText = getString(R.string.keep_booking),
                ) { patch(BookingPatchIn(status = "cancelled")) }
            }
            true
        }
        popup.show()
    }

    private fun rename(d: BookingDetail) {
        val ctx = requireContext()
        val box = FrameLayout(ctx).apply { val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val field = box.input(getString(R.string.field_booking_name), d.title)
        MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.rename_booking)
            .setView(box)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save) { _, _ -> field.value.takeIf { it.isNotBlank() }?.let { patch(BookingPatchIn(title = it)) } }
            .show()
        field.editText?.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS
    }

    private fun removeRooms(blockId: String) {
        requireContext().confirm(getString(R.string.remove) + "?", "", getString(R.string.remove)) {
            val c = requireContext().container
            act { c.adminApi.deleteRooms(id, blockId) }
        }
    }

    private fun patch(body: BookingPatchIn) {
        val c = requireContext().container
        act { c.adminApi.editBooking(id, body) }
    }

    private fun act(call: suspend () -> BookingDetail) {
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { call() }) {
                is ApiResult.Ok -> {
                    showSaved()
                    load()
                }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
