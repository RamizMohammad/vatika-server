package `in`.loopax.ramiz.eventflow.feature.admin.events

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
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
import `in`.loopax.ramiz.eventflow.feature.admin.DepartmentOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.bar
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.face
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.stepper
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import java.time.LocalDate

/** A35 Ready-made task lists: Wedding (14 tasks), Reception, ...; Use (on an event) and Edit. */
class TaskListsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val eventId: String? get() = arguments?.getString(ARG_EVENT)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.task_lists), if (eventId != null) getString(R.string.pick_list_for_event) else null)
        b.bottom.root.isVisible = TaskUi.canManage
        b.bottom.main.text = requireContext().bilingual(R.string.new_list)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.taskListEdit) }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.taskApi.taskLists() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(lists: List<TaskListOut>) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        if (lists.isEmpty()) { col.emptyArt(R.drawable.ill_tasks, getString(R.string.no_lists), getString(R.string.no_lists_line)); return }
        lists.forEachIndexed { i, l ->
            val card = col.listCard(top = if (i == 0) 0 else 12)
            val r = card.row()
            val p = ctx.dpInt(12)
            r.setPadding(p, p, p, p)
            val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageResource(TaskUi.hero(l.eventType ?: "other")); clipToOutline = true; setBackgroundResource(R.drawable.bg_icon_circle) }
            r.addView(img, LinearLayout.LayoutParams(ctx.dpInt(64), ctx.dpInt(64)).apply { marginEnd = ctx.dpInt(12) })
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            r.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            texts.text(l.name, R.style.TextAppearance_EventFlow_LabelLarge)
            texts.text(getString(R.string.n_tasks, l.items.size), R.style.TextAppearance_EventFlow_Label_Secondary)
            if (TaskUi.canManage) {
                val btns = texts.row(top = 6)
                btns.button(getString(R.string.use), BrandButton.Role.OUTLINE) { use(l) }
                btns.button(getString(R.string.edit), BrandButton.Role.TEXT) { AuthSession.push(findNavController(), R.id.taskListEdit, bundleOf(TaskListEditFragment.ARG_ID to l.id)) }
            }
        }
    }

    private fun use(l: TaskListOut) {
        val ev = eventId
        if (ev != null) { apply(ev, l); return }
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val events = (apiCall { ctx.container.taskApi.events("upcoming") } as? ApiResult.Ok)?.value.orEmpty()
            if (events.isEmpty()) { b.root.showError(getString(R.string.no_events_here)); return@launch }
            val labels = events.map { e -> "${e.title} · ${e.bookingTitle} · ${TaskUi.due(e.startsAt)}" }
            MaterialAlertDialogBuilder(ctx).setTitle(R.string.which_event).setItems(labels.toTypedArray()) { _, which -> apply(events[which].id, l) }.show()
        }
    }

    private fun apply(eventId: String, l: TaskListOut) {
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { ctx.container.taskApi.applyList(eventId, ApplyListIn(l.id)) }) {
                is ApiResult.Ok -> {
                    showSaved(getString(R.string.list_used, l.name))
                    if (this@TaskListsFragment.eventId != null) findNavController().navigateUp()
                    else AuthSession.push(findNavController(), R.id.event, bundleOf(EventFragment.ARG_ID to eventId))
                }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    companion object {
        const val ARG_EVENT = "event_id"
    }
}

/** Edit a ready-made list: name, event type, the tasks (what, department, when against the start, after which). */
class TaskListEditFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String? get() = arguments?.getString(ARG_ID)
    private var items: MutableList<ListItem> = mutableListOf()
    private var name = ""
    private var eventType: String? = null
    private var departments: List<DepartmentOut> = emptyList()
    private var loaded = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(if (id == null) R.string.new_list else R.string.edit_list))
        if (loaded) { show(); b.state.showContent() } else load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            departments = (apiCall { c.adminApi.departments() } as? ApiResult.Ok)?.value.orEmpty().filter { it.isActive }
            val listId = id
            if (listId != null) {
                when (val r = apiCall { c.taskApi.taskList(listId) }) {
                    is ApiResult.Ok -> { name = r.value.name; eventType = r.value.eventType; items = r.value.items.toMutableList() }
                    is ApiResult.Err -> { b.state.showError(r.error) { load() }; return@launch }
                }
            }
            loaded = true
            show()
            b.state.showContent()
        }
    }

    private fun offsetLine(m: Int): String = when {
        m == 0 -> getString(R.string.at_start)
        m < 0 -> getString(R.string.before_start, hm(-m))
        else -> getString(R.string.after_start, hm(m))
    }

    private fun hm(m: Int): String = if (m % 60 == 0) getString(R.string.n_hours, m / 60) else getString(R.string.n_minutes, m)

    private fun show() {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        val nameField = col.input(getString(R.string.field_list_name), name, top = 0)
        nameField.editText?.setOnFocusChangeListener { _, _ -> name = nameField.value }
        col.text(getString(R.string.event_type), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val types = col.chipGroup(single = true, required = false)
        listOf("wedding", "reception", "mehendi", "haldi", "sangeet", "engagement", "birthday", "corporate", "other").forEach { t ->
            types.chip(getString(`in`.loopax.ramiz.eventflow.feature.admin.AdminUi.eventType(t)), t, checked = t == eventType)
        }
        types.onChecked { eventType = types.checkedKey }

        col.text(getString(R.string.n_tasks, items.size), R.style.TextAppearance_EventFlow_Title, top = 20, bottom = 8)
        if (items.isNotEmpty()) {
            val list = col.listCard()
            items.forEachIndexed { i, x0 ->
                val line = listOfNotNull(x0.department, offsetLine(x0.offsetMinutes), x0.after?.let { a -> items.getOrNull(a)?.let { x -> getString(R.string.after_task, x.title) } }).joinToString(" · ")
                list.addRow(R.drawable.ic_task_alt, "${i + 1}. ${x0.title}", line, end = if (x0.photoRequired) "📷" else null) { name = nameField.value; editItem(i) }
            }
        }
        col.button(getString(R.string.add_task), BrandButton.Role.OUTLINE, R.drawable.ic_add, top = 12) { name = nameField.value; editItem(null) }
        if (id != null) col.dangerButton(getString(R.string.delete_list)) { deleteList() }
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = true
        b.bottom.main.text = ctx.bilingual(R.string.save_changes)
        b.bottom.main.setOnClickListener {
            name = nameField.value
            if (name.length < 2) { nameField.error = getString(R.string.err_name_short); return@setOnClickListener }
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val api = ctx.container.taskApi
                val body = TaskListIn(name, eventType, items)
                val listId = id
                val r = apiCall { if (listId == null) api.addTaskList(body) else api.editTaskList(listId, body) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> { showSaved(); findNavController().navigateUp() }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
    }

    private fun editItem(index: Int?) {
        val ctx = requireContext()
        val cur = index?.let { i -> items[i] }
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val title = box.input(getString(R.string.field_task_what), cur?.title, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        box.text(getString(R.string.department), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
        val dept = box.chipGroup(single = true, required = false)
        departments.forEach { d -> dept.chip(d.name, d.name, checked = d.name == cur?.department) }
        var minutes = cur?.offsetMinutes ?: -120
        val when_ = box.stepper(getString(R.string.when_label), getString(R.string.when_line), minutes / 30, -48, 24, top = 12) { v -> offsetLine(v * 30) }
        box.text(getString(R.string.field_must_first), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
        val after = box.chipGroup(single = true, required = false)
        items.forEachIndexed { i, x -> if (index == null || i < index) after.chip(x.title, i.toString(), checked = cur?.after == i) }
        var photo = cur?.photoRequired ?: false
        var family = cur?.familyVisible ?: false
        box.switchRow(getString(R.string.photo_needed), photo, top = 12) { v -> photo = v }
        box.switchRow(getString(R.string.family_can_see), family) { v -> family = v }
        val scroll = androidx.core.widget.NestedScrollView(ctx).apply { addView(box) }
        val dialog = MaterialAlertDialogBuilder(ctx).setTitle(if (cur == null) R.string.add_task else R.string.edit_task).setView(scroll)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(if (cur == null) R.string.add else R.string.save_changes, null)
            .apply { if (index != null) setNeutralButton(R.string.remove) { _, _ -> removeItem(index) } }
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (title.value.length < 2) { title.error = getString(R.string.err_task_title); return@setOnClickListener }
            minutes = when_() * 30
            val item = ListItem(title.value, dept.checkedKey, minutes, photo, family, after.checkedKey?.toInt())
            if (index == null) items.add(item) else items[index] = item
            dialog.dismiss()
            show()
        }
    }

    /** Removing a task shifts the 'after' numbers of the tasks below it. */
    private fun removeItem(index: Int) {
        items.removeAt(index)
        items = items.map { x ->
            when {
                x.after == null -> x
                x.after == index -> x.copy(after = null)
                x.after > index -> x.copy(after = x.after - 1)
                else -> x
            }
        }.toMutableList()
        show()
    }

    private fun deleteList() {
        val ctx = requireContext()
        val listId = id ?: return
        MaterialAlertDialogBuilder(ctx).setTitle(R.string.delete_list_q).setMessage(name)
            .setNegativeButton(R.string.action_keep, null)
            .setPositiveButton(R.string.delete_list) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { ctx.container.taskApi.deleteTaskList(listId) }) {
                        is ApiResult.Ok -> findNavController().navigateUp()
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }.show()
    }

    companion object {
        const val ARG_ID = "id"
    }
}

/** A52 Who is busy: day switcher, On duty · Free, chips All / Free / Overloaded, load bars; tap to give a task. */
class BusyFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.who_is_busy))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.taskApi.busy(day.toString()) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(o: BusyOut) {
        val ctx = requireContext()
        b.bar.setUp(this, getString(if (day == Dates.today()) R.string.who_is_busy_today else R.string.who_is_busy))
        val col = b.content
        col.removeAllViews()
        val sw = col.row(top = 0)
        sw.button("‹", BrandButton.Role.TEXT) { day = day.minusDays(1); load() }
        sw.addView(TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge)
            gravity = android.view.Gravity.CENTER
            text = (if (day == Dates.today()) getString(R.string.today) + ", " else "") + Dates.dayShort(day)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f))
        sw.button("›", BrandButton.Role.TEXT) { day = day.plusDays(1); load() }
        col.text(getString(R.string.busy_summary, o.onDuty, o.free), R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
        val chips = col.chipGroup(single = true)
        listOf("all" to R.string.chip_all, "free" to R.string.free_now, "over" to R.string.overloaded).forEach { (k, l) -> chips.chip(getString(l), k, checked = k == filter) }
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(box)
        fun rows() {
            box.removeAllViews()
            val shown = o.rows.filter { r -> filter == "all" || (filter == "free" && r.open == 0) || (filter == "over" && r.load in setOf("heavy", "over")) }
            if (shown.isEmpty()) { box.emptyArt(R.drawable.ill_people, getString(if (o.rows.isEmpty()) R.string.no_people else R.string.no_one_here)); return }
            val card = box.padCard(top = 8)
            shown.forEachIndexed { i, r ->
                val line = card.row(top = if (i == 0) 0 else 14)
                line.face(if (r.hasPhoto) TaskUi.personUrl(ctx, r.workerId) else null, 40)
                val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpInt(12), 0, 0, 0) }
                line.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val top = texts.row()
                top.addView(TextView(ctx).apply { setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge); text = r.name }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                top.addView(TextView(ctx).apply {
                    setTextAppearance(R.style.TextAppearance_EventFlow_Label_Secondary)
                    text = if (r.open == 0) getString(R.string.free) else getString(R.string.n_tasks, r.open)
                    fontFeatureSettings = "tnum"
                })
                r.department?.let { texts.text(it, R.style.TextAppearance_EventFlow_Label_Secondary) }
                val (pct, color) = when (r.load) {
                    "free" -> 0 to R.color.ef_status_done
                    "light" -> 25 to R.color.ef_status_done
                    "normal" -> 55 to R.color.ef_status_doing
                    "heavy" -> 80 to R.color.ef_gold
                    else -> 100 to R.color.ef_status_stuck
                }
                texts.bar(pct, top = 4, color = color)
                line.setOnClickListener { person(r) }
            }
        }
        chips.onChecked { filter = chips.checkedKey ?: "all"; rows() }
        rows()
    }

    private fun person(r: BusyRow) {
        val opts = buildList {
            if (TaskUi.canManage) add(getString(R.string.give_task) to 0)
            add(getString(R.string.see_tasks) to 1)
        }
        MaterialAlertDialogBuilder(requireContext()).setTitle(r.name).setItems(opts.map { it.first }.toTypedArray()) { _, which ->
            when (opts[which].second) {
                0 -> AuthSession.push(findNavController(), R.id.taskEdit, TaskEditFragment.newArgs(workerId = r.workerId))
                1 -> AuthSession.push(findNavController(), R.id.taskList, TasksFragment.forWorker(r.workerId, r.name))
            }
        }.show()
    }

    companion object {
        private var day: LocalDate = Dates.today()
        private var filter = "all"
    }
}

/** A62 Task rules: photo needed, check photos before the family sees them, tell the manager when stuck, late after. */
class TaskRulesFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.task_rules))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.taskApi.rules() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(r: TaskRules) {
        val ctx = requireContext()
        val canEdit = AdminSession.can("settings.manage")
        val col = b.content
        col.removeAllViews()
        var photo = r.photoRequiredDefault
        var review = r.familyPhotoReview
        var stuck = r.notifyStuck
        fun setting(label: Int, line: Int, value: Boolean, top: Int, set: (Boolean) -> Unit) {
            val card = col.padCard(top = top)
            card.switchRow(getString(label), value, top = 0, onChange = set).isEnabled = canEdit
            card.text(getString(line), R.style.TextAppearance_EventFlow_Label_Secondary, top = 4)
        }
        setting(R.string.rule_photo, R.string.rule_photo_line, photo, 0) { photo = it }
        setting(R.string.rule_review, R.string.rule_review_line, review, 12) { review = it }
        setting(R.string.rule_stuck, R.string.rule_stuck_line, stuck, 12) { stuck = it }
        val late = col.stepper(getString(R.string.rule_late), getString(R.string.rule_late_line), r.lateAfterMinutes / 5, 0, 24, top = 12) { v -> getString(R.string.n_minutes, v * 5) }
        if (!canEdit) col.note(getString(R.string.only_owner_changes))
        b.bottom.root.isVisible = canEdit
        b.bottom.main.text = ctx.bilingual(R.string.save)
        b.bottom.main.setOnClickListener {
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val res = apiCall { ctx.container.taskApi.setRules(TaskRules(photo, review, stuck, late() * 5)) }
                b.bottom.main.loading = false
                when (res) {
                    is ApiResult.Ok -> { showSaved(); findNavController().navigateUp() }
                    is ApiResult.Err -> b.root.showError(res.error)
                }
            }
        }
    }
}
