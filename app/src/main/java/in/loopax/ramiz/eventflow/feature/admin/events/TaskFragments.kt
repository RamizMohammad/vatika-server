package `in`.loopax.ramiz.eventflow.feature.admin.events

import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import `in`.loopax.ramiz.eventflow.feature.admin.DepartmentOut
import `in`.loopax.ramiz.eventflow.feature.admin.WorkerOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.changeStatus
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.markStuck
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.pill
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.taskCard
import `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabUi
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pair
import `in`.loopax.ramiz.eventflow.feature.admin.pickDate
import `in`.loopax.ramiz.eventflow.feature.admin.pickTime
import `in`.loopax.ramiz.eventflow.feature.admin.pickerField
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.indianPhone
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/**
 * A32 New task / edit task: what, department, who (one responsible, helpers), due, must finish first,
 * photo needed, family can see. Without an event it is the department's regular work, with how often.
 */
class TaskEditFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val args get() = requireArguments()
    private val taskId: String? get() = args.getString(ARG_TASK)
    private var eventId: String? = null

    private var departments: List<DepartmentOut> = emptyList()
    private var workers: List<WorkerOut> = emptyList()
    private var eventTasks: List<TaskOut> = emptyList()
    private var rules = TaskRules()
    private var existing: TaskOut? = null
    private var eventStart: ZonedDateTime? = null

    private var assignee: String? = null
    private var newPerson: NewAssignee? = null // typed in 'Not in the list'
    private var helpers: List<String> = emptyList()
    private var before: List<String> = emptyList()
    private var dueDate: LocalDate? = null
    private var dueTime: LocalTime? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(if (taskId == null) R.string.new_task else R.string.edit_task))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            val d = async { apiCall { c.adminApi.departments() } }
            val w = async { apiCall { c.adminApi.workers() } }
            val rl = async { apiCall { c.taskApi.rules() } }
            val t = taskId?.let { apiCall { c.taskApi.task(it) } }
            if (t is ApiResult.Err) { b.state.showError(t.error) { load() }; return@launch }
            existing = (t as? ApiResult.Ok)?.value?.task
            eventId = existing?.eventId ?: args.getString(ARG_EVENT)
            departments = (d.await() as? ApiResult.Ok)?.value.orEmpty().filter { it.isActive }
            workers = (w.await() as? ApiResult.Ok)?.value.orEmpty().filter { it.status != "disabled" }
            rules = (rl.await() as? ApiResult.Ok)?.value ?: TaskRules()
            eventId?.let { ev ->
                (apiCall { c.taskApi.event(ev) } as? ApiResult.Ok)?.value?.let { o -> eventStart = TaskUi.instant(o.event.startsAt)?.let(Dates::local) }
                eventTasks = (apiCall { c.taskApi.tasks(eventId = ev) } as? ApiResult.Ok)?.value.orEmpty().filter { it.id != taskId }
            }
            seed()
            show()
            b.state.showContent()
        }
    }

    private fun seed() {
        val e = existing
        if (e != null) {
            assignee = e.assigneeId
            helpers = e.helperIds
            TaskUi.instant(e.dueAt)?.let(Dates::local)?.let { z -> dueDate = z.toLocalDate(); dueTime = z.toLocalTime().withSecond(0).withNano(0) }
        } else {
            assignee = args.getString(ARG_WORKER)
            eventStart?.let { z -> dueDate = z.toLocalDate(); dueTime = z.toLocalTime().minusHours(2).withSecond(0).withNano(0) }
                ?: run { dueDate = Dates.today() }
        }
    }

    private fun name(id: String?) = workers.firstOrNull { it.id == id }?.name

    private fun whoLine(): String = newPerson?.let { getString(R.string.new_person_line, it.name) } ?: name(assignee) ?: getString(R.string.no_one_yet)

    private fun show() {
        val ctx = requireContext()
        val e = existing
        val col = b.content
        col.removeAllViews()
        val title = col.input(getString(R.string.field_task_what), e?.title, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, top = 0)

        col.text(getString(R.string.department), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
        val dept = col.chipGroup(single = true, required = false)
        val preDept = e?.departmentId ?: args.getString(ARG_DEPARTMENT) ?: workers.firstOrNull { it.id == assignee }?.departmentId
        departments.forEach { d -> dept.chip(d.name, d.id, checked = d.id == preDept) }

        lateinit var who: TextInputLayout
        lateinit var help: TextInputLayout
        who = col.pickerField(getString(R.string.field_who), whoLine(), R.drawable.ic_person) {
            pickWorker(dept.checkedKey, onNew = { person -> newPerson = person; assignee = null; who.value = whoLine() }) { id ->
                assignee = id; newPerson = null; who.value = whoLine(); helpers = helpers - setOfNotNull(id); help.value = helperLine()
            }
        }
        help = col.pickerField(getString(R.string.field_helpers), helperLine(), R.drawable.ic_groups) {
            pickHelpers { help.value = helperLine() }
        }

        lateinit var dateField: TextInputLayout
        lateinit var timeField: TextInputLayout
        val r = col.row(top = 0)
        val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        r.addView(left, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = ctx.dpInt(8) })
        r.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        dateField = left.pickerField(getString(R.string.field_due_day), dueDate?.let(Dates::dayShort) ?: getString(R.string.no_due), R.drawable.ic_calendar_month) {
            pickDate(dueDate) { d -> dueDate = d; dateField.value = Dates.dayShort(d) }
        }
        timeField = right.pickerField(getString(R.string.field_time), dueTime?.let(Dates::time) ?: "—", R.drawable.ic_schedule) {
            pickTime(dueTime ?: LocalTime.of(17, 0)) { t -> dueTime = t; timeField.value = Dates.time(t); if (dueDate == null) { dueDate = Dates.today(); dateField.value = Dates.dayShort(Dates.today()) } }
        }

        if (eventId != null && e == null && eventTasks.isNotEmpty()) {
            lateinit var first: TextInputLayout
            first = col.pickerField(getString(R.string.field_must_first), beforeLine(), R.drawable.ic_group_work) {
                pickBefore { first.value = beforeLine() }
            }
        }

        var repeat: () -> String? = { null }
        if (eventId == null) {
            col.text(getString(R.string.how_often), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16)
            val g = col.chipGroup(single = true)
            listOf("once", "daily", "weekly", "before_event").forEach { k ->
                g.chip(getString(TaskUi.repeatLabel(if (k == "once") null else k)), k, checked = k == (e?.repeat ?: args.getString(ARG_REPEAT) ?: "once"))
            }
            repeat = { g.checkedKey?.takeIf { it != "once" } }
        }
        val notes = col.input(getString(R.string.field_notes_optional), e?.notes, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 2)

        var photo = e?.photoRequired ?: rules.photoRequiredDefault
        var family = e?.familyVisible ?: false
        col.switchRow(getString(R.string.photo_needed), photo, top = 16) { photo = it }
        if (eventId != null) col.switchRow(getString(R.string.family_can_see), family) { family = it }

        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = true
        b.bottom.main.text = ctx.bilingual(if (e == null) R.string.create_task else R.string.save_changes)
        b.bottom.main.setOnClickListener {
            if (title.value.length < 2) { title.error = getString(R.string.err_task_title); return@setOnClickListener }
            val due = dueDate?.let { d -> ZonedDateTime.of(d, dueTime ?: LocalTime.of(23, 0), Dates.zone).toInstant().toString() }
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val api = ctx.container.taskApi
                val res = if (e == null) {
                    apiCall {
                        api.addTask(TaskIn(
                            title = title.value, notes = notes.value.ifBlank { null }, eventId = eventId, departmentId = dept.checkedKey,
                            assigneeId = assignee, newAssignee = newPerson, helperIds = helpers, dueAt = due, photoRequired = photo, familyVisible = family,
                            repeat = repeat(), beforeIds = before,
                        ))
                    }
                } else {
                    val clear = buildList {
                        if (dept.checkedKey == null && e.departmentId != null) add("department_id")
                        if (assignee == null && newPerson == null && e.assigneeId != null) add("assignee_id")
                        if (due == null && e.dueAt != null) add("due_at")
                        if (eventId == null && repeat() == null && e.repeat != null) add("repeat")
                        if (notes.value.isBlank() && !e.notes.isNullOrBlank()) add("notes")
                    }
                    apiCall {
                        api.editTask(e.id, TaskPatch(
                            title = title.value, notes = notes.value.ifBlank { null }, departmentId = dept.checkedKey, assigneeId = assignee,
                            newAssignee = newPerson, helperIds = helpers, dueAt = due, photoRequired = photo, familyVisible = family, repeat = repeat(), clear = clear,
                        ))
                    }
                }
                b.bottom.main.loading = false
                when (res) {
                    is ApiResult.Ok -> {
                        showSaved(getString(if (e == null) R.string.task_created else R.string.toast_saved))
                        val invite = res.value.newWorker
                        if (invite != null) sendCode(invite) else findNavController().navigateUp()
                    }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, res.error); error.isVisible = true }
                }
            }
        }
    }

    private fun helperLine(): String = helpers.mapNotNull { name(it) }.joinToString(", ").ifBlank { getString(R.string.none) }

    private fun beforeLine(): String = before.mapNotNull { id -> eventTasks.firstOrNull { it.id == id }?.title }.joinToString(", ").ifBlank { getString(R.string.none) }

    /** 'No one yet', then '+ Not in the list' (adds a one-time worker), then workers of the chosen department first. */
    private fun pickWorker(deptId: String?, onNew: (NewAssignee) -> Unit, onPick: (String?) -> Unit) {
        val sorted = workers.sortedWith(compareBy({ it.departmentId != deptId }, { it.name }))
        val labels = listOf(getString(R.string.no_one_yet), getString(R.string.not_in_list)) +
            sorted.map { w -> listOfNotNull(w.name, w.departmentName ?: w.jobTitle).joinToString(" · ") }
        val sel = when {
            newPerson != null -> 1
            else -> sorted.indexOfFirst { it.id == assignee }.let { if (it < 0) 0 else it + 2 }
        }
        EfDialog(requireContext()).setTitle(R.string.field_who)
            .setSingleChoiceItems(labels.toTypedArray(), sel) { d, which ->
                d.dismiss()
                when (which) {
                    0 -> onPick(null)
                    1 -> askNewPerson(onNew)
                    else -> onPick(sorted[which - 2].id)
                }
            }
            .setNegativeButton(R.string.action_cancel, null).show()
    }

    /** Name and phone of someone who is not a worker yet. Saving the task adds them as a one-time worker. */
    private fun askNewPerson(onNew: (NewAssignee) -> Unit) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        box.text(getString(R.string.not_in_list_line), R.style.TextAppearance_EventFlow_Body_Secondary)
        val name = box.input(getString(R.string.field_name), newPerson?.name)
        val phone = box.input(getString(R.string.field_phone), newPerson?.phone?.removePrefix("+91"), InputType.TYPE_CLASS_PHONE)
        val dialog = EfDialog(ctx).setTitle(R.string.not_in_list).setView(box)
            .setPositiveButton(R.string.add, null).setNegativeButton(R.string.action_cancel, null).show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (name.value.trim().length < 2) { name.error = getString(R.string.err_name_short); return@setOnClickListener }
            val p = indianPhone(phone.value) ?: run { phone.error = getString(R.string.err_invalid_phone); return@setOnClickListener }
            dialog.dismiss()
            onNew(NewAssignee(name.value.trim(), p))
        }
    }

    /** After saving: the new one-time worker gets their code on WhatsApp so they can sign in and see the task. */
    private fun sendCode(invite: NewWorkerInvite) {
        val ctx = requireContext()
        val person = newPerson
        EfDialog(ctx)
            .setTitle(if (invite.created) R.string.new_worker_added else R.string.worker_found)
            .setMessage(getString(R.string.new_worker_code_line, person?.name.orEmpty(), invite.code))
            .setCancelable(false)
            .setPositiveButton(R.string.send_on_whatsapp) { _, _ ->
                AdminUi.whatsapp(ctx, invite.whatsappUrl.ifBlank { null }, person?.phone)
                findNavController().navigateUp()
            }
            .setNegativeButton(R.string.later) { _, _ -> findNavController().navigateUp() }
            .show()
    }

    private fun pickHelpers(onDone: () -> Unit) {
        val list = workers.filter { it.id != assignee }
        if (list.isEmpty()) return
        val picked = BooleanArray(list.size) { list[it].id in helpers }
        EfDialog(requireContext()).setTitle(R.string.field_helpers)
            .setMultiChoiceItems(list.map { it.name }.toTypedArray(), picked) { _, i, on -> picked[i] = on }
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.done) { _, _ -> helpers = list.filterIndexed { i, _ -> picked[i] }.map { it.id }; onDone() }
            .show()
    }

    private fun pickBefore(onDone: () -> Unit) {
        val picked = BooleanArray(eventTasks.size) { eventTasks[it].id in before }
        EfDialog(requireContext()).setTitle(R.string.field_must_first)
            .setMultiChoiceItems(eventTasks.map { it.title }.toTypedArray(), picked) { _, i, on -> picked[i] = on }
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.done) { _, _ -> before = eventTasks.filterIndexed { i, _ -> picked[i] }.map { it.id }; onDone() }
            .show()
    }

    companion object {
        const val ARG_TASK = "task_id"
        const val ARG_EVENT = "event_id"
        const val ARG_DEPARTMENT = "department_id"
        const val ARG_WORKER = "worker_id"
        const val ARG_REPEAT = "repeat"

        fun newArgs(eventId: String? = null, departmentId: String? = null, workerId: String? = null, repeat: String? = null) =
            bundleOf(ARG_EVENT to eventId, ARG_DEPARTMENT to departmentId, ARG_WORKER to workerId, ARG_REPEAT to repeat)

        fun editArgs(taskId: String) = bundleOf(ARG_TASK to taskId)
    }
}

/**
 * A33 Task details: pill, info (department, event, due, responsible with call, helpers), must finish first,
 * photos (hide / approve), updates timeline, notes. Bottom: Mark as done, or Reopen.
 */
class TaskFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private val pick = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) upload(uri) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.task))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.taskApi.task(id) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun call(block: suspend () -> TaskDetail) {
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { block() }) {
                is ApiResult.Ok -> show(r.value)
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    private fun show(d: TaskDetail) {
        val ctx = requireContext()
        val t = d.task
        val manage = TaskUi.canManage
        b.bar.setUp(this, t.title, t.eventTitle?.let { e -> listOfNotNull(e, t.bookingTitle).joinToString(" · ") }, if (manage) R.drawable.ic_edit else 0, getString(R.string.edit)) {
            AuthSession.push(findNavController(), R.id.taskEdit, TaskEditFragment.editArgs(t.id))
        }
        val col = b.content
        col.removeAllViews()

        val head = col.row(top = 0)
        head.pill(t.shownStatus)
        if (t.late) head.addView(TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_Label); setTextColor(ctx.color(R.color.ef_status_stuck)); text = getString(R.string.task_late)
            val p = ctx.dpInt(10); setPadding(p, 0, 0, 0)
        })
        when {
            t.status == "stuck" && !t.stuckReason.isNullOrBlank() -> col.note(getString(R.string.stuck_because, t.stuckReason), warn = true)
            t.shownStatus == "waiting" -> col.note(getString(R.string.waiting_for_line, t.waitingFor.joinToString(", ")))
        }

        val info = col.padCard(top = 12)
        info.pair(getString(R.string.department), t.departmentName ?: getString(R.string.general), top = 0)
        t.eventTitle?.let { info.pair(getString(R.string.event), it) }
        info.pair(getString(R.string.due), TaskUi.due(t.dueAt).ifBlank { getString(R.string.no_due) })
        if (t.eventId == null) info.pair(getString(R.string.how_often), getString(TaskUi.repeatLabel(t.repeat)))
        if (t.photoRequired) info.pair(getString(R.string.photo), getString(R.string.photo_needed_short))
        if (t.familyVisible) info.pair(getString(R.string.family), getString(R.string.family_sees_it))
        t.notes?.takeIf { it.isNotBlank() }?.let { info.text(it, R.style.TextAppearance_EventFlow_Body_Secondary, top = 8) }

        col.sectionTitle(getString(R.string.who_does_it))
        val people = col.listCard()
        if (t.assigneeId != null) {
            people.addRow(
                R.drawable.ic_person, t.assigneeName.orEmpty(), getString(R.string.responsible), chevron = false,
                action = if (t.assigneePhone != null) getString(R.string.call) else null, onAction = { AdminUi.call(ctx, t.assigneePhone) },
                photo = if (t.assigneeHasPhoto) TaskUi.personUrl(ctx, t.assigneeId) else null,
            )
        } else {
            people.addRow(R.drawable.ic_person_add, getString(R.string.no_one_yet), if (manage) getString(R.string.tap_to_give) else null) {
                if (manage) AuthSession.push(findNavController(), R.id.taskEdit, TaskEditFragment.editArgs(t.id))
            }
        }
        t.helperNames.forEach { n -> people.addRow(R.drawable.ic_person, n, getString(R.string.helper), chevron = false) }

        if (d.before.isNotEmpty() || d.after.isNotEmpty()) {
            col.sectionTitle(getString(R.string.must_finish_first))
            val list = col.listCard()
            d.before.forEach { x -> list.addRow(R.drawable.ic_group_work, x.title, getString(TaskUi.statusLabel(x.shownStatus)), endColor = TaskUi.statusColor(x.shownStatus), end = if (x.status == "done") "✓" else null) { open(x.id) } }
            d.after.forEach { x -> list.addRow(R.drawable.ic_arrow_forward, x.title, getString(R.string.waits_for_this)) { open(x.id) } }
        }

        col.sectionTitle(getString(R.string.photos))
        if (d.photos.isEmpty()) col.text(getString(if (t.photoRequired) R.string.photo_needed_none else R.string.no_photos_yet), R.style.TextAppearance_EventFlow_Body_Secondary)
        else {
            val scroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
            val strip = LinearLayout(ctx)
            scroll.addView(strip)
            col.addView(scroll)
            d.photos.forEach { p ->
                val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                strip.addView(box, LinearLayout.LayoutParams(ctx.dpInt(112), LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = ctx.dpInt(8) })
                val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = if (p.hidden) 0.4f else 1f }
                box.addView(iv, LinearLayout.LayoutParams(ctx.dpInt(112), ctx.dpInt(112)))
                iv.load(TaskUi.photoUrl(ctx, t.id, p.id)) { placeholder(R.color.ef_skeleton) }
                val stamp = listOfNotNull(TaskUi.instant(p.createdAt)?.let(Dates::time), if (p.hidden) getString(R.string.hidden) else if (!p.approved) getString(R.string.not_checked) else null).joinToString(" · ")
                box.text(stamp, R.style.TextAppearance_EventFlow_Label_Secondary, top = 2)
                iv.setOnClickListener { photoMenu(t, p) }
            }
        }
        if (manage) col.button(getString(R.string.add_photo), BrandButton.Role.OUTLINE, R.drawable.ic_add_a_photo, top = 12) {
            pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }

        col.sectionTitle(getString(R.string.updates))
        if (d.updates.isEmpty()) col.text(getString(R.string.no_updates), R.style.TextAppearance_EventFlow_Body_Secondary)
        else {
            val list = col.padCard()
            d.updates.forEachIndexed { i, u ->
                val r = list.row(top = if (i == 0) 0 else 10)
                val dot = View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ctx.color(TaskUi.statusColor(u.status ?: if (u.kind == "note") "todo" else "doing"))) } }
                r.addView(dot, LinearLayout.LayoutParams(ctx.dpInt(8), ctx.dpInt(8)).apply { marginEnd = ctx.dpInt(10); gravity = Gravity.TOP; topMargin = ctx.dpInt(6) })
                val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
                r.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                texts.text(updateLine(u), R.style.TextAppearance_EventFlow_Label)
                val sub = listOfNotNull(u.text?.takeIf { u.kind != "assigned" }, TaskUi.instant(u.createdAt)?.let(Dates::dateTime)).joinToString(" · ")
                texts.text(sub, R.style.TextAppearance_EventFlow_Label_Secondary)
            }
        }
        col.button(getString(R.string.add_note), BrandButton.Role.TEXT, R.drawable.ic_sticky_note_2, top = 8) { addNote() }
        if (manage) {
            val actions = col.row(top = 12)
            if (t.status != "doing" && t.status != "done") actions.button(getString(R.string.mark_started), BrandButton.Role.OUTLINE) { call { ctx.container.taskApi.setStatus(t.id, StatusIn("doing")) } }
            if (t.status != "stuck" && t.status != "done") actions.button(getString(R.string.mark_stuck), BrandButton.Role.OUTLINE) { changeStatusStuck(t) }
            col.dangerButton(getString(R.string.delete_task)) { delete(t) }
        }

        b.bottom.root.isVisible = manage
        if (t.status == "done") {
            b.bottom.main.text = ctx.bilingual(R.string.reopen)
            b.bottom.main.setOnClickListener { call { ctx.container.taskApi.setStatus(t.id, StatusIn("todo")) } }
        } else {
            b.bottom.main.text = ctx.bilingual(R.string.mark_as_done)
            b.bottom.main.setOnClickListener {
                if (t.photoRequired && t.photos == 0) {
                    EfDialog(ctx).setTitle(R.string.photo_needed).setMessage(R.string.done_without_photo_q)
                        .setNegativeButton(R.string.add_photo) { _, _ -> pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                        .setPositiveButton(R.string.mark_as_done) { _, _ -> call { ctx.container.taskApi.setStatus(t.id, StatusIn("done")) } }
                        .show()
                } else call { ctx.container.taskApi.setStatus(t.id, StatusIn("done")) }
            }
        }
    }

    private fun changeStatusStuck(t: TaskOut) = markStuck(t) { show(it) }

    private fun updateLine(u: TaskUpdateOut): String {
        val who = u.actorName ?: getString(R.string.someone)
        return when (u.kind) {
            "created" -> getString(R.string.u_created, who)
            "started" -> getString(R.string.u_started, who)
            "stuck" -> getString(R.string.u_stuck, who)
            "done" -> getString(R.string.u_done, who)
            "reopened" -> getString(R.string.u_reopened, who)
            "photo" -> getString(R.string.u_photo, who)
            "assigned" -> if (u.text.isNullOrBlank()) getString(R.string.u_unassigned, who) else getString(R.string.u_assigned, who, u.text)
            else -> getString(R.string.u_note, who)
        }
    }

    private fun photoMenu(t: TaskOut, p: TaskPhotoOut) {
        val ctx = requireContext()
        val opts = buildList {
            add(getString(R.string.view_photo) to 0)
            if (TaskUi.canManage) {
                add(getString(if (p.hidden) R.string.show_photo else R.string.hide_photo) to 1)
                if (!p.approved) add(getString(R.string.approve_photo) to 2)
            }
        }
        EfDialog(ctx).setItems(opts.map { it.first }.toTypedArray()) { _, which ->
            val api = ctx.container.taskApi
            when (opts[which].second) {
                0 -> HisaabUi.showPhoto(ctx, TaskUi.photoUrl(ctx, t.id, p.id))
                1 -> call { api.editPhoto(t.id, p.id, PhotoPatch(hidden = !p.hidden)) }
                2 -> call { api.editPhoto(t.id, p.id, PhotoPatch(approved = true)) }
            }
        }.show()
    }

    private fun upload(uri: Uri) {
        val ctx = requireContext()
        call { ctx.container.taskApi.addPhoto(id, ImageBytes.part(ImageBytes.fromUri(ctx, uri))) }
    }

    private fun addNote() {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val text = box.input(getString(R.string.add_note), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 2)
        EfDialog(ctx).setTitle(R.string.add_note).setView(box)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.add) { _, _ -> if (text.value.isNotBlank()) call { ctx.container.taskApi.addNote(id, NoteIn(text.value)) } }
            .show()
    }

    private fun delete(t: TaskOut) {
        val ctx = requireContext()
        EfDialog(ctx).setTitle(R.string.delete_task_q).setMessage(t.title).setDanger()
            .setNegativeButton(R.string.action_keep, null)
            .setPositiveButton(R.string.delete_task) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { ctx.container.taskApi.deleteTask(t.id) }) {
                        is ApiResult.Ok -> findNavController().navigateUp()
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }.show()
    }

    private fun open(taskId: String) = AuthSession.push(findNavController(), R.id.task, bundleOf(ARG_ID to taskId))

    companion object {
        const val ARG_ID = "id"
    }
}

/** A34 Task order: the chains of 'must finish first', drawn top to bottom with thin gold lines. '+ Link tasks'. */
class TaskOrderFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val eventId: String get() = requireArguments().getString(ARG_EVENT)!!
    private var tasks: List<TaskOut> = emptyList()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.task_order), getString(R.string.task_order_line))
        b.bottom.root.isVisible = TaskUi.canManage
        b.bottom.main.text = requireContext().bilingual(R.string.link_tasks)
        b.bottom.main.setOnClickListener { link() }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.taskApi.tasks(eventId = eventId) }) {
                is ApiResult.Ok -> { tasks = r.value; show(); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    /** Depth = longest chain of 'must finish first' above a task; tasks on the same depth sit side by side in the list. */
    private fun depths(): Map<String, Int> {
        val byId = tasks.associateBy { it.id }
        val memo = HashMap<String, Int>()
        fun depth(id: String, seen: Set<String>): Int = memo[id] ?: run {
            val t = byId[id] ?: return 0
            val d = t.beforeIds.filter { it in byId && it !in seen }.maxOfOrNull { depth(it, seen + id) + 1 } ?: 0
            memo[id] = d; d
        }
        tasks.forEach { depth(it.id, emptySet()) }
        return memo
    }

    private fun show() {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        val linked = tasks.filter { t -> t.beforeIds.isNotEmpty() || tasks.any { t.id in it.beforeIds } }
        if (linked.isEmpty()) {
            col.emptyArt(R.drawable.ill_tasks, getString(R.string.no_order_yet), getString(R.string.no_order_line))
            return
        }
        val d = depths()
        val byId = tasks.associateBy { it.id }
        val gold = ctx.color(R.color.ef_gold)
        linked.groupBy { d[it.id] ?: 0 }.toSortedMap().entries.forEachIndexed { i, (_, row) ->
            if (i > 0) {
                val line = View(ctx).apply { setBackgroundColor(gold) }
                col.addView(line, LinearLayout.LayoutParams(ctx.dpInt(2), ctx.dpInt(18)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = ctx.dpInt(4) })
            }
            row.sortedBy { it.dueAt ?: "" }.forEach { t ->
                col.taskCard(t, top = 4, onLong = { unlink(t, byId) }) { AuthSession.push(findNavController(), R.id.task, bundleOf(TaskFragment.ARG_ID to t.id)) }
                if (t.beforeIds.isNotEmpty()) {
                    col.text(getString(R.string.after_task, t.beforeIds.mapNotNull { byId[it]?.title }.joinToString(", ")), R.style.TextAppearance_EventFlow_Label_Secondary, top = 2)
                }
            }
        }
        if (TaskUi.canManage) col.text(getString(R.string.order_hint), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16).gravity = Gravity.CENTER
    }

    private fun link() {
        val ctx = requireContext()
        if (tasks.size < 2) { b.root.showError(getString(R.string.need_two_tasks)); return }
        val titles = tasks.map { it.title }.toTypedArray()
        EfDialog(ctx).setTitle(R.string.which_task_waits).setItems(titles) { _, a ->
            val t = tasks[a]
            val options = tasks.filter { it.id != t.id && it.id !in t.beforeIds }
            if (options.isEmpty()) return@setItems
            EfDialog(ctx).setTitle(getString(R.string.what_first_for, t.title)).setItems(options.map { it.title }.toTypedArray()) { _, bIdx ->
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { ctx.container.taskApi.addLink(t.id, LinkIn(options[bIdx].id)) }) {
                        is ApiResult.Ok -> load()
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }.show()
        }.show()
    }

    private fun unlink(t: TaskOut, byId: Map<String, TaskOut>) {
        if (!TaskUi.canManage || t.beforeIds.isEmpty()) return
        val ctx = requireContext()
        val opts = t.beforeIds.filter { it in byId }
        EfDialog(ctx).setTitle(getString(R.string.remove_link_for, t.title))
            .setItems(opts.map { getString(R.string.no_longer_after, byId[it]!!.title) }.toTypedArray()) { _, which ->
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { ctx.container.taskApi.removeLink(t.id, opts[which]) }) {
                        is ApiResult.Ok -> load()
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }.show()
    }

    companion object {
        const val ARG_EVENT = "event_id"
    }
}

/** A plain list of tasks: one person's tasks (from Team, Who is busy, the worker profile). Open first, then done. */
class TasksFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val a = requireArguments()
        b.bar.setUp(this, a.getString(ARG_TITLE) ?: getString(R.string.tab_tasks), getString(R.string.their_tasks))
        val worker = a.getString(ARG_WORKER)
        b.bottom.root.isVisible = TaskUi.canManage && worker != null
        b.bottom.main.text = requireContext().bilingual(R.string.give_task)
        b.bottom.main.setOnClickListener { AuthSession.push(findNavController(), R.id.taskEdit, TaskEditFragment.newArgs(workerId = worker)) }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        val a = requireArguments()
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.taskApi.tasks(workerId = a.getString(ARG_WORKER), departmentId = a.getString(ARG_DEPARTMENT)) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(tasks: List<TaskOut>) {
        val col = b.content
        col.removeAllViews()
        if (tasks.isEmpty()) { col.emptyArt(R.drawable.ill_tasks, getString(R.string.no_tasks_here)); return }
        val (done, open) = tasks.partition { it.status == "done" }
        open.forEach { t -> col.taskCard(t, showEvent = true, onLong = { changeStatus(t) { load() } }) { openTask(t.id) } }
        if (done.isNotEmpty()) {
            col.sectionTitle(getString(R.string.chip_done))
            done.takeLast(30).reversed().forEach { t -> col.taskCard(t, showEvent = true) { openTask(t.id) } }
        }
    }

    private fun openTask(id: String) = AuthSession.push(findNavController(), R.id.task, bundleOf(TaskFragment.ARG_ID to id))

    companion object {
        const val ARG_WORKER = "worker_id"
        const val ARG_DEPARTMENT = "department_id"
        const val ARG_TITLE = "title"
        fun forWorker(id: String, name: String) = bundleOf(ARG_WORKER to id, ARG_TITLE to name)
    }
}
