package `in`.loopax.ramiz.eventflow.feature.admin.bookings

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.DayOut
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.newbooking.NewBookingCustomerFragment
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime

/** A13 One day: each place with its events and the free gaps between them, and rooms booked of total. */
class DayViewFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private lateinit var date: LocalDate

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        date = Dates.parseDate(arguments?.getString(ARG_DATE)) ?: Dates.today()
        load()
    }

    private fun load() {
        b.bar.setUp(this, Dates.dayLong(date), date.year.toString())
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val spacesJob = async { apiCall { c.adminApi.spaces() } }
            val day = apiCall { c.adminApi.availability(date.toString(), date.toString()) }
            val spaces = spacesJob.await()
            when {
                day is ApiResult.Err -> b.state.showError(day.error) { load() }
                spaces is ApiResult.Err -> b.state.showError(spaces.error) { load() }
                day is ApiResult.Ok && spaces is ApiResult.Ok -> {
                    show(day.value.days.firstOrNull() ?: DayOut(date.toString()), spaces.value)
                    b.state.showContent()
                }
            }
        }
    }

    private fun show(day: DayOut, spaces: List<SpaceOut>) {
        val col = b.content
        col.removeAllViews()
        val nav = col.row()
        nav.button(Dates.dayShort(date.minusDays(1)), BrandButton.Role.TEXT, R.drawable.ic_chevron_left) {
            date = date.minusDays(1); load()
        }
        nav.button(Dates.dayShort(date.plusDays(1)), BrandButton.Role.TEXT, R.drawable.ic_chevron_right) {
            date = date.plusDays(1); load()
        }
        val canBook = AdminSession.canCreate && !date.isBefore(Dates.today())

        spaces.filterNot { it.isRooms }.forEach { space ->
            col.sectionTitle(space.name)
            val list = col.listCard()
            val slots = day.slots.filter { it.spaceId == space.id }.sortedBy { it.startsAt }
            // Free gaps between 8 AM and midnight, around the booked blocks.
            var cursor = DAY_START
            val dayEnd = LocalTime.MAX
            fun gap(from: LocalTime, to: LocalTime) {
                if (java.time.Duration.between(from, to).toMinutes() < 60) return
                list.addRow(
                    R.drawable.ic_event_available,
                    getString(R.string.free_from_to, "${Dates.time(from)} – ${if (to == dayEnd) "12:00 AM" else Dates.time(to)}"),
                    tone = R.color.ef_status_done,
                    action = if (canBook) getString(R.string.book) else null,
                    onAction = { book() },
                )
            }
            slots.forEach { s ->
                val start = Dates.parseInstant(s.startsAt)?.let { Dates.local(it) }
                val end = Dates.parseInstant(s.endsAt)?.let { Dates.local(it) }
                val startT = if (start == null || start.toLocalDate().isBefore(date)) LocalTime.MIN else start.toLocalTime()
                val endT = if (end == null || end.toLocalDate().isAfter(date)) dayEnd else end.toLocalTime()
                if (startT.isAfter(cursor)) gap(cursor, startT)
                if (endT.isAfter(cursor)) cursor = endT
                list.addRow(
                    if (s.status == "tentative") R.drawable.ic_schedule else R.drawable.ic_event,
                    s.bookingTitle,
                    listOfNotNull(AdminUi.timeRangeInstants(s.startsAt, s.endsAt), s.eventTitle.ifBlank { null }).joinToString(" · "),
                    endLine = getString(if (s.status == "tentative") R.string.status_tentative else R.string.status_confirmed),
                    tone = if (s.status == "tentative") R.color.ef_status_waiting else null,
                ) { AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to s.bookingId)) }
            }
            if (cursor.isBefore(dayEnd)) gap(cursor, dayEnd)
            if (list.childCount == 0) list.addRow(R.drawable.ic_event_busy, getString(R.string.full), chevron = false)
        }

        val roomSpaces = spaces.filter { it.isRooms }
        if (roomSpaces.isNotEmpty()) {
            col.sectionTitle(getString(R.string.guest_rooms))
            val list = col.listCard()
            roomSpaces.forEach { rs ->
                val night = day.rooms.firstOrNull { it.spaceId == rs.id }
                val line = night?.let { getString(R.string.rooms_booked_of, it.booked, it.total) } ?: getString(R.string.all_free)
                list.addRow(R.drawable.ic_bed, rs.name, line) {
                    AuthSession.push(findNavController(), R.id.rooms, bundleOf(RoomsFragment.ARG_DATE to date.toString()))
                }
            }
        }
        if (canBook) col.button(getString(R.string.book_this_day), top = 24) { book() }
    }

    private fun book() = AuthSession.push(
        findNavController(), R.id.newBookingCustomer,
        bundleOf(NewBookingCustomerFragment.ARG_FRESH to true, NewBookingCustomerFragment.ARG_DATE to date.toString()),
    )

    companion object {
        const val ARG_DATE = "date"
        private val DAY_START: LocalTime = LocalTime.of(8, 0)
    }
}
