package `in`.loopax.ramiz.eventflow.feature.admin.bookings

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.GridLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AvailabilityOut
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.newbooking.NewBookingCustomerFragment
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A14 Guest rooms: a week strip, the night's booked/free tiles, and who has the rooms that night. */
class RoomsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private lateinit var weekStart: LocalDate
    private lateinit var night: LocalDate
    private var data: AvailabilityOut? = null
    private var spaces: List<SpaceOut> = emptyList()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        night = Dates.parseDate(arguments?.getString(ARG_DATE)) ?: Dates.today()
        weekStart = night
        b.bar.setUp(this, getString(R.string.guest_rooms))
        b.bottom.root.isVisible = AdminSession.canCreate
        b.bottom.main.text = requireContext().bilingual(R.string.book_rooms)
        b.bottom.main.setOnClickListener {
            AuthSession.push(findNavController(), R.id.newBookingCustomer, bundleOf(NewBookingCustomerFragment.ARG_FRESH to true, NewBookingCustomerFragment.ARG_DATE to night.toString()))
        }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val sp = async { apiCall { c.adminApi.spaces() } }
            val r = apiCall { c.adminApi.availability(weekStart.toString(), weekStart.plusDays(6).toString()) }
            val s = sp.await()
            when {
                r is ApiResult.Err -> b.state.showError(r.error) { load() }
                s is ApiResult.Err -> b.state.showError(s.error) { load() }
                r is ApiResult.Ok && s is ApiResult.Ok -> {
                    data = r.value
                    spaces = s.value.filter { it.isRooms }
                    if (spaces.isEmpty()) b.state.showEmpty(R.string.no_room_space, art = R.drawable.ill_rooms) else {
                        show()
                        b.state.showContent()
                    }
                }
            }
        }
    }

    private fun show() {
        val col = b.content
        col.removeAllViews()
        val week = col.chipGroup(single = true)
        (0L..6L).map { weekStart.plusDays(it) }.forEach { d -> week.chip(Dates.dayShort(d), d.toString(), checked = d == night) }
        week.chip("›", "next")
        week.onChecked {
            when (val key = week.checkedKey) {
                "next" -> {
                    weekStart = weekStart.plusDays(7); night = weekStart; load()
                }
                null -> Unit
                else -> {
                    night = LocalDate.parse(key); show()
                }
            }
        }
        val day = data?.days?.firstOrNull { it.date == night.toString() }
        spaces.forEach { space ->
            val n = day?.rooms?.firstOrNull { it.spaceId == space.id }
            val total = n?.total ?: (space.roomCount ?: space.capacity ?: 0)
            val booked = n?.booked ?: 0
            col.sectionTitle(space.name)
            val card = col.padCard()
            card.text(getString(R.string.tonight_summary, booked, (total - booked).coerceAtLeast(0)), R.style.TextAppearance_EventFlow_LabelLarge)
            card.addView(tiles(total, booked))
            val people = n?.bookings.orEmpty()
            if (people.isNotEmpty()) {
                val list = col.listCard(top = 12)
                people.forEach { p ->
                    list.addRow(R.drawable.ic_hotel, p.title, p.customerName, end = getString(R.string.n_rooms, p.rooms)) {
                        AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to p.bookingId))
                    }
                }
            }
        }
    }

    /** One small tile per room: brand fill = booked, outline = free. Rooms are counted, not named. */
    private fun tiles(total: Int, booked: Int): GridLayout {
        val ctx = requireContext()
        val grid = GridLayout(ctx).apply { columnCount = 6; setPadding(0, ctx.dpInt(12), 0, 0) }
        val brand = VenueTheme.current.primary
        val size = ctx.dpInt(44)
        for (i in 0 until total) {
            val t = TextView(ctx)
            TextViewCompat.setTextAppearance(t, R.style.TextAppearance_EventFlow_Label)
            t.gravity = Gravity.CENTER
            t.text = (i + 1).toString()
            t.setBackgroundResource(R.drawable.bg_error_card)
            if (i < booked) {
                t.backgroundTintList = ColorStateList.valueOf(brand)
                t.setTextColor(VenueTheme.current.onPrimary)
            } else {
                t.backgroundTintList = ColorStateList.valueOf(ctx.color(R.color.ef_status_done_bg))
                t.setTextColor(ctx.color(R.color.ef_status_done))
            }
            grid.addView(t, GridLayout.LayoutParams().apply {
                width = size; height = size
                setMargins(0, 0, ctx.dpInt(8), ctx.dpInt(8))
            })
        }
        return grid
    }

    companion object {
        const val ARG_DATE = "date"
    }
}
