package `in`.loopax.ramiz.eventflow.feature.admin.updates

import android.net.Uri
import android.os.Bundle
import android.text.InputType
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
import com.google.android.material.textfield.TextInputLayout
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.ImageBytes
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.choiceCards
import `in`.loopax.ramiz.eventflow.feature.admin.Choice
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskFragment
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi
import `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabUi
import `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabUi.methodPicker
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.note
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
import `in`.loopax.ramiz.eventflow.ui.widget.BarChartView
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A10 Updates: Today and Earlier, a dot on new ones, 'Mark all as read'; tapping opens the booking, task or enquiry. */
class NotificationsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.updates))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.updatesApi.updates() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(o: UpdatesOut) {
        val ctx = requireContext()
        AdminSession.unread = o.unread
        b.bar.setUp(this, getString(R.string.updates), null, if (o.unread > 0) R.drawable.ic_check else 0, getString(R.string.mark_all_read)) {
            viewLifecycleOwner.lifecycleScope.launch {
                (apiCall { ctx.container.updatesApi.readAll() } as? ApiResult.Ok)?.value?.let { show(it) }
            }
        }
        val col = b.content
        col.removeAllViews()
        if (o.items.isEmpty()) { col.emptyArt(R.drawable.ill_bell, getString(R.string.no_updates), getString(R.string.no_updates_line)); return }
        val today = Dates.today()
        o.items.groupBy { TaskUi.instant(it.createdAt)?.let { i -> Dates.local(i).toLocalDate() == today } == true }
            .toSortedMap(compareByDescending { it })
            .forEach { (isToday, rows) ->
                col.sectionTitle(getString(if (isToday) R.string.today else R.string.earlier))
                val list = col.listCard()
                rows.forEach { u ->
                    val (icon, tone) = when (u.kind) {
                        "payment" -> R.drawable.ic_payments to R.color.ef_money_received
                        "enquiry" -> R.drawable.ic_campaign to null
                        "task_stuck" -> R.drawable.ic_warning to R.color.ef_status_stuck
                        "hold_ending" -> R.drawable.ic_schedule to R.color.ef_status_waiting
                        "dg_problem" -> R.drawable.ic_engineering to R.color.ef_status_stuck
                        else -> R.drawable.ic_notifications to null
                    }
                    val row = list.addRow(icon, u.title, u.line, end = TaskUi.instant(u.createdAt)?.let { Dates.ago(it) }, tone = tone, chevron = false) { open(u) }
                    if (u.unread) {
                        val dot = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(ctx.color(R.color.ef_primary)); setSize(ctx.dpInt(8), ctx.dpInt(8)) }
                        row.title.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, dot, null)
                        row.title.compoundDrawablePadding = ctx.dpInt(8)
                    }
                }
            }
    }

    private fun open(u: UpdateRow) {
        val c = requireContext().container
        if (u.unread) viewLifecycleOwner.lifecycleScope.launch { apiCall { c.updatesApi.read(u.id) } }
        val nav = findNavController()
        when {
            u.refType == "task" && u.refId != null -> AuthSession.push(nav, R.id.task, bundleOf(TaskFragment.ARG_ID to u.refId))
            u.refType == "enquiry" -> AuthSession.push(nav, R.id.enquiries)
            u.refType == "dg" -> AuthSession.push(nav, R.id.dgLog)
            u.bookingId != null -> AuthSession.push(nav, R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to u.bookingId))
        }
    }
}

private fun dec(v: String?): String = v?.let { Money.parse(it).stripTrailingZeros().toPlainString() } ?: "0"

/** A58 DG and diesel: last test, hours and diesel this month, next test due, diesel per event, the log. */
class DgLogFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.dg_title))
        b.bottom.root.isVisible = true
        b.bottom.main.text = requireContext().bilingual(R.string.add_entry)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.dgEntry) }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.updatesApi.dg() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(d: DgOut) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        val figs = col.padCard().row(top = 0)
        fun fig(label: String, value: String, color: Int) {
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            figs.addView(box, LinearLayout.LayoutParams(0, -2, 1f))
            box.text(label, R.style.TextAppearance_EventFlow_Label_Secondary)
            box.text(value, R.style.TextAppearance_EventFlow_LabelLarge, colorRes = color).fontFeatureSettings = "tnum"
        }
        fig(getString(R.string.dg_last_test), d.lastTest?.let { Dates.parseDate(it)?.let { x -> Dates.dayShort(x) } + " · " + getString(if (d.lastTestOk == false) R.string.dg_problem else R.string.dg_ok) } ?: "—",
            if (d.lastTestOk == false) R.color.ef_status_stuck else R.color.ef_status_done)
        fig(getString(R.string.dg_hours_month), dec(d.hoursMonth), R.color.ef_ink)
        fig(getString(R.string.dg_diesel_month), "${dec(d.litresMonth)} L · ${Money.inr(d.dieselAmountMonth)}", R.color.ef_ink)
        val due = Dates.parseDate(d.nextTestDue)
        if (due != null) col.note(getString(if (due <= Dates.today()) R.string.dg_test_due_now else R.string.dg_test_due, Dates.dayShort(due)), warn = due <= Dates.today())
        if (d.openProblems > 0) col.note(getString(R.string.dg_open_problems, d.openProblems), warn = true)
        if (d.perEvent.size >= 2) {
            col.sectionTitle(getString(R.string.dg_per_event))
            val chart = BarChartView(ctx)
            chart.items = d.perEvent.map { BarChartView.Item(it.label, Money.parse(it.litres)) }
            col.padCard().addView(chart)
        }
        col.sectionTitle(getString(R.string.dg_log))
        if (d.log.isEmpty()) { col.emptyArt(R.drawable.ill_ledger, getString(R.string.dg_empty)); return }
        val list = col.listCard()
        d.log.forEach { e ->
            val problem = e.kind == "problem" || e.result == "problem"
            val (icon, title) = when (e.kind) {
                "test" -> R.drawable.ic_schedule to listOfNotNull(getString(R.string.dg_test_run), e.hours?.let { getString(R.string.dg_hours_n, dec(it)) }, getString(if (problem) R.string.dg_problem else R.string.dg_ok)).joinToString(" · ")
                "event" -> R.drawable.ic_celebration to listOfNotNull(getString(R.string.dg_event_run), e.bookingTitle, e.hours?.let { getString(R.string.dg_hours_n, dec(it)) }, e.litres?.let { "${dec(it)} L" }).joinToString(" · ")
                "diesel" -> R.drawable.ic_receipt_long to "${getString(R.string.dg_diesel_bought)} · ${dec(e.litres)} L · ${Money.inr(e.amount)}"
                else -> R.drawable.ic_warning to "${getString(R.string.dg_problem)} · ${e.note.orEmpty()}"
            }
            list.addRow(
                icon, title, listOfNotNull(Dates.parseDate(e.entryDate)?.let(Dates::dayShort), e.byName).joinToString(" · "),
                end = if (problem) getString(if (e.resolved) R.string.dg_fixed else R.string.task_stuck) else null,
                endColor = if (problem && !e.resolved) R.color.ef_status_stuck else R.color.ef_status_done,
                tone = if (problem && !e.resolved) R.color.ef_status_stuck else null,
                photo = if (e.hasPhoto) AdminUi.apiUrl(ctx, "admin/dg/${e.id}/photo") else null,
                chevron = false,
            ) { rowMenu(e, problem) }
        }
    }

    private fun rowMenu(e: DgRow, problem: Boolean) {
        val ctx = requireContext()
        val opts = buildList {
            if (e.hasPhoto) add(getString(R.string.view_photo) to 0)
            if (problem && !e.resolved) add(getString(R.string.dg_mark_fixed) to 1)
        }
        if (opts.isEmpty()) return
        MaterialAlertDialogBuilder(ctx).setItems(opts.map { it.first }.toTypedArray()) { _, which ->
            when (opts[which].second) {
                0 -> HisaabUi.showPhoto(ctx, AdminUi.apiUrl(ctx, "admin/dg/${e.id}/photo"))
                1 -> viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { ctx.container.updatesApi.resolve(e.id) }) {
                        is ApiResult.Ok -> load()
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }
        }.show()
    }
}

/** A59 Add DG entry: Test run, Event run, Diesel bought (also goes into Hisaab), Problem. */
class DgEntryFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var kind = "test"
    private var photo: Uri? = null
    private var preview: ImageView? = null
    private var date: LocalDate = Dates.today()
    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { photo = uri; preview?.apply { isVisible = true; setImageURI(uri) } }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.dg_add))
        b.state.showContent()
        show()
    }

    private fun show() {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        col.choiceCards(listOf(
            Choice("test", R.string.dg_test_run, icon = R.drawable.ic_schedule),
            Choice("event", R.string.dg_event_run, icon = R.drawable.ic_celebration),
            Choice("diesel", R.string.dg_diesel_bought, icon = R.drawable.ic_receipt_long),
            Choice("problem", R.string.dg_problem, icon = R.drawable.ic_warning),
        ), kind) { k -> if (k != kind) { kind = k; show() } }
        lateinit var dateField: TextInputLayout
        dateField = col.pickerField(getString(R.string.field_bill_date), Dates.dayShort(date), R.drawable.ic_calendar_month, top = 16) {
            pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d) }
        }
        val num = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        var start: TextInputLayout? = null
        var end: TextInputLayout? = null
        var hours: TextInputLayout? = null
        var litres: TextInputLayout? = null
        var amount: TextInputLayout? = null
        var result: () -> String? = { null }
        var event: () -> String? = { null }
        var method: (() -> String)? = null
        var tell = false
        when (kind) {
            "test" -> {
                val r = col.row(top = 0)
                val a = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                val z = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                r.addView(a, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = ctx.dpInt(8) })
                r.addView(z, LinearLayout.LayoutParams(0, -2, 1f))
                start = a.input(getString(R.string.dg_meter_start), null, num)
                end = z.input(getString(R.string.dg_meter_end), null, num)
                col.text(getString(R.string.dg_result), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
                val g = col.chipGroup(single = true)
                g.chip(getString(R.string.dg_ok), "ok", checked = true)
                g.chip(getString(R.string.dg_problem), "problem")
                result = { g.checkedKey ?: "ok" }
            }
            "event" -> {
                col.text(getString(R.string.event), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
                val g = col.chipGroup(single = true, required = false)
                viewLifecycleOwner.lifecycleScope.launch {
                    val today = (apiCall { ctx.container.taskApi.events("week") } as? ApiResult.Ok)?.value.orEmpty()
                    val done = (apiCall { ctx.container.taskApi.events("done") } as? ApiResult.Ok)?.value.orEmpty().take(10)
                    (today + done).distinctBy { it.id }.forEach { e -> g.chip("${e.title} · ${e.bookingTitle} · ${TaskUi.due(e.startsAt)}", e.id) }
                }
                event = { g.checkedKey }
                hours = col.input(getString(R.string.dg_hours), null, num)
                litres = col.input(getString(R.string.dg_litres_used), null, num)
            }
            "diesel" -> {
                litres = col.input(getString(R.string.dg_litres), null, num)
                amount = col.input("₹", null, num)
                val (m, _) = col.methodPicker()
                method = m
                col.note(getString(R.string.dg_goes_to_hisaab))
            }
            else -> {
                col.switchRow(getString(R.string.dg_tell_owner), tell, top = 16) { tell = it }
            }
        }
        val note = col.input(getString(if (kind == "problem") R.string.dg_what_happened else R.string.field_notes_optional), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 2)
        col.button(getString(if (kind == "diesel") R.string.add_bill_photo else R.string.add_photo), BrandButton.Role.OUTLINE, R.drawable.ic_add_a_photo, top = 12) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
        preview = ImageView(ctx).apply { isVisible = photo != null; adjustViewBounds = true; maxHeight = ctx.dpInt(160); photo?.let { setImageURI(it) } }
        col.addView(preview)
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = true
        b.bottom.main.text = ctx.bilingual(R.string.save)
        b.bottom.main.setOnClickListener {
            fun n(t: TextInputLayout?) = t?.value?.let { moneyInput(it) }?.ifBlank { null }
            val body = DgIn(
                kind = kind, entryDate = date.toString(), meterStart = n(start), meterEnd = n(end), hours = n(hours), litres = n(litres),
                amount = n(amount), method = method?.invoke() ?: "cash", result = result(), eventId = event(), note = note.value.ifBlank { null }, tellOwner = tell,
            )
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val api = ctx.container.updatesApi
                val r = apiCall { api.addDg(body) }
                val uri = photo
                if (r is ApiResult.Ok && uri != null) apiCall { api.dgPhoto(r.value.id, ImageBytes.part(ImageBytes.fromUri(ctx, uri))) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> { showSaved(); findNavController().navigateUp() }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
    }
}
