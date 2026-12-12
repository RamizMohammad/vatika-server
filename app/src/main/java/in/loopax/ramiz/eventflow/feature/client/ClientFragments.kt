package `in`.loopax.ramiz.eventflow.feature.client

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import coil.load
import com.google.android.material.card.MaterialCardView
import `in`.loopax.ramiz.eventflow.ui.widget.EfDialog
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.FileFetch
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.bar
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.progressRow
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.pill
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pair
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.client.ClientUi.hero
import `in`.loopax.ramiz.eventflow.feature.client.ClientUi.ring
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import java.time.Instant

private fun FragmentSimpleListBinding.familyTab(title: CharSequence?) {
    VenueTheme.setLook(Look.VENUE)
    bar.root.isVisible = false
    tabBar.root.isVisible = false
    if (title != null) content.text(title, R.style.TextAppearance_EventFlow_Display, bottom = 8)
}

private fun Fragment.openEvent(id: String) = AuthSession.push(findNavController(), R.id.clientEvent, bundleOf(ClientEventFragment.ARG_ID to id))

private fun Fragment.callVenue(v: Venue?) {
    if (v?.phone != null) AdminUi.call(requireContext(), v.phone) else view?.showError(getString(R.string.c_no_phone))
}

private fun Fragment.areaLabel(a: Area): String = when (a.status) {
    "done" -> getString(R.string.task_done)
    "doing" -> getString(R.string.c_in_progress, a.ready)
    else -> getString(R.string.c_not_started)
}

/** Full-screen photo with caption, previous / next, save and share (C05 viewer). */
fun Fragment.showPhotos(list: List<CPhoto>, start: Int) {
    val ctx = requireContext()
    var i = start
    val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(8); setPadding(p, p, p, p) }
    val iv = ImageView(ctx).apply { adjustViewBounds = true; scaleType = ImageView.ScaleType.FIT_CENTER }
    col.addView(iv, LinearLayout.LayoutParams(-1, ctx.dpInt(420)))
    val cap = col.text("", R.style.TextAppearance_EventFlow_Label_Secondary, top = 6)
    cap.gravity = Gravity.CENTER
    fun paint() {
        val p = list[i]
        iv.load(ClientUi.photoUrl(ctx, p.id)) { placeholder(R.color.ef_skeleton) }
        cap.text = listOfNotNull(p.caption, TaskUi.instant(p.createdAt)?.let(Dates::time), "${i + 1} / ${list.size}").joinToString(" · ")
    }
    val nav = col.row(top = 8)
    nav.button("‹", BrandButton.Role.TEXT) { if (i > 0) { i--; paint() } }
    nav.button(getString(R.string.c_save), BrandButton.Role.OUTLINE, R.drawable.ic_download) { photoFile(list[i]) { f -> FileFetch.saveToDownloads(ctx, f, "image/jpeg").also { ok -> if (ok) showSaved(getString(R.string.c_saved)) } } }
    nav.button(getString(R.string.c_share), BrandButton.Role.OUTLINE, R.drawable.ic_share) { photoFile(list[i]) { f -> FileFetch.share(ctx, f, "image/jpeg") } }
    nav.button("›", BrandButton.Role.TEXT) { if (i < list.lastIndex) { i++; paint() } }
    paint()
    EfDialog(ctx).setView(col).show()
}

private fun Fragment.photoFile(p: CPhoto, then: suspend (java.io.File) -> Unit) {
    val ctx = requireContext()
    viewLifecycleOwner.lifecycleScope.launch {
        when (val r = apiCall { FileFetch.fetch(ctx, "client/photos/${p.id}", "photo-${p.id.take(8)}.jpg") }) {
            is ApiResult.Ok -> then(r.value)
            is ApiResult.Err -> view?.showError(r.error)
        }
    }
}

/** C02 Home: hero with countdown, Getting ready ring, event cards, latest photos, updates bell, call the venue. */
class ClientHomeFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.clientApi.home() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(h: ClientHome) {
        val ctx = requireContext()
        b.content.removeAllViews()
        b.familyTab(null)
        val col = b.content

        val top = col.row()
        top.addView(TextView(ctx).apply { setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge); text = h.venue.name }, LinearLayout.LayoutParams(0, -2, 1f))
        val bell = ImageView(ctx).apply {
            setImageResource(if (h.unread > 0) R.drawable.ic_notifications_active else R.drawable.ic_notifications)
            imageTintList = android.content.res.ColorStateList.valueOf(ctx.color(if (h.unread > 0) R.color.ef_gold else R.color.ef_ink_2))
            contentDescription = getString(R.string.updates)
            val p = ctx.dpInt(10); setPadding(p, p, p, p)
            setOnClickListener { AuthSession.push(findNavController(), R.id.clientUpdates) }
        }
        top.addView(bell, LinearLayout.LayoutParams(ctx.dpInt(48), ctx.dpInt(48)))

        val first = h.events.firstOrNull()
        col.hero(TaskUi.hero(first?.eventType ?: "wedding"), h.title, "${ClientUi.dates(h.startDate, h.endDate)} · ${h.venue.name}",
            ClientUi.countdown(ctx, h.startDate, h.endDate), top = 8)

        if (h.hasTasks) {
            val card = col.padCard(top = 16)
            val r = card.row()
            r.ring(h.ready, 96)
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpInt(16), 0, 0, 0) }
            r.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
            texts.text(getString(R.string.c_getting_ready), R.style.TextAppearance_EventFlow_Title)
            texts.text(h.doingLine ?: getString(if (h.ready == 100) R.string.c_all_ready else R.string.c_venue_preparing), R.style.TextAppearance_EventFlow_Body_Secondary, top = 2)
            (card.parent as MaterialCardView).setOnClickListener { AuthSession.go(findNavController(), R.id.clientProgress) }
        }

        if (h.events.isNotEmpty()) {
            col.sectionTitle(getString(R.string.c_your_events))
            val scroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false }
            val strip = LinearLayout(ctx)
            scroll.addView(strip)
            col.addView(scroll)
            h.events.forEach { e ->
                val card = MaterialCardView(ctx)
                strip.addView(card, LinearLayout.LayoutParams(ctx.dpInt(220), -2).apply { marginEnd = ctx.dpInt(12) })
                val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                card.addView(c)
                c.addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageResource(TaskUi.hero(e.eventType)) }, LinearLayout.LayoutParams(-1, ctx.dpInt(110)))
                val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(12); setPadding(p, p, p, p) }
                c.addView(t)
                t.text(e.title.ifBlank { getString(AdminUi.eventType(e.eventType)) }, R.style.TextAppearance_EventFlow_Title)
                t.text(TaskUi.instant(e.startsAt)?.let { "${Dates.dayShort(Dates.local(it).toLocalDate())} · ${Dates.time(it)}" }.orEmpty(), R.style.TextAppearance_EventFlow_Label_Secondary)
                card.setOnClickListener { openEvent(e.id) }
            }
            col.addView(TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge); setTextColor(VenueTheme.current.primary); text = getString(R.string.c_see_days)
                val p = ctx.dpInt(8); setPadding(0, p * 2, 0, p)
                setOnClickListener { AuthSession.push(findNavController(), R.id.clientDays) }
            })
        }

        if (h.showPhotos && h.photos.isNotEmpty()) {
            col.sectionTitle(getString(R.string.latest_photos))
            val scroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
            val strip = LinearLayout(ctx)
            scroll.addView(strip)
            col.addView(scroll)
            h.photos.forEachIndexed { i, p ->
                val card = MaterialCardView(ctx)
                strip.addView(card, LinearLayout.LayoutParams(ctx.dpInt(110), ctx.dpInt(110)).apply { marginEnd = ctx.dpInt(8) })
                val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = p.caption }
                card.addView(iv)
                iv.load(ClientUi.photoUrl(ctx, p.id)) { placeholder(R.color.ef_skeleton) }
                card.setOnClickListener { showPhotos(h.photos, i) }
            }
        }

        col.sectionTitle(getString(R.string.c_need_help))
        col.listCard().addRow(R.drawable.ic_call, getString(R.string.c_call_venue), h.venue.phoneLabel.ifBlank { null }, chevron = false) { callVenue(h.venue) }
    }
}

/** C03 Event: hero, guests, the plan for the evening, getting ready, Get directions. */
class ClientEventFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        b.bar.setUp(this, getString(R.string.event))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.clientApi.event(requireArguments().getString(ARG_ID)!!) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(d: CEventDetail) {
        val ctx = requireContext()
        val e = d.event
        val name = e.title.ifBlank { getString(AdminUi.eventType(e.eventType)) }
        b.bar.setUp(this, name)
        val col = b.content
        col.removeAllViews()
        col.hero(TaskUi.hero(e.eventType), name, ClientUi.whenLine(e), height = 220)
        if (e.guests != null) col.padCard(top = 12).pair(getString(R.string.c_guests), Money.count(e.guests.toLong()), strong = true, top = 0)
        if (d.plan.isNotEmpty()) {
            col.sectionTitle(getString(R.string.c_plan))
            val card = col.padCard()
            d.plan.forEachIndexed { i, p ->
                val r = card.row(top = if (i == 0) 0 else 12)
                r.alpha = if (p.done) 0.55f else 1f
                r.addView(TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge); setTextColor(ctx.color(R.color.ef_accent))
                    text = TaskUi.instant(p.at)?.let(Dates::time).orEmpty(); fontFeatureSettings = "tnum"
                }, LinearLayout.LayoutParams(ctx.dpInt(92), -2))
                r.addView(TextView(ctx).apply { setTextAppearance(R.style.TextAppearance_EventFlow_Body); text = (if (p.done) "✓ " else "") + p.title }, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }
        if (e.hasTasks) {
            col.sectionTitle(getString(R.string.c_getting_ready))
            col.padCard().progressRow(getString(R.string.c_getting_ready), getString(R.string.c_ready_line, e.ready), e.ready, color = R.color.ef_gold, labelStyle = R.style.TextAppearance_EventFlow_LabelLarge)
        }
        val map = d.venue.mapUrl
        b.bottom.root.isVisible = map != null
        b.bottom.main.text = ctx.bilingual(R.string.c_directions)
        b.bottom.main.setOnClickListener { AdminUi.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(map))) }
    }

    companion object {
        const val ARG_ID = "id"
    }
}

/** C04 Progress: event chips, a big ring, friendly areas (per team, no names) with a status and the last update. */
class ClientProgressFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var events: List<CEvent> = emptyList()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            if (events.isEmpty()) events = (apiCall { c.clientApi.home() } as? ApiResult.Ok)?.value?.events.orEmpty()
            when (val r = apiCall { c.clientApi.progress(eventId) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(p: ProgressOut) {
        val ctx = requireContext()
        b.content.removeAllViews()
        b.familyTab(getString(R.string.c_getting_ready))
        val col = b.content
        if (events.size > 1) {
            val chips = col.chipGroup(single = true)
            chips.chip(getString(R.string.chip_all), "all", checked = eventId == null)
            events.forEach { e -> chips.chip(e.title.ifBlank { getString(AdminUi.eventType(e.eventType)) }, e.id, checked = e.id == eventId) }
            chips.onChecked { eventId = chips.checkedKey?.takeIf { it != "all" }; load() }
        }
        if (!p.hasTasks) {
            col.emptyArt(R.drawable.ill_diya, getString(R.string.c_no_progress), getString(R.string.c_no_progress_line))
            return
        }
        val ringBox = LinearLayout(ctx).apply { gravity = Gravity.CENTER; orientation = LinearLayout.VERTICAL }
        col.addView(ringBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ctx.dpInt(16) })
        ringBox.ring(p.ready, 150)
        ringBox.text(getString(R.string.c_ready_line, p.ready), R.style.TextAppearance_EventFlow_Body_Secondary, top = 8).gravity = Gravity.CENTER
        val list = col.listCard(top = 16)
        p.areas.forEach { a ->
            val row = list.addRow(
                if (a.status == "done") R.drawable.ic_check_circle else R.drawable.ic_celebration, a.name,
                listOfNotNull(areaLabel(a), TaskUi.instant(a.updatedAt)?.let { Dates.ago(it) }).joinToString(" · "),
                tone = TaskUi.statusColor(if (a.status == "todo") "todo" else a.status),
                photo = a.photoId?.let { ClientUi.photoUrl(ctx, it) },
                chevron = false,
            )
            row.root.isClickable = false
        }
    }

    companion object {
        private var eventId: String? = null
    }
}

/** C05 Photos: event chips, a two-column gallery with soft captions; tap for the full-screen viewer. */
class ClientPhotosFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var events: List<CEvent> = emptyList()
    private var shared = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            (apiCall { c.clientApi.home() } as? ApiResult.Ok)?.value?.let { events = it.events; shared = it.showPhotos }
            if (!shared) { show(emptyList()); b.state.showContent(); return@launch }
            when (val r = apiCall { c.clientApi.photos(eventId) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(photos: List<CPhoto>) {
        val ctx = requireContext()
        b.content.removeAllViews()
        b.familyTab(getString(R.string.photos))
        val col = b.content
        if (!shared) { col.emptyArt(R.drawable.ill_photos, getString(R.string.c_photos_not_shared), getString(R.string.c_contact_venue)); return }
        if (events.size > 1) {
            val chips = col.chipGroup(single = true)
            chips.chip(getString(R.string.chip_all), "all", checked = eventId == null)
            events.forEach { e -> chips.chip(e.title.ifBlank { getString(AdminUi.eventType(e.eventType)) }, e.id, checked = e.id == eventId) }
            chips.onChecked { eventId = chips.checkedKey?.takeIf { it != "all" }; load() }
        }
        if (photos.isEmpty()) { col.emptyArt(R.drawable.ill_photos, getString(R.string.c_no_photos), getString(R.string.c_no_photos_line)); return }
        photos.chunked(2).forEachIndexed { rowIdx, pair ->
            val r = col.row(top = 10)
            pair.forEachIndexed { j, p ->
                val idx = rowIdx * 2 + j
                val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                r.addView(box, LinearLayout.LayoutParams(0, -2, 1f).apply { if (j == 0) marginEnd = ctx.dpInt(10) })
                val card = MaterialCardView(ctx).apply { radius = ctx.dpInt(16).toFloat() }
                box.addView(card, LinearLayout.LayoutParams(-1, ctx.dpInt(if (idx % 3 == 0) 200 else 160)))
                val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = p.caption }
                card.addView(iv)
                iv.load(ClientUi.photoUrl(ctx, p.id)) { placeholder(R.color.ef_skeleton) }
                box.text(listOfNotNull(p.caption, TaskUi.instant(p.createdAt)?.let(Dates::time)).joinToString(" · "), R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
                card.setOnClickListener { showPhotos(photos, idx) }
            }
            if (pair.size == 1) r.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        }
    }

    companion object {
        private var eventId: String? = null
    }
}

/** C06 Payments (only when shared): total, paid, balance, each payment with its receipt, the invoice. No pay button. */
class ClientPaymentsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var venue: Venue? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val home = (apiCall { c.clientApi.home() } as? ApiResult.Ok)?.value
            venue = home?.venue
            if (home != null && !home.showPayments) { show(null); b.state.showContent(); return@launch }
            when (val r = apiCall { c.clientApi.bill() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> if (r.error.code == "not_shared") { show(null); b.state.showContent() } else b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(bill: ClientBill?) {
        val ctx = requireContext()
        b.content.removeAllViews()
        b.familyTab(getString(R.string.payments))
        val col = b.content
        if (bill == null) {
            col.emptyArt(R.drawable.ill_ledger, getString(R.string.c_payments_not_shared), getString(R.string.c_contact_venue))
            col.button(getString(R.string.c_call_venue), BrandButton.Role.OUTLINE, R.drawable.ic_call, top = 16) { callVenue(venue) }
            return
        }
        val t = bill.totals
        val total = Money.parse(t.total)
        val paid = Money.parse(t.received)
        val card = col.padCard()
        val paidPct = if (total.signum() > 0) paid.multiply(java.math.BigDecimal(100)).divide(total, 0, java.math.RoundingMode.DOWN).toInt().coerceIn(0, 100) else 0
        card.text(getString(R.string.c_total, Money.inr(t.total)), R.style.TextAppearance_EventFlow_Title)
        card.progressRow(getString(R.string.paid), "$paidPct%", paidPct, top = 12, color = R.color.ef_money_received)
        card.pair(getString(R.string.paid), Money.inr(t.received), strong = true, valueColor = R.color.ef_money_received, top = 12)
        card.pair(getString(R.string.c_balance), Money.inr(t.balance), strong = true, valueColor = R.color.ef_money_to_receive)
        if (bill.payments.isNotEmpty()) {
            col.sectionTitle(getString(R.string.payments))
            val list = col.listCard()
            bill.payments.sortedByDescending { it.paidOn }.forEach { p ->
                val url = bill.receiptUrls[p.id]
                list.addRow(
                    R.drawable.ic_payments, Money.inr(p.amount),
                    listOfNotNull(Dates.parseDate(p.paidOn)?.let(Dates::date), getString(AdminUi.payMethod(p.method))).joinToString(" · "),
                    chevron = false,
                    action = if (url != null) getString(R.string.c_receipt) else null,
                    onAction = { if (url != null) AdminUi.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url))) },
                )
            }
        }
        col.listCard(top = 12).addRow(R.drawable.ic_description, getString(R.string.c_invoice), chevron = false, action = getString(R.string.c_open), onAction = {
            AdminUi.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(bill.invoiceUrl)))
        })
        col.note(getString(R.string.c_to_pay_note))
    }
}

/** C07 Your days: each day with its events and the plan inside them; the next one marked. */
class ClientDaysFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        b.bar.setUp(this, getString(R.string.c_your_days))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.clientApi.days() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(days: List<Day>) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        if (days.isEmpty()) { col.emptyArt(R.drawable.ill_calendar, getString(R.string.no_events_yet)); return }
        val now = Instant.now()
        val next = days.flatMap { it.items }.firstOrNull { (TaskUi.instant(it.at) ?: now) >= now }
        days.forEach { d ->
            col.text(ClientUi.day(d.day)?.let(Dates::dayLong) ?: d.day, R.style.TextAppearance_EventFlow_Headline, top = 20, bottom = 8)
            val card = col.padCard()
            d.items.forEachIndexed { i, it ->
                val r = card.row(top = if (i == 0) 0 else 12)
                val isNext = it === next
                r.addView(TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge); fontFeatureSettings = "tnum"
                    setTextColor(ctx.color(R.color.ef_accent)); text = TaskUi.instant(it.at)?.let(Dates::time).orEmpty()
                }, LinearLayout.LayoutParams(ctx.dpInt(92), -2))
                val texts = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    if (isNext) { background = android.graphics.drawable.GradientDrawable().apply { setColor(ctx.color(R.color.ef_accent_tint)); cornerRadius = ctx.dpInt(8).toFloat() }; val p = ctx.dpInt(8); setPadding(p, p / 2, p, p / 2) }
                }
                r.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
                texts.text(it.title, if (it.isEvent) R.style.TextAppearance_EventFlow_Title else R.style.TextAppearance_EventFlow_Body)
                if (isNext) texts.text(getString(R.string.c_next), R.style.TextAppearance_EventFlow_Label, colorRes = R.color.ef_accent)
                if (it.isEvent) r.setOnClickListener { _ -> openEvent(it.eventId) }
            }
        }
    }
}

/** C08 Updates: new photos, payment received, time changed; new ones with a gold dot. */
class ClientUpdatesFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        b.bar.setUp(this, getString(R.string.updates))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.clientApi.updates() }) {
                is ApiResult.Ok -> {
                    show(r.value); b.state.showContent()
                    if (r.value.any { it.unread }) apiCall { c.clientApi.readAll() }
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(list: List<CUpdate>) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        if (list.isEmpty()) { col.emptyArt(R.drawable.ill_bell, getString(R.string.no_updates), getString(R.string.c_updates_line)); return }
        val card = col.listCard()
        list.forEach { u ->
            val icon = when (u.kind) {
                "photos" -> R.drawable.ic_photo_camera
                "payment" -> R.drawable.ic_payments
                "time_changed" -> R.drawable.ic_schedule
                else -> R.drawable.ic_notifications
            }
            val row = card.addRow(icon, u.title, u.line, end = TaskUi.instant(u.createdAt)?.let { Dates.ago(it) }, chevron = false) {
                when (u.kind) {
                    "photos" -> AuthSession.go(findNavController(), R.id.clientPhotos)
                    "payment" -> AuthSession.go(findNavController(), R.id.clientPayments)
                    "time_changed" -> u.refId?.let { openEvent(it) }
                }
            }
            if (u.unread) {
                row.title.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, ClientUi.goldDot(ctx), null)
                row.title.compoundDrawablePadding = ctx.dpInt(8)
            }
        }
    }
}

/** C09 Me: initials in a gold ring, booking and how long the code works, family numbers, language, call, location, sign out. */
class ClientMeFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.authFlowApi.clientMe() }) {
                is ApiResult.Ok -> {
                    val fam = (apiCall { c.clientApi.family() } as? ApiResult.Ok)?.value.orEmpty()
                    val home = (apiCall { c.clientApi.home() } as? ApiResult.Ok)?.value
                    show(r.value, fam, home?.venue); b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(me: `in`.loopax.ramiz.eventflow.feature.auth.ClientMeOut, fam: List<FamilyContact>, venue: Venue?) {
        val ctx = requireContext()
        b.content.removeAllViews()
        b.familyTab(null)
        val col = b.content
        val initials = me.myName.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }
        col.addView(TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_Headline); text = initials; gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(ctx.color(R.color.ef_accent_tint)); setStroke(ctx.dpInt(3), ctx.color(R.color.ef_gold))
            }
        }, LinearLayout.LayoutParams(ctx.dpInt(96), ctx.dpInt(96)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = ctx.dpInt(16) })
        col.text(me.myName, R.style.TextAppearance_EventFlow_Headline, top = 12).gravity = Gravity.CENTER
        col.text(me.title, R.style.TextAppearance_EventFlow_Body_Secondary).gravity = Gravity.CENTER
        val card = col.padCard(top = 16)
        card.pair(getString(R.string.c_booking), me.ref, strong = true, top = 0)
        Dates.parseInstant(me.codeValidUntil)?.let { card.pair(getString(R.string.c_works_till), Dates.date(it)) }
        if (fam.isNotEmpty()) {
            col.sectionTitle(getString(R.string.c_family_numbers))
            val list = col.listCard()
            fam.forEach { f -> list.addRow(R.drawable.ic_person, f.name, listOfNotNull(if (f.isPrimary) getString(R.string.c_main) else null, if (f.isMe) getString(R.string.c_you) else null).joinToString(" · ").ifBlank { null }, chevron = false) }
        }
        col.sectionTitle(getString(R.string.c_settings))
        val list = col.listCard()
        list.addRow(R.drawable.ic_translate, getString(R.string.change_language), if (Language.isHindi()) "हिन्दी" else "English") {
            Language.set(if (Language.isHindi()) Language.ENGLISH else Language.HINDI)
        }
        list.addRow(R.drawable.ic_calendar_month, getString(R.string.c_your_days)) { AuthSession.push(findNavController(), R.id.clientDays) }
        list.addRow(R.drawable.ic_call, getString(R.string.c_call_venue), venue?.phoneLabel, chevron = false) { callVenue(venue) }
        venue?.mapUrl?.let { url -> list.addRow(R.drawable.ic_storefront, getString(R.string.c_location), venue.address) { AdminUi.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
        // EventFlow: help and the legal pages on the product website.
        col.sectionTitle(getString(R.string.more_eventflow))
        val links = col.listCard()
        fun web(url: String) = AdminUi.open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        links.addRow(R.drawable.ic_help, getString(R.string.link_support)) { web(`in`.loopax.ramiz.eventflow.core.Links.SUPPORT) }
        links.addRow(R.drawable.ic_lock, getString(R.string.link_privacy)) { web(`in`.loopax.ramiz.eventflow.core.Links.PRIVACY) }
        links.addRow(R.drawable.ic_delete, getString(R.string.link_delete_account)) { web(`in`.loopax.ramiz.eventflow.core.Links.DELETE_ACCOUNT) }
        col.button(ctx.bilingual(R.string.sign_out), BrandButton.Role.TEXT, R.drawable.ic_logout, top = 20) {
            val c = ctx.container
            val nav = findNavController()
            viewLifecycleOwner.lifecycleScope.launch {
                c.signOut()
                AuthSession.go(nav, R.id.welcome)
            }
        }
    }
}
