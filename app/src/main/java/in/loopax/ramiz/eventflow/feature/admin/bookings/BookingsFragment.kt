package `in`.loopax.ramiz.eventflow.feature.admin.bookings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetDialog
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentBookingsBinding
import `in`.loopax.ramiz.eventflow.databinding.ItemBookingCardBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.AvailabilityOut
import `in`.loopax.ramiz.eventflow.feature.admin.BookingCard
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.newbooking.NewBookingCustomerFragment
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import `in`.loopax.ramiz.eventflow.ui.widget.MonthGridView
import `in`.loopax.ramiz.eventflow.ui.widget.StatusPillView
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

/** A11 Bookings (cards by month, filters, search) and A12 Calendar (month grid, space filter, day sheet). */
class BookingsFragment : Fragment(R.layout.fragment_bookings) {

    private val b by viewBinding(FragmentBookingsBinding::bind)
    private val adapter = CardsAdapter { openBooking(it.id) }
    private var cards: List<BookingCard> = emptyList()
    private var spaces: List<SpaceOut> = emptyList()
    private var month: YearMonth = YearMonth.from(Dates.today())
    private var availability: AvailabilityOut? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        b.bar.setUp(this, getString(R.string.tab_bookings))
        b.list.layoutManager = LinearLayoutManager(requireContext())
        b.list.adapter = adapter
        b.refresh.setColorSchemeColors(VenueTheme.current.primary)
        b.refresh.setOnChildScrollUpCallback { _, _ -> b.list.canScrollVertically(-1) }
        b.refresh.setOnRefreshListener { loadCards() }

        b.bottom.main.text = requireContext().bilingual(R.string.new_booking)
        b.bottom.root.isVisible = AdminSession.canCreate
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.newBookingCustomer, bundleOf(NewBookingCustomerFragment.ARG_FRESH to true)) }

        FILTERS.forEach { (key, label) -> b.filters.chip(getString(label), key, checked = key == filter) }
        b.filters.onChecked {
            filter = b.filters.checkedKey ?: "upcoming"
            loadCards()
        }
        b.searchEdit.doAfterTextChanged { showCards() }

        b.modeCalendar.isChecked = calendarMode
        b.mode.setOnCheckedStateChangeListener { _, _ ->
            calendarMode = b.modeCalendar.isChecked
            showMode()
        }
        b.prev.setOnClickListener { month = month.minusMonths(1); loadMonth() }
        b.next.setOnClickListener { month = month.plusMonths(1); loadMonth() }
        b.grid.onDayClick = { daySheet(it) }
        b.legend.text = "▬ ${getString(R.string.legend_confirmed)}    ▭ ${getString(R.string.legend_tentative)}"
        b.calendarLinks.removeAllViews()
        b.calendarLinks.listCard().addRow(R.drawable.ic_bed, getString(R.string.guest_rooms)) {
            AuthSession.push(findNavController(), R.id.rooms)
        }

        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(requireContext().container)
            b.bar.setUp(this@BookingsFragment, getString(R.string.tab_bookings))
            b.bottom.root.isVisible = AdminSession.canCreate
        }
        showMode()
        loadCards()
    }

    private fun showMode() {
        b.listBox.isVisible = !calendarMode
        b.calendarBox.isVisible = calendarMode
        if (calendarMode) {
            if (spaces.isEmpty()) loadSpaces()
            loadMonth()
        }
    }

    // ---------------------------------------------------------------- list

    private fun loadCards() {
        val c = requireContext().container
        if (cards.isEmpty()) b.state.showLoading()
        val status = filter.takeIf { it != "upcoming" && it != "all" }
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.bookingCards(status) }
            b.refresh.isRefreshing = false
            when (r) {
                is ApiResult.Ok -> {
                    cards = r.value
                    showCards()
                }
                is ApiResult.Err -> if (cards.isEmpty()) b.state.showError(r.error) { loadCards() } else b.root.showError(r.error)
            }
        }
    }

    private fun showCards() {
        val today = Dates.today()
        val q = b.searchEdit.text?.toString()?.trim()?.lowercase().orEmpty()
        val shown = cards
            .filter { filter != "upcoming" || ((Dates.parseDate(it.endDate) ?: today) >= today && it.status != "cancelled") }
            .filter {
                q.isEmpty() || it.title.lowercase().contains(q) || it.customerName.lowercase().contains(q) ||
                    it.ref.lowercase().contains(q) || it.customerPhone.orEmpty().contains(q)
            }
            .let { list -> if (filter == "upcoming") list.sortedBy { it.startDate } else list.sortedByDescending { it.startDate } }
        adapter.submit(shown, money = AdminSession.canSeeMoney)
        when {
            shown.isNotEmpty() -> b.state.showContent()
            cards.isEmpty() && filter == "upcoming" && q.isEmpty() ->
                if (AdminSession.canCreate) {
                    b.state.showEmpty(R.string.no_bookings, R.string.no_bookings_line, R.string.new_booking, R.drawable.ill_calendar) {
                        AuthSession.push(findNavController(), R.id.newBookingCustomer, bundleOf(NewBookingCustomerFragment.ARG_FRESH to true))
                    }
                } else b.state.showEmpty(R.string.no_bookings, art = R.drawable.ill_calendar)
            else -> b.state.showEmpty(R.string.no_bookings_filter, art = R.drawable.ill_calendar)
        }
    }

    // ---------------------------------------------------------------- calendar

    private fun loadSpaces() {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.spaces() }
            if (r is ApiResult.Ok) {
                spaces = r.value
                b.spaceFilter.removeAllViews()
                b.spaceFilter.chip(getString(R.string.all_spaces), "", checked = spaceFilter.isEmpty())
                spaces.filterNot { it.isRooms }.forEach { b.spaceFilter.chip(it.name, it.id, checked = it.id == spaceFilter) }
                b.spaceFilter.onChecked {
                    spaceFilter = b.spaceFilter.checkedKey.orEmpty()
                    paintGrid()
                }
                paintGrid()
            }
        }
    }

    private fun loadMonth() {
        val locale = if (Language.isHindi()) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
        b.monthTitle.text = month.format(DateTimeFormatter.ofPattern("MMMM yyyy", locale))
        b.grid.today = Dates.today()
        b.grid.month = month
        b.grid.days = emptyMap()
        b.gridLoading.isVisible = true
        val asked = month
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.availability(asked.atDay(1).toString(), asked.atEndOfMonth().toString()) }
            if (asked != month) return@launch
            b.gridLoading.isVisible = false
            when (r) {
                is ApiResult.Ok -> {
                    availability = r.value
                    paintGrid()
                }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    private fun paintGrid() {
        val a = availability ?: return
        val map = HashMap<LocalDate, MonthGridView.DayInfo>()
        a.days.forEach { d ->
            val date = Dates.parseDate(d.date) ?: return@forEach
            val slots = d.slots.filter { spaceFilter.isEmpty() || it.spaceId == spaceFilter }
            val byBooking = slots.groupBy { it.bookingId }.mapValues { it.value.first().status }
            map[date] = MonthGridView.DayInfo(
                confirmed = byBooking.values.count { it == "confirmed" || it == "completed" },
                tentative = byBooking.values.count { it == "tentative" },
                roomsBooked = d.rooms.sumOf { it.booked },
                roomsTotal = d.rooms.sumOf { it.total },
            )
        }
        b.grid.days = map
    }

    private fun daySheet(date: LocalDate) {
        val ctx = requireContext()
        val dialog = BottomSheetDialog(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpInt(20)
            setPadding(p, p / 2, p, p)
        }
        col.text(Dates.dayLong(date), R.style.TextAppearance_EventFlow_Title, bottom = 8)
        val day = availability?.days?.firstOrNull { it.date == date.toString() }
        val slots = day?.slots.orEmpty().filter { spaceFilter.isEmpty() || it.spaceId == spaceFilter }
        val names = spaces.associate { it.id to it.name }
        if (slots.isEmpty() && day?.rooms.orEmpty().none { it.booked > 0 }) {
            col.text(getString(R.string.day_free), R.style.TextAppearance_EventFlow_Body_Secondary, bottom = 8)
        } else {
            val list = col.listCard()
            slots.sortedBy { it.startsAt }.forEach { s ->
                val row = list.addRow(
                    if (s.status == "tentative") R.drawable.ic_schedule else R.drawable.ic_event_available,
                    s.bookingTitle,
                    listOfNotNull(names[s.spaceId], AdminUi.timeRangeInstants(s.startsAt, s.endsAt), s.eventTitle.ifBlank { null }).joinToString(" · "),
                    tone = if (s.status == "tentative") R.color.ef_status_waiting else null,
                ) {
                    dialog.dismiss()
                    openBooking(s.bookingId)
                }
                row.root.contentDescription = "${s.bookingTitle}, ${getString(if (s.status == "tentative") R.string.status_tentative else R.string.status_confirmed)}"
            }
            day?.rooms.orEmpty().filter { it.total > 0 }.forEach { r ->
                list.addRow(R.drawable.ic_bed, names[r.spaceId] ?: getString(R.string.rooms), getString(R.string.rooms_booked_of, r.booked, r.total), chevron = false)
            }
        }
        val actions = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpInt(16) })
        actions.button(getString(R.string.open_day), BrandButton.Role.OUTLINE) {
            dialog.dismiss()
            AuthSession.push(findNavController(), R.id.dayView, bundleOf(DayViewFragment.ARG_DATE to date.toString()))
        }
        if (AdminSession.canCreate && !date.isBefore(Dates.today())) {
            actions.button(getString(R.string.book_this_day)) {
                dialog.dismiss()
                AuthSession.push(findNavController(), R.id.newBookingCustomer, bundleOf(NewBookingCustomerFragment.ARG_FRESH to true, NewBookingCustomerFragment.ARG_DATE to date.toString()))
            }
        }
        dialog.setContentView(col)
        dialog.show()
    }

    private fun openBooking(id: String) =
        AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to id))

    companion object {
        private val FILTERS = listOf(
            "upcoming" to R.string.filter_upcoming,
            "tentative" to R.string.status_tentative,
            "confirmed" to R.string.status_confirmed,
            "completed" to R.string.status_completed,
            "cancelled" to R.string.status_cancelled,
            "all" to R.string.all_spaces,
        )

        // Kept while the app is open, so coming back from a booking lands where the person was.
        private var filter = "upcoming"
        private var calendarMode = false
        private var spaceFilter = ""
    }
}

/** Cards with a month heading ("February 2027") before each new month. */
private class CardsAdapter(private val onClick: (BookingCard) -> Unit) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    private sealed interface Item
    private data class Head(val title: String) : Item
    private data class Card(val card: BookingCard) : Item

    private var items: List<Item> = emptyList()
    private var money = false

    fun submit(cards: List<BookingCard>, money: Boolean) {
        this.money = money
        val locale = if (Language.isHindi()) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
        val fmt = DateTimeFormatter.ofPattern("MMMM yyyy", locale)
        val out = ArrayList<Item>()
        var last: YearMonth? = null
        cards.forEach { c ->
            val ym = Dates.parseDate(c.startDate)?.let { YearMonth.from(it) }
            if (ym != null && ym != last) {
                out += Head(ym.format(fmt))
                last = ym
            }
            out += Card(c)
        }
        items = out
        @Suppress("NotifyDataSetChanged")
        notifyDataSetChanged()
    }

    override fun getItemCount() = items.size
    override fun getItemViewType(position: Int) = if (items[position] is Head) 0 else 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inf = LayoutInflater.from(parent.context)
        return if (viewType == 0) {
            val t = android.widget.TextView(parent.context)
            TextViewCompat.setTextAppearance(t, R.style.TextAppearance_EventFlow_Label_Secondary)
            t.layoutParams = RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            val p = parent.context.dpInt(8)
            t.setPadding(0, p * 2, 0, p)
            object : RecyclerView.ViewHolder(t) {}
        } else {
            CardHolder(ItemBookingCardBinding.inflate(inf, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val item = items[position]) {
            is Head -> (holder.itemView as android.widget.TextView).text = item.title
            is Card -> (holder as CardHolder).bind(item.card)
        }
    }

    private inner class CardHolder(val v: ItemBookingCardBinding) : RecyclerView.ViewHolder(v.root) {
        fun bind(c: BookingCard) {
            val ctx = v.root.context
            v.title.text = c.title
            AdminUi.bookingPill(v.pill, c.status, c.holdUntil, c.holdExpired)
            val days = AdminUi.days(c.startDate, c.endDate)
            v.dates.text = listOf(
                AdminUi.dateSpan(c.startDate, c.endDate),
                if (days == 1) ctx.getString(R.string.one_day) else ctx.getString(R.string.n_days, days),
            ).joinToString(" · ")
            v.dates.setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_calendar_month, 0, 0, 0)
            v.line.text = listOfNotNull(
                when (c.eventsCount) {
                    0 -> null
                    1 -> ctx.getString(R.string.one_event)
                    else -> ctx.getString(R.string.n_events, c.eventsCount)
                },
                c.roomsCount.takeIf { it > 0 }?.let { ctx.getString(R.string.n_rooms, it) },
                c.spaces.joinToString(", ").ifBlank { null },
            ).joinToString(" · ")
            v.line.isVisible = v.line.text.isNotBlank()
            v.customer.text = c.customerName
            val balance = Money.parse(c.balance)
            v.balance.isVisible = money && c.balance != null && balance.signum() > 0 && c.status != "cancelled"
            v.balance.text = ctx.getString(R.string.balance_amount, Money.inr(balance))
            v.root.setOnClickListener { onClick(c) }
            v.pill.isVisible = true
            if (c.status == "cancelled") v.root.alpha = 0.6f else v.root.alpha = 1f
            if (c.status == "completed") v.pill.set(StatusPillView.Status.TODO, R.string.status_completed)
        }
    }
}
