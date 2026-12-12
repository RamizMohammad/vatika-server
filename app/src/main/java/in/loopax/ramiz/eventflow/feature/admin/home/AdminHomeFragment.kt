package `in`.loopax.ramiz.eventflow.feature.admin.home

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import android.widget.LinearLayout
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentAdminHomeBinding
import `in`.loopax.ramiz.eventflow.databinding.ItemHomeEventBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.HomeEvent
import `in`.loopax.ramiz.eventflow.feature.admin.HomeOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.newbooking.NewBookingCustomerFragment
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.roleWord
import `in`.loopax.ramiz.eventflow.ui.motion.countUp
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.Glass
import `in`.loopax.ramiz.eventflow.ui.widget.StatusPillView
import `in`.loopax.ramiz.eventflow.feature.admin.events.EventFragment
import kotlinx.coroutines.launch

/**
 * A07 Owner, A08 Manager and A09 Accountant home in one screen. What shows depends on the person's
 * permissions: money only with money.view (A08 shows none), the accountant gets the day's in/out.
 */
class AdminHomeFragment : Fragment(R.layout.fragment_admin_home) {

    private val b by viewBinding(FragmentAdminHomeBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        b.refresh.setColorSchemeColors(VenueTheme.current.primary)
        b.refresh.setOnRefreshListener { load(pull = true) }
        b.bottom.main.text = requireContext().bilingual(R.string.new_booking)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.newBookingCustomer, bundleOf(NewBookingCustomerFragment.ARG_FRESH to true)) }
        b.eye.setOnClickListener {
            hidden = !hidden
            last?.let { showMoney(it) }
        }
        b.tileEnquiries.setOnClickListener { AuthSession.push(findNavController(), R.id.enquiries) }
        b.tileUpcoming.setOnClickListener { AuthSession.go(findNavController(), R.id.bookings) }
        load(pull = false)
    }

    private var last: HomeOut? = null

    private fun load(pull: Boolean) {
        val c = requireContext().container
        if (!pull && last == null) b.state.showLoading()
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            b.bar.setUp(this@AdminHomeFragment, VenueTheme.branding.value.name ?: getString(R.string.tab_home))
            val r = apiCall { c.adminApi.home() }
            b.refresh.isRefreshing = false
            when (r) {
                is ApiResult.Ok -> {
                    last = r.value
                    show(r.value)
                    b.state.showContent()
                }
                is ApiResult.Err -> if (last == null) b.state.showError(r.error) { load(false) }
            }
        }
    }

    private fun show(h: HomeOut) {
        val ctx = requireContext()
        val me = AdminSession.me
        val first = (me?.displayName ?: me?.name ?: "").trim().split(" ").firstOrNull().orEmpty()
        b.greeting.text = getString(R.string.namaste_ji, first)
        val today = Dates.parseDate(h.today) ?: Dates.today()
        b.dateLine.text = listOfNotNull(VenueTheme.branding.value.name, Dates.dayLong(today)).joinToString(" · ")
        val role = AdminSession.role
        b.roleChip.set(
            if (role == "accountant") StatusPillView.Status.DOING else StatusPillView.Status.DONE,
            getString(if (role == "owner") R.string.chip_admin else roleWord(role)),
        )
        b.bottom.root.isVisible = AdminSession.canCreate

        val money = AdminSession.canSeeMoney && h.month != null
        val accountant = role == "accountant" && money
        b.moneyHero.isVisible = money && !accountant
        b.acctCard.isVisible = accountant
        b.acctRowsCard.isVisible = accountant
        b.eventHero.isVisible = !money
        if (money) showMoney(h)

        // Manager hero: today's main event (or the next one).
        val main = h.eventsToday.firstOrNull() ?: h.nextEvent
        if (!money) {
            if (main != null) {
                b.eventHeroKicker.setText(if (h.eventsToday.isNotEmpty()) R.string.today else R.string.next_event)
                b.eventHeroTitle.text = main.bookingTitle
                b.eventHeroLine.text = eventLine(main, withDate = h.eventsToday.isEmpty())
                b.eventHero.setOnClickListener { openBooking(main.bookingId) }
            } else {
                b.eventHeroKicker.setText(R.string.today)
                b.eventHeroTitle.setText(R.string.nothing_today)
                b.eventHeroLine.text = ""
                b.eventHero.setOnClickListener(null)
            }
            b.eventHero.repaint()
        }

        // Today carousel
        b.todayEvents.removeAllViews()
        h.eventsToday.forEach { e ->
            val card = ItemHomeEventBinding.inflate(LayoutInflater.from(ctx), b.todayEvents, false)
            card.title.text = e.bookingTitle
            card.event.text = getString(AdminUi.eventType(e.eventType)).let { t -> if (e.eventTitle.isNotBlank()) e.eventTitle else t }
            card.line.text = eventLine(e, withDate = false)
            card.root.setOnClickListener { AuthSession.push(findNavController(), R.id.event, bundleOf(EventFragment.ARG_ID to e.eventId)) }
            b.todayEvents.addView(card.root)
        }
        b.todayScroll.isVisible = h.eventsToday.isNotEmpty()
        b.todayEmpty.isVisible = h.eventsToday.isEmpty()
        b.todayEmpty.text = h.nextEvent?.let { "${getString(R.string.nothing_today)}. ${getString(R.string.next_event)}: ${it.bookingTitle}, ${Dates.parseInstant(it.startsAt)?.let(Dates::dateTime).orEmpty()}" }
            ?: getString(R.string.nothing_today)

        // Needs you
        b.needs.removeAllViews()
        h.needs.forEach { n ->
            when (n.kind) {
                "hold_ending" -> {
                    val whenText = Dates.parseInstant(n.`when`)?.let { Dates.dateTime(it) }.orEmpty()
                    b.needs.addRow(R.drawable.ic_schedule, n.title, getString(R.string.hold_ends, whenText), tone = R.color.ef_status_waiting) {
                        n.bookingId?.let { openBooking(it) }
                    }
                }
                "balance_due" -> {
                    val d = Dates.parseDate(n.`when`)?.let { Dates.dayShort(it) }.orEmpty()
                    b.needs.addRow(R.drawable.ic_payments, n.title, getString(R.string.balance_due_on, Money.inr(n.amount), d), tone = R.color.ef_money_to_receive) {
                        n.bookingId?.let { openBooking(it) }
                    }
                }
                "new_enquiries" -> b.needs.addRow(R.drawable.ic_campaign, getString(R.string.new_enquiries_n, n.count ?: 0)) {
                    AuthSession.push(findNavController(), R.id.enquiries)
                }
            }
        }
        if (h.needs.isEmpty()) b.needs.addRow(R.drawable.ic_check_circle, getString(R.string.all_good), tone = R.color.ef_status_done)

        // Due this week (money people)
        b.dueTitle.isVisible = money && h.dueThisWeek.isNotEmpty()
        b.dueCard.isVisible = b.dueTitle.isVisible
        b.due.removeAllViews()
        if (money) h.dueThisWeek.forEach { d ->
            b.due.addRow(
                R.drawable.ic_person, d.customerName, d.title, end = Money.inr(d.balance), endColor = R.color.ef_money_to_receive,
                action = getString(R.string.remind),
                onAction = {
                    lifecycleScope.launch {
                        val share = apiCall { requireContext().container.adminApi.share(d.bookingId, "confirmation") }
                        if (share is ApiResult.Ok) AdminUi.whatsapp(requireContext(), share.value.whatsappUrl, d.customerPhone)
                        else AdminUi.whatsapp(requireContext(), null, d.customerPhone)
                    }
                },
            ) { openBooking(d.bookingId) }
        }

        buildQuickActions()
        paintHome()
        b.tileEnquiriesN.countUp(h.newEnquiries.toLong())
        b.tileUpcomingN.countUp(h.upcomingBookings.toLong())
    }

    /** Round shortcuts under the hero: only what this person is allowed to do. */
    private fun buildQuickActions() {
        val ctx = requireContext()
        val brand = VenueTheme.current
        val nav = findNavController()
        data class Q(val icon: Int, val label: Int, val go: () -> Unit)
        val items = listOfNotNull(
            if (AdminSession.canCreate) Q(R.drawable.ic_campaign, R.string.add_enquiry) { AuthSession.push(nav, R.id.addEnquiry) } else null,
            Q(R.drawable.ic_calendar_month, R.string.tab_bookings) { AuthSession.go(nav, R.id.bookings) },
            if (AdminSession.canSeeMoney) Q(R.drawable.ic_account_balance, R.string.add_entry) { AuthSession.push(nav, R.id.addEntry) } else null,
            Q(R.drawable.ic_bed, R.string.guest_rooms) { AuthSession.push(nav, R.id.rooms) },
        )
        b.quick.removeAllViews()
        b.quick.isVisible = items.isNotEmpty()
        val press = android.animation.AnimatorInflater.loadStateListAnimator(ctx, R.animator.ef_press)
        items.forEach { q ->
            val cell = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.CENTER_HORIZONTAL
                isClickable = true
                isFocusable = true
                contentDescription = getString(q.label)
                stateListAnimator = press.clone()
                setOnClickListener { q.go() }
            }
            val circle = android.widget.ImageView(ctx).apply {
                setImageResource(q.icon)
                imageTintList = ColorStateList.valueOf(brand.primary)
                background = Glass.light(ctx, -1f)
                elevation = ctx.dp(3f)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) outlineSpotShadowColor = brand.primary
                val p = ctx.dpInt(16); setPadding(p, p, p, p)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            cell.addView(circle, LinearLayout.LayoutParams(ctx.dpInt(58), ctx.dpInt(58)).apply { topMargin = ctx.dpInt(4) })
            cell.addView(android.widget.TextView(ctx).apply {
                TextViewCompat.setTextAppearance(this, R.style.TextAppearance_EventFlow_Label)
                setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 12.5f)
                text = getString(q.label)
                gravity = android.view.Gravity.CENTER
                maxLines = 2
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpInt(8) })
            b.quick.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    /** The tiles' icon circles and the 'no events today' line wear the venue colour. */
    private fun paintHome() {
        val ctx = requireContext()
        val brand = VenueTheme.current
        listOf(b.tileEnquiriesIcon, b.tileUpcomingIcon).forEach {
            it.backgroundTintList = ColorStateList.valueOf(brand.primaryTint)
            it.imageTintList = ColorStateList.valueOf(brand.primary)
        }
        b.todayEmpty.background = Glass.light(ctx, 18f)
        val p = ctx.dpInt(16)
        b.todayEmpty.setPadding(p, p, p, p)
        b.todayEmpty.compoundDrawablePadding = ctx.dpInt(12)
        val d = androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_today)?.mutate()
        d?.setTint(brand.primary)
        b.todayEmpty.setCompoundDrawablesRelativeWithIntrinsicBounds(d, null, null, null)
        b.todayEmpty.gravity = android.view.Gravity.CENTER_VERTICAL
    }

    private fun showMoney(h: HomeOut) {
        val m = h.month ?: return
        fun hide(s: String) = if (hidden) "₹ • • • •" else s
        b.eye.setImageResource(if (hidden) R.drawable.ic_visibility_off else R.drawable.ic_visibility)
        b.eye.contentDescription = getString(if (hidden) R.string.show_amounts else R.string.hide_amounts)
        b.eye.imageTintList = ColorStateList.valueOf(VenueTheme.current.onPrimary)
        // The month's takings count up like a meter; hidden amounts never animate.
        if (hidden) {
            b.monthReceived.amount = Money.parse(m.received)
            b.monthReceived.text = hide("")
        } else {
            b.monthReceived.animateTo(Money.parse(m.received))
        }
        b.spentBox.isVisible = m.spent != null
        b.monthSpent.text = hide(Money.inr(m.spent))
        // Label on one line, amount under it, each in a glass chip on the hero.
        b.monthToReceive.text = "${getString(R.string.to_receive)}\n${hide(Money.inr(m.toReceive))}"
        b.monthToPay.isVisible = m.toPay != null
        b.monthToPay.text = "${getString(R.string.to_pay)}\n${hide(Money.inr(m.toPay))}"
        val ink = VenueTheme.current.onPrimary
        b.monthToReceive.background = Glass.onColor(requireContext(), 14f, ink)
        b.monthToPay.background = Glass.onColor(requireContext(), 14f, ink)
        b.moneyHero.repaint()

        h.todayMoney?.let { t ->
            b.todayIn.animateTo(Money.parse(t.cameIn))
            b.todayOut.text = t.wentOut?.let { Money.inr(it) } ?: "—"
            b.todayCash.text = getString(R.string.cash_in_hand_today, Money.inr(t.cashIn))
        }
        b.acctRows.removeAllViews()
        b.acctRows.addRow(null, getString(R.string.to_receive_customers), end = Money.inr(m.toReceive), endColor = R.color.ef_money_to_receive) {
            AuthSession.go(findNavController(), R.id.bookings)
        }
        if (m.toPay == null) b.acctRows.addRow(null, getString(R.string.to_pay), line = getString(R.string.spent_later), chevron = false)
    }

    private fun eventLine(e: HomeEvent, withDate: Boolean): String {
        val start = Dates.parseInstant(e.startsAt)
        val time = start?.let { if (withDate) Dates.dateTime(it) else Dates.time(it) }
        return listOfNotNull(
            e.spaces.joinToString(", ").ifBlank { null },
            time,
            e.guests?.let { getString(R.string.guests_n, Money.count(it.toLong())) },
        ).joinToString(" · ")
    }

    private fun openBooking(id: String) {
        AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to id))
    }

    companion object {
        /** 'Hide amounts' stays while the app is open. */
        private var hidden = false
    }
}
