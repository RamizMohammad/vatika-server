package `in`.loopax.ramiz.eventflow.feature.admin.events

import android.os.Bundle
import android.text.InputType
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
import `in`.loopax.ramiz.eventflow.ui.widget.EfDialog
import com.google.android.material.textfield.TextInputLayout
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.detail.BookingDetailFragment
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.bar
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.progressRow
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.changeStatus
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.counts
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.eventCard
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.taskCard
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pickDate
import `in`.loopax.ramiz.eventflow.feature.admin.pickTime
import `in`.loopax.ramiz.eventflow.feature.admin.pickerField
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.segmented
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabUi
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** A27 Events tab: Today, This week, Upcoming, Done; event cards with readiness. */
class EventsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.VENUE)
        b.bar.root.isVisible = false
        b.tabBar.root.isVisible = true
        b.tabBar.setUp(this, requireContext().bilingual(R.string.tab_events))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            b.tabBar.setUp(this@EventsFragment, requireContext().bilingual(R.string.tab_events))
            when (val r = apiCall { c.taskApi.events(range) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(events: List<EventCard>) {
        val col = b.content
        col.removeAllViews()
        col.segmented(
            listOf("today" to getString(R.string.today), "week" to getString(R.string.this_week), "upcoming" to getString(R.string.upcoming), "done" to getString(R.string.chip_done)),
            range,
        ) { k -> range = k; load() }
        if (events.isEmpty()) {
            col.emptyArt(R.drawable.ill_tasks, getString(if (range == "today") R.string.no_events_today else R.string.no_events_here), getString(R.string.no_events_line))
            return
        }
        events.forEach { e -> col.eventCard(e) { open(e.id) } }
    }

    private fun open(id: String) = AuthSession.push(findNavController(), R.id.event, bundleOf(EventFragment.ARG_ID to id))

    companion object {
        private var range = "today"
    }
}

/**
 * A28-A31 one event: hero, tabs Overview / Schedule / Team / Tasks. The fixed button follows the tab:
 * Add task, Add to schedule, Add people.
 */
class EventFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var overview: EventOverview? = null
    private var tasks: List<TaskOut> = emptyList()
    private var schedule: List<ScheduleOut> = emptyList()
    private var team: List<TeamRow> = emptyList()
    private lateinit var tabBox: LinearLayout

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.event))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.taskApi.event(id) }) {
                is ApiResult.Ok -> {
                    overview = r.value
                    schedule = r.value.schedule
                    tasks = (apiCall { c.taskApi.tasks(eventId = id) } as? ApiResult.Ok)?.value.orEmpty()
                    team = (apiCall { c.taskApi.team(id) } as? ApiResult.Ok)?.value.orEmpty()
                    show(r.value)
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun refresh() {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            (apiCall { c.taskApi.event(id) } as? ApiResult.Ok)?.value?.let { overview = it; schedule = it.schedule }
            (apiCall { c.taskApi.tasks(eventId = id) } as? ApiResult.Ok)?.value?.let { tasks = it }
            (apiCall { c.taskApi.team(id) } as? ApiResult.Ok)?.value?.let { team = it }
            overview?.let { show(it) }
        }
    }

    private fun show(o: EventOverview) {
        val ctx = requireContext()
        val e = o.event
        b.bar.setUp(this, e.title, e.bookingTitle, R.drawable.ic_more_vert, getString(R.string.more_options)) { menu(e) }
        val col = b.content
        col.removeAllViews()

        val hero = col.listCard()
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageResource(TaskUi.hero(e.eventType)) }
        hero.addView(img, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ctx.dpInt(132)))
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(16); setPadding(p, p * 3 / 4, p, p) }
        hero.addView(head)
        head.text("${e.title} · ${e.bookingTitle}", R.style.TextAppearance_EventFlow_Title)
        head.text(TaskUi.whenLine(ctx, e.startsAt, e.endsAt, e.spaces, e.guests), R.style.TextAppearance_EventFlow_Body_Secondary, top = 2)

        tabBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.segmented(
            listOf("overview" to getString(R.string.tab_overview), "schedule" to getString(R.string.tab_schedule), "team" to getString(R.string.tab_team), "tasks" to getString(R.string.tab_tasks)),
            tab, top = 16,
        ) { k -> tab = k; showTab() }
        col.addView(tabBox)
        showTab()
    }

    private fun showTab() {
        val o = overview ?: return
        tabBox.removeAllViews()
        val manage = TaskUi.canManage
        b.bottom.root.isVisible = manage
        when (tab) {
            "schedule" -> { scheduleTab(); bottom(R.string.add_to_schedule) { addSchedule() } }
            "team" -> { teamTab(o); bottom(R.string.add_people) { addPeople() } }
            "tasks" -> { tasksTab(); bottom(R.string.add_task) { newTask() } }
            else -> { overviewTab(o); bottom(R.string.add_task) { newTask() } }
        }
    }

    private fun bottom(label: Int, onClick: () -> Unit) {
        b.bottom.main.text = requireContext().bilingual(label)
        b.bottom.main.setOnClickListener { onClick() }
    }

    // ------------------------------------------------------------ Overview (A28)

    private fun overviewTab(o: EventOverview) {
        val ctx = requireContext()
        val col = tabBox
        val c = o.event.counts
        val card = col.padCard(top = 12)
        if (c.total == 0) {
            card.text(getString(R.string.no_tasks_yet), R.style.TextAppearance_EventFlow_LabelLarge)
            card.text(getString(R.string.no_tasks_line), R.style.TextAppearance_EventFlow_Body_Secondary, top = 4)
            if (TaskUi.canManage) {
                card.addView(TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge)
                    setTextColor(VenueTheme.current.primary)
                    text = getString(R.string.use_task_list)
                    val p = ctx.dpInt(8); setPadding(0, p, 0, 0)
                    setOnClickListener { useList() }
                })
            }
        } else {
            card.progressRow(
                getString(R.string.ready_pct, c.ready), getString(R.string.n_of_m, c.done, c.total), c.ready,
                color = if (c.stuck > 0) R.color.ef_status_waiting else R.color.ef_status_done, labelStyle = R.style.TextAppearance_EventFlow_Title,
            )
            card.counts(c, all = true, top = 14)
            if (c.late > 0) card.text(getString(R.string.n_late, c.late), R.style.TextAppearance_EventFlow_Label, top = 6, colorRes = R.color.ef_status_stuck)
        }
        card.text(getString(R.string.on_duty_line, o.onDuty, o.vendors), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)

        if (o.needs.isNotEmpty()) {
            col.sectionTitle(getString(R.string.needs_attention))
            o.needs.forEach { t -> col.taskCard(t, onLong = { changeStatus(t) { refresh() } }) { openTask(t.id) } }
        }
        if (o.departments.isNotEmpty()) {
            col.sectionTitle(getString(R.string.departments))
            val list = col.padCard()
            o.departments.forEachIndexed { i, d ->
                val pct = if (d.total == 0) 0 else d.done * 100 / d.total
                list.progressRow(d.name, getString(R.string.n_of_m, d.done, d.total), pct, top = if (i == 0) 0 else 16, color = if (pct == 100) R.color.ef_status_done else null)
            }
        }
        if (o.photos.isNotEmpty()) {
            col.sectionTitle(getString(R.string.latest_photos))
            val scroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
            val strip = LinearLayout(ctx)
            scroll.addView(strip)
            col.addView(scroll)
            o.photos.forEach { p ->
                val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; contentDescription = p.taskTitle; clipToOutline = true; setBackgroundResource(R.drawable.bg_error_card) }
                strip.addView(iv, LinearLayout.LayoutParams(ctx.dpInt(104), ctx.dpInt(104)).apply { marginEnd = ctx.dpInt(8) })
                iv.load(TaskUi.photoUrl(ctx, p.taskId, p.photoId)) { placeholder(R.color.ef_skeleton) }
                iv.setOnClickListener { HisaabUi.showPhoto(ctx, TaskUi.photoUrl(ctx, p.taskId, p.photoId)) }
            }
        }
        val next = o.schedule.firstOrNull { !it.done && (TaskUi.instant(it.at) ?: Instant.MIN) >= Instant.now() }
        if (next != null) {
            col.sectionTitle(getString(R.string.next_in_schedule))
            col.listCard().addRow(R.drawable.ic_schedule, next.title, TaskUi.due(next.at)) { tab = "schedule"; show(o) }
        }
    }

    // ------------------------------------------------------------ Schedule (A29)

    private fun scheduleTab() {
        val ctx = requireContext()
        val col = tabBox
        if (schedule.isEmpty()) {
            col.emptyArt(R.drawable.ill_calendar, getString(R.string.no_schedule), getString(R.string.no_schedule_line))
            return
        }
        val now = Instant.now()
        val current = schedule.lastOrNull { (TaskUi.instant(it.at) ?: now) <= now && !it.done }?.id
        val list = col.padCard(top = 12)
        schedule.forEachIndexed { i, s ->
            val at = TaskUi.instant(s.at)
            val past = s.done || (at != null && at < now && s.id != current)
            val r = list.row(top = if (i == 0) 0 else 14)
            r.alpha = if (past && s.id != current) 0.55f else 1f
            r.addView(TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge)
                text = at?.let(Dates::time).orEmpty()
                fontFeatureSettings = "tnum"
            }, LinearLayout.LayoutParams(ctx.dpInt(84), LinearLayout.LayoutParams.WRAP_CONTENT))
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = ctx.dpInt(10); setPadding(p, p / 2, p, p / 2)
                if (s.id == current) background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(ctx.color(R.color.ef_primary_tint)); cornerRadius = ctx.dpInt(8).toFloat()
                    setStroke(0, 0)
                }
            }
            r.addView(box, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val title = (if (s.done) "✓ " else "") + s.title
            box.text(title, R.style.TextAppearance_EventFlow_Label)
            val line = listOfNotNull(if (s.id == current) getString(R.string.now) else null, s.notes, at?.let { a ->
                val d = Dates.local(a).toLocalDate()
                if (d != TaskUi.instant(overview?.event?.startsAt)?.let { Dates.local(it).toLocalDate() }) Dates.dayShort(d) else null
            }).joinToString(" · ")
            if (line.isNotBlank()) box.text(line, R.style.TextAppearance_EventFlow_Label_Secondary, colorRes = if (s.id == current) R.color.ef_primary else null)
            if (TaskUi.canManage) r.setOnClickListener { scheduleMenu(s) }
        }
    }

    private fun scheduleMenu(s: ScheduleOut) {
        val ctx = requireContext()
        val opts = listOf(getString(if (s.done) R.string.mark_not_done else R.string.mark_done), getString(R.string.edit), getString(R.string.remove))
        EfDialog(ctx).setTitle(s.title).setItems(opts.toTypedArray()) { _, which ->
            when (which) {
                0 -> schedCall { ctx.container.taskApi.editSchedule(id, s.id, SchedulePatch(done = !s.done)) }
                1 -> addSchedule(s)
                2 -> schedCall { ctx.container.taskApi.deleteSchedule(id, s.id) }
            }
        }.show()
    }

    private fun schedCall(block: suspend () -> List<ScheduleOut>) {
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { block() }) {
                is ApiResult.Ok -> { schedule = r.value; overview = overview?.copy(schedule = r.value); showTab() }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    private fun addSchedule(item: ScheduleOut? = null) {
        val ctx = requireContext()
        val start = TaskUi.instant(item?.at ?: overview?.event?.startsAt)?.let(Dates::local)
        var date: LocalDate = start?.toLocalDate() ?: Dates.today()
        var time: LocalTime = start?.toLocalTime()?.withSecond(0)?.withNano(0) ?: LocalTime.of(18, 0)
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val title = box.input(getString(R.string.field_what_happens), item?.title, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        lateinit var dateField: TextInputLayout
        lateinit var timeField: TextInputLayout
        dateField = box.pickerField(getString(R.string.event_date), Dates.dayShort(date), R.drawable.ic_calendar_month) { pickDate(date) { d -> date = d; dateField.value = Dates.dayShort(d) } }
        timeField = box.pickerField(getString(R.string.field_time), Dates.time(time), R.drawable.ic_schedule) { pickTime(time) { t -> time = t; timeField.value = Dates.time(t) } }
        val notes = box.input(getString(R.string.field_notes_optional), item?.notes, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val dialog = EfDialog(ctx).setTitle(if (item == null) R.string.add_to_schedule else R.string.edit).setView(box)
            .setNegativeButton(R.string.action_cancel, null).setPositiveButton(if (item == null) R.string.add else R.string.save_changes, null).show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (title.value.length < 2) { title.error = getString(R.string.err_description); return@setOnClickListener }
            dialog.dismiss()
            val at = ZonedDateTime.of(date, time, Dates.zone).toInstant().toString()
            val api = ctx.container.taskApi
            schedCall {
                if (item == null) api.addSchedule(id, ScheduleIn(at, title.value, notes.value.ifBlank { null }))
                else api.editSchedule(id, item.id, SchedulePatch(at = at, title = title.value, notes = notes.value))
            }
        }
    }

    // ------------------------------------------------------------ Team (A30)

    private fun teamTab(o: EventOverview) {
        val ctx = requireContext()
        val col = tabBox
        col.text(getString(R.string.on_duty_line, team.size, team.count { it.isVendor }), R.style.TextAppearance_EventFlow_LabelLarge, top = 12)
        if (team.isEmpty()) {
            col.emptyArt(R.drawable.ill_people, getString(R.string.no_team), getString(R.string.no_team_line))
            return
        }
        team.groupBy { it.department ?: getString(R.string.general) }.toSortedMap().forEach { (dept, rows) ->
            col.text(dept, R.style.TextAppearance_EventFlow_Label_Secondary, top = 16, bottom = 6)
            val list = col.listCard()
            rows.forEach { p ->
                val role = listOfNotNull(p.jobTitle, if (p.isVendor) (p.vendorName ?: getString(R.string.outside_vendor)) else null).joinToString(" · ").ifBlank { null }
                list.addRow(
                    R.drawable.ic_person, p.name, role,
                    end = if (p.tasksTotal > 0) getString(R.string.tasks_n_of_m, p.tasksDone, p.tasksTotal) else null,
                    endLine = if (p.stuck) getString(R.string.has_stuck_task) else null,
                    endColor = if (p.stuck) R.color.ef_status_stuck else null,
                    chevron = false,
                    action = getString(R.string.call), onAction = { AdminUi.call(ctx, p.phone) },
                    photo = if (p.hasPhoto) TaskUi.personUrl(ctx, p.workerId) else null,
                ) { personMenu(p) }
            }
        }
    }

    private fun personMenu(p: TeamRow) {
        val ctx = requireContext()
        val opts = buildList {
            add(getString(R.string.see_tasks) to 0)
            if (TaskUi.canManage) add(getString(R.string.give_task) to 1)
            if (TaskUi.canManage && p.onCrew) add(getString(R.string.remove_from_event) to 2)
        }
        EfDialog(ctx).setTitle(p.name).setItems(opts.map { it.first }.toTypedArray()) { _, which ->
            when (opts[which].second) {
                0 -> AuthSession.push(findNavController(), R.id.taskList, TasksFragment.forWorker(p.workerId, p.name))
                1 -> AuthSession.push(findNavController(), R.id.taskEdit, TaskEditFragment.newArgs(eventId = id, workerId = p.workerId))
                2 -> viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { ctx.container.taskApi.removeCrew(id, p.workerId) }) {
                        is ApiResult.Ok -> { team = r.value; showTab() }
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }
        }.show()
    }

    private fun addPeople() {
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val all = (apiCall { ctx.container.adminApi.workers() } as? ApiResult.Ok)?.value.orEmpty()
                .filter { it.status != "disabled" && team.none { t -> t.workerId == it.id } }
            if (all.isEmpty()) { b.root.showError(getString(R.string.no_one_to_add)); return@launch }
            val picked = BooleanArray(all.size)
            EfDialog(ctx).setTitle(R.string.add_people)
                .setMultiChoiceItems(all.map { w -> listOfNotNull(w.name, w.departmentName).joinToString(" · ") }.toTypedArray(), picked) { _, i, on -> picked[i] = on }
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.add) { _, _ ->
                    val ids = all.filterIndexed { i, _ -> picked[i] }.map { it.id }
                    if (ids.isEmpty()) return@setPositiveButton
                    viewLifecycleOwner.lifecycleScope.launch {
                        when (val r = apiCall { ctx.container.taskApi.addCrew(id, CrewIn(ids)) }) {
                            is ApiResult.Ok -> { team = r.value; showTab(); showSaved() }
                            is ApiResult.Err -> b.root.showError(r.error)
                        }
                    }
                }.show()
        }
    }

    // ------------------------------------------------------------ Tasks board (A31)

    private fun tasksTab() {
        val col = tabBox
        if (tasks.isEmpty()) {
            col.emptyArt(R.drawable.ill_tasks, getString(R.string.no_tasks_yet), getString(R.string.no_tasks_line))
            if (TaskUi.canManage) col.addView(TextView(requireContext()).apply {
                setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge)
                setTextColor(VenueTheme.current.primary)
                gravity = android.view.Gravity.CENTER
                text = getString(R.string.use_task_list)
                val p = context.dpInt(12); setPadding(p, p, p, p)
                setOnClickListener { useList() }
            })
            return
        }
        val byStatus = tasks.groupBy { it.shownStatus }
        // One scrolling line of filters (six of them never fit on a phone without wrapping).
        val scroll = HorizontalScrollView(requireContext()).apply { isHorizontalScrollBarEnabled = false }
        col.addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = requireContext().dpInt(16) })
        val chips = com.google.android.material.chip.ChipGroup(requireContext()).apply { isSingleSelection = true; isSelectionRequired = true; isSingleLine = true }
        scroll.addView(chips)
        chips.chip(getString(R.string.count_of, getString(R.string.chip_all), tasks.size), "all", checked = filter == "all")
        TaskUi.STATUSES.forEach { s -> chips.chip(getString(R.string.count_of, getString(TaskUi.statusLabel(s)), byStatus[s]?.size ?: 0), s, checked = filter == s) }
        val box = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(box)
        fun rows() {
            box.removeAllViews()
            val shown = if (filter == "all") tasks else byStatus[filter].orEmpty()
            if (shown.isEmpty()) { box.text(getString(R.string.no_tasks_here), R.style.TextAppearance_EventFlow_Body_Secondary, top = 12); return }
            shown.forEach { t -> box.taskCard(t, onLong = { changeStatus(t) { refresh() } }) { openTask(t.id) } }
            if (TaskUi.canManage) box.text(getString(R.string.long_press_hint), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12).gravity = android.view.Gravity.CENTER
        }
        chips.onChecked { filter = chips.checkedKey ?: "all"; rows() }
        rows()
    }

    // ------------------------------------------------------------ actions

    private fun openTask(taskId: String) = AuthSession.push(findNavController(), R.id.task, bundleOf(TaskFragment.ARG_ID to taskId))

    private fun newTask() = AuthSession.push(findNavController(), R.id.taskEdit, TaskEditFragment.newArgs(eventId = id))

    private fun useList() = AuthSession.push(findNavController(), R.id.taskLists, bundleOf(TaskListsFragment.ARG_EVENT to id))

    private fun menu(e: EventCard) {
        val ctx = requireContext()
        val opts = buildList {
            add(getString(R.string.task_order) to 0)
            if (TaskUi.canManage) add(getString(R.string.use_task_list) to 1)
            add(getString(R.string.open_booking) to 2)
        }
        EfDialog(ctx).setItems(opts.map { it.first }.toTypedArray()) { _, which ->
            when (opts[which].second) {
                0 -> AuthSession.push(findNavController(), R.id.taskOrder, bundleOf(TaskOrderFragment.ARG_EVENT to id))
                1 -> useList()
                2 -> AuthSession.push(findNavController(), R.id.bookingDetail, bundleOf(BookingDetailFragment.ARG_ID to e.bookingId))
            }
        }.show()
    }

    companion object {
        const val ARG_ID = "id"
        private var tab = "overview"
        private var filter = "all"
    }
}
