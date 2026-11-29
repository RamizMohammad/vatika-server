package `in`.loopax.ramiz.eventflow.feature.admin.settings

import android.content.res.ColorStateList
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.ChipGroup
import com.google.android.material.textfield.TextInputLayout
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.parseColorOr
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.DepartmentIn
import `in`.loopax.ramiz.eventflow.feature.admin.DepartmentOut
import `in`.loopax.ramiz.eventflow.feature.admin.DepartmentPatch
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceIn
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceOut
import `in`.loopax.ramiz.eventflow.feature.admin.SpacePatch
import `in`.loopax.ramiz.eventflow.feature.admin.VenueProfileOut
import `in`.loopax.ramiz.eventflow.feature.admin.VenueProfilePatch
import `in`.loopax.ramiz.eventflow.feature.admin.WorkerOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.moneyInput
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.people.WorkerProfileFragment
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.indianPhone
import `in`.loopax.ramiz.eventflow.feature.auth.venueLogo
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.async
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskEditFragment
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskFragment
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.changeStatus
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.taskCard
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString

private val GSTIN = Regex("^[0-9]{2}[A-Z0-9]{10}[0-9A-Z]{3}$")

/** A54 Venue profile: logo and name (read-only), tagline, contact, GSTIN, brand swatches. */
class VenueProfileFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.venue_profile))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.adminApi.venueProfile() }) {
                is ApiResult.Ok -> { form(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun form(v: VenueProfileOut) {
        val ctx = requireContext()
        val canEdit = AdminSession.can("settings.manage")
        val col = b.content
        col.removeAllViews()

        val head = col.padCard()
        val logo = ImageView(ctx)
        val size = ctx.dpInt(88)
        head.addView(logo, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
        logo.venueLogo(v.branding.logoUrl)
        logo.contentDescription = v.branding.name
        head.text(v.branding.name, R.style.TextAppearance_EventFlow_Headline, top = 8).gravity = Gravity.CENTER

        val tagline = col.input(getString(R.string.field_tagline), v.branding.tagline, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, top = 16)

        col.sectionTitle(getString(R.string.contact))
        val address = col.input(getString(R.string.field_address), v.address, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS, lines = 3, top = 0)
        val phone = col.input(getString(R.string.field_phone), v.phone, InputType.TYPE_CLASS_PHONE)
        val email = col.input(getString(R.string.field_email), v.email, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val website = col.input(getString(R.string.field_website), v.website, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        val gstin = col.input(getString(R.string.field_gstin), v.gstin, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, helper = getString(R.string.gstin_hint))

        col.sectionTitle(getString(R.string.brand))
        val sw = col.row(top = 0)
        listOfNotNull(v.branding.brandColor, v.branding.highlightColor).forEach { hex ->
            val dot = View(ctx)
            dot.setBackgroundResource(R.drawable.bg_tint_circle)
            dot.backgroundTintList = ColorStateList.valueOf(parseColorOr(hex, ctx.color(R.color.ef_primary)))
            sw.addView(dot, LinearLayout.LayoutParams(ctx.dpInt(36), ctx.dpInt(36)).apply { marginEnd = ctx.dpInt(10) })
        }
        col.text(getString(R.string.brand_note), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)

        listOf(tagline, address, phone, email, website, gstin).forEach { it.isEnabled = canEdit }
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 12, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = canEdit
        b.bottom.main.icon = null
        b.bottom.main.text = ctx.bilingual(R.string.action_save)
        b.bottom.main.setOnClickListener {
            error.isVisible = false
            val p = phone.value.ifBlank { null }?.let { indianPhone(it) ?: run { phone.error = getString(R.string.err_invalid_phone); return@setOnClickListener } }
            val mail = email.value.ifBlank { null }
            if (mail != null && !android.util.Patterns.EMAIL_ADDRESS.matcher(mail).matches()) { email.error = getString(R.string.err_email_bad); return@setOnClickListener }
            val g = gstin.value.uppercase().ifBlank { null }
            if (g != null && !GSTIN.matches(g)) { gstin.error = getString(R.string.err_gstin); return@setOnClickListener }
            val body = VenueProfilePatch(
                tagline = tagline.value, address = address.value, phone = p ?: "", email = mail ?: "",
                website = website.value, gstin = g ?: "",
            )
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { ctx.container.adminApi.editVenueProfile(body) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> { showSaved(); form(r.value) }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- A55 spaces

private fun Fragment.kindLabel(kind: String) = getString(
    when (kind) {
        "hall" -> R.string.kind_hall
        "lawn" -> R.string.kind_lawn
        "rooms" -> R.string.kind_rooms
        else -> R.string.kind_other
    },
)

private fun Fragment.spaceLine(s: SpaceOut): String = listOfNotNull(
    kindLabel(s.kind),
    if (s.isRooms) s.roomCount?.let { getString(R.string.rooms_total, it) } else s.capacity?.let { getString(R.string.up_to_guests, Money.count(it.toLong())) },
    s.basePrice?.let { if (s.isRooms) getString(R.string.a_night, Money.inr(it)) else getString(R.string.from_price, Money.inr(it)) }
        .takeIf { AdminSession.canSeeMoney },
).joinToString(" · ")

/** A55 Spaces: each space with an on/off switch and Edit; '+ Add space'. */
class SpacesFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(SpaceSheet.RESULT, this) { _, _ -> if (view != null) load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.spaces))
        b.bottom.main.text = requireContext().bilingual(R.string.add_space)
        b.bottom.main.setOnClickListener { SpaceSheet.add().show(childFragmentManager, "space") }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            val canEdit = AdminSession.can("settings.manage")
            b.bottom.root.isVisible = canEdit
            when (val r = apiCall { c.adminApi.spaces() }) {
                is ApiResult.Ok -> {
                    val col = b.content
                    col.removeAllViews()
                    if (r.value.isEmpty()) { b.state.showEmpty(R.string.no_spaces, art = R.drawable.ill_pavilion); return@launch }
                    r.value.forEach { s ->
                        val card = col.padCard(top = if (col.childCount == 0) 0 else 12)
                        val top = card.row()
                        val texts = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
                        top.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        texts.text(s.name, R.style.TextAppearance_EventFlow_Title)
                        texts.text(spaceLine(s), R.style.TextAppearance_EventFlow_Label_Secondary, top = 2)
                        if (!s.isActive) texts.text(getString(R.string.space_off), R.style.TextAppearance_EventFlow_Label, top = 4, colorRes = R.color.ef_status_waiting)
                        if (canEdit) {
                            val sw = com.google.android.material.materialswitch.MaterialSwitch(requireContext())
                            sw.isChecked = s.isActive
                            sw.contentDescription = s.name
                            sw.setOnCheckedChangeListener { _, on -> patch(s.id, SpacePatch(isActive = on)) }
                            top.addView(sw)
                            card.button(getString(R.string.edit), BrandButton.Role.TEXT, R.drawable.ic_edit, top = 4) {
                                SpaceSheet.edit(s).show(childFragmentManager, "space")
                            }
                        }
                    }
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun patch(id: String, body: SpacePatch) {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.editSpace(id, body) }) {
                is ApiResult.Ok -> { showSaved(); load() }
                is ApiResult.Err -> { b.root.showError(r.error); load() }
            }
        }
    }
}

/** Add / change a space: kind (when adding), name, guests or rooms, starting price. */
class SpaceSheet : BottomSheetDialogFragment() {

    private val space: SpaceOut? get() = arguments?.getString(ARG_SPACE)?.let { EfJson.decodeFromString(SpaceOut.serializer(), it) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = NestedScrollView(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpInt(20); setPadding(p, p / 2, p, p)
        }
        scroll.addView(col)
        val s = space
        col.text(getString(if (s == null) R.string.add_space else R.string.edit_space), R.style.TextAppearance_EventFlow_Title, bottom = 4)
        var kind: ChipGroup? = null
        if (s == null) {
            col.text(getString(R.string.space_kind), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)
            val g = col.chipGroup(single = true)
            listOf("hall", "lawn", "rooms", "other").forEach { k -> g.chip(kindLabel(k), k, checked = k == "hall") }
            kind = g
        }
        val name = col.input(getString(R.string.field_space_name), s?.name)
        val capacity = col.input(getString(R.string.field_capacity), s?.capacity?.toString(), InputType.TYPE_CLASS_NUMBER)
        val rooms = col.input(getString(R.string.field_room_count), s?.roomCount?.toString(), InputType.TYPE_CLASS_NUMBER)
        val price = col.input(getString(R.string.field_base_price), s?.basePrice?.let { Money.parse(it).stripTrailingZeros().toPlainString() }, InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        price.isVisible = AdminSession.canSeeMoney
        fun isRooms() = (kind?.checkedKey ?: s?.kind) == "rooms"
        fun paint() {
            capacity.isVisible = !isRooms()
            rooms.isVisible = isRooms()
            price.hint = getString(if (isRooms()) R.string.field_night_price else R.string.field_base_price)
        }
        kind?.onChecked { paint() }
        paint()
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false
        val save = col.button(getString(if (s == null) R.string.add else R.string.save_changes), top = 16) {}
        save.setOnClickListener {
            error.isVisible = false
            if (name.value.length < 2) { name.error = getString(R.string.err_name_short); return@setOnClickListener }
            val roomN = rooms.value.toIntOrNull()
            if (isRooms() && (roomN == null || roomN < 1)) { rooms.error = getString(R.string.err_room_count); return@setOnClickListener }
            val cap = capacity.value.toIntOrNull()
            val p = moneyInput(price.value).ifBlank { null }.takeIf { AdminSession.canSeeMoney }
            val c = ctx.container
            save.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall {
                    if (s == null) c.adminApi.addSpace(SpaceIn(name.value, kind?.checkedKey ?: "hall", cap.takeIf { !isRooms() }, roomN.takeIf { isRooms() }, p))
                    else c.adminApi.editSpace(s.id, SpacePatch(name = name.value, capacity = cap.takeIf { !isRooms() }, roomCount = roomN.takeIf { isRooms() }, basePrice = p))
                }
                save.loading = false
                when (r) {
                    is ApiResult.Ok -> { parentFragmentManager.setFragmentResult(RESULT, bundleOf()); dismiss() }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
        return scroll
    }

    companion object {
        const val RESULT = "space_changed"
        private const val ARG_SPACE = "space"
        fun add() = SpaceSheet()
        fun edit(s: SpaceOut) = SpaceSheet().apply { arguments = bundleOf(ARG_SPACE to EfJson.encodeToString(s)) }
    }
}

// ---------------------------------------------------------------- A56 / A57 departments

/** Icon names stored on the department; the app draws its own icons for them. */
internal val DEPT_ICONS = listOf(
    "catering" to R.drawable.ic_local_dining,
    "hall" to R.drawable.ic_meeting_room,
    "lawn" to R.drawable.ic_celebration,
    "building" to R.drawable.ic_storefront,
    "light" to R.drawable.ic_lightbulb,
    "dg" to R.drawable.ic_light_mode,
    "flowers" to R.drawable.ic_extension,
    "sound" to R.drawable.ic_speaker,
    "rooms" to R.drawable.ic_hotel,
    "staff" to R.drawable.ic_groups,
)

internal fun deptIcon(name: String?): Int = DEPT_ICONS.firstOrNull { it.first == name }?.second ?: R.drawable.ic_category

private fun DepartmentOut.label(): String = if (Language.isHindi() && !nameHi.isNullOrBlank()) nameHi else name

/** A56 Departments: icon, name with Hindi, head and staff count; '+ Add department'. */
class DepartmentsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(DepartmentSheet.RESULT, this) { _, _ -> if (view != null) load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.departments))
        b.bottom.main.text = requireContext().bilingual(R.string.add_department)
        b.bottom.main.setOnClickListener { DepartmentSheet.add().show(childFragmentManager, "dept") }
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            b.bottom.root.isVisible = AdminSession.can("settings.manage")
            val ws = if (AdminSession.can("workers.manage")) async { (apiCall { c.adminApi.workers() } as? ApiResult.Ok)?.value.orEmpty() } else null
            when (val r = apiCall { c.adminApi.departments() }) {
                is ApiResult.Ok -> {
                    val workers = ws?.await().orEmpty()
                    val col = b.content
                    col.removeAllViews()
                    if (r.value.isEmpty()) { b.state.showEmpty(R.string.no_departments, art = R.drawable.ill_people); return@launch }
                    val list = col.listCard()
                    r.value.forEach { d ->
                        val staff = workers.count { it.departmentId == d.id }
                        val head = workers.firstOrNull { it.id == d.headWorkerId }?.name
                        list.addRow(
                            deptIcon(d.icon), d.label(),
                            listOfNotNull(head, getString(R.string.staff_n, staff).takeIf { ws != null }).joinToString(" · ").ifBlank { null },
                            endLine = if (!d.isActive) getString(R.string.st_off) else null,
                            tone = if (d.isActive) null else R.color.ef_ink_3,
                        ) { AuthSession.push(findNavController(), R.id.department, bundleOf(DepartmentFragment.ARG_ID to d.id)) }
                    }
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }
}

/** A57 Department: head with call, staff counts and the staff list. Tasks come in Phase 7. */
class DepartmentFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        childFragmentManager.setFragmentResultListener(DepartmentSheet.RESULT, this) { _, _ -> if (view != null) load() }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.department))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            val ws = if (AdminSession.can("workers.manage")) async { (apiCall { c.adminApi.workers(departmentId = id) } as? ApiResult.Ok)?.value.orEmpty() } else null
            when (val r = apiCall { c.adminApi.departments() }) {
                is ApiResult.Ok -> {
                    val d = r.value.firstOrNull { it.id == id }
                    if (d == null) { b.state.showEmpty(R.string.err_not_found); return@launch }
                    show(d, ws?.await())
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(d: DepartmentOut, workers: List<WorkerOut>?) {
        val ctx = requireContext()
        val canEdit = AdminSession.can("settings.manage")
        b.bar.setUp(this, d.label(), null, if (canEdit) R.drawable.ic_edit else 0, getString(R.string.edit)) {
            DepartmentSheet.edit(d, workers.orEmpty()).show(childFragmentManager, "dept")
        }
        val col = b.content
        col.removeAllViews()
        val head = workers?.firstOrNull { it.id == d.headWorkerId }
        val top = col.listCard()
        top.addRow(
            deptIcon(d.icon), d.label(),
            workers?.let { ws -> getString(R.string.staff_split, ws.size, ws.count { !it.oneTime }, ws.count { it.oneTime }) },
            chevron = false,
        )
        if (head != null) {
            top.addRow(
                R.drawable.ic_person, head.name, getString(R.string.dept_head),
                action = getString(R.string.call), onAction = { AdminUi.call(ctx, head.phone) },
                photo = if (head.hasPhoto) AdminUi.apiUrl(ctx, "admin/workers/${head.id}/photo") else null,
            )
        }
        // A57 Today / Regular work: the department's tasks due today, and its repeating venue work.
        val tabs = col.chipGroup(single = true, top = 16)
        listOf("today" to R.string.today, "regular" to R.string.regular_work).forEach { (k, l) -> tabs.chip(getString(l), k, checked = k == deptTab) }
        val taskBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(taskBox)
        fun tasks() {
            taskBox.removeAllViews()
            taskBox.text(getString(R.string.loading), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { ctx.container.taskApi.tasks(departmentId = d.id, scope = deptTab) }
                taskBox.removeAllViews()
                val list = (r as? ApiResult.Ok)?.value.orEmpty()
                if (list.isEmpty()) taskBox.text(getString(if (deptTab == "today") R.string.no_dept_tasks_today else R.string.no_regular_work), R.style.TextAppearance_EventFlow_Body_Secondary, top = 8)
                else if (deptTab == "regular") {
                    val card = taskBox.listCard(top = 8)
                    list.forEach { t ->
                        card.addRow(
                            if (t.status == "done") R.drawable.ic_check_circle else R.drawable.ic_task_alt, t.title,
                            listOfNotNull(getString(TaskUi.repeatLabel(t.repeat)), t.assigneeName).joinToString(" · "),
                            tone = if (t.status == "done") R.color.ef_status_done else null,
                        ) { AuthSession.push(findNavController(), R.id.task, bundleOf(TaskFragment.ARG_ID to t.id)) }
                    }
                } else list.forEach { t ->
                    taskBox.taskCard(t, showEvent = true, onLong = { changeStatus(t) { tasks() } }) { AuthSession.push(findNavController(), R.id.task, bundleOf(TaskFragment.ARG_ID to t.id)) }
                }
            }
        }
        tabs.onChecked { deptTab = tabs.checkedKey ?: "today"; tasks() }
        tasks()
        b.bottom.root.isVisible = TaskUi.canManage
        b.bottom.main.text = ctx.bilingual(R.string.give_task)
        b.bottom.main.setOnClickListener {
            AuthSession.push(findNavController(), R.id.taskEdit, TaskEditFragment.newArgs(departmentId = d.id, repeat = if (deptTab == "regular") "weekly" else null))
        }
        if (workers != null) {
            col.sectionTitle(getString(R.string.staff))
            if (workers.isEmpty()) col.emptyArt(R.drawable.ill_people, getString(R.string.no_people), top = 8)
            else {
                val list = col.listCard()
                workers.forEach { w ->
                    list.addRow(
                        R.drawable.ic_person, w.name,
                        listOfNotNull(w.jobTitle, getString(if (w.oneTime) R.string.one_time else R.string.full_time)).joinToString(" · "),
                        photo = if (w.hasPhoto) AdminUi.apiUrl(ctx, "admin/workers/${w.id}/photo") else null,
                    ) { AuthSession.push(findNavController(), R.id.workerProfile, bundleOf(WorkerProfileFragment.ARG_ID to w.id)) }
                }
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
        private var deptTab = "today"
    }
}

/** Add / change a department: name, Hindi name, icon, head (from its staff), in use. */
class DepartmentSheet : BottomSheetDialogFragment() {

    private val dept: DepartmentOut? get() = arguments?.getString(ARG_DEPT)?.let { EfJson.decodeFromString(DepartmentOut.serializer(), it) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val ctx = requireContext()
        val scroll = NestedScrollView(ctx)
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpInt(20); setPadding(p, p / 2, p, p)
        }
        scroll.addView(col)
        val d = dept
        col.text(getString(if (d == null) R.string.add_department else R.string.edit_department), R.style.TextAppearance_EventFlow_Title, bottom = 4)
        val name = col.input(getString(R.string.field_dept_name), d?.name)
        val hindi = col.input(getString(R.string.field_dept_name_hi), d?.nameHi)
        col.text(getString(R.string.dept_icon), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
        val icons = col.chipGroup(single = true, required = false)
        DEPT_ICONS.forEach { (key, res) ->
            icons.chip("", key, checked = key == d?.icon).apply {
                setChipIconResource(res)
                isChipIconVisible = true
                chipIconTint = ColorStateList.valueOf(ctx.color(R.color.ef_ink_2))
                textEndPadding = 0f
                textStartPadding = 0f
                contentDescription = key
            }
        }
        val names = requireArguments().getStringArray(ARG_NAMES).orEmpty()
        val ids = requireArguments().getStringArray(ARG_IDS).orEmpty()
        var headGroup: ChipGroup? = null
        if (d != null && ids.isNotEmpty()) {
            col.text(getString(R.string.dept_head), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
            val g = col.chipGroup(single = true, required = false)
            ids.forEachIndexed { i, wid -> g.chip(names.getOrElse(i) { "" }, wid, checked = wid == d.headWorkerId) }
            headGroup = g
        }
        var active = d?.isActive ?: true
        if (d != null) col.switchRow(getString(R.string.dept_active), active, top = 12) { active = it }
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 8, colorRes = R.color.ef_status_stuck)
        error.isVisible = false
        val save = col.button(getString(if (d == null) R.string.add else R.string.save_changes), top = 16) {}
        save.setOnClickListener {
            if (name.value.length < 2) { name.error = getString(R.string.err_name_short); return@setOnClickListener }
            val c = ctx.container
            save.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall {
                    if (d == null) c.adminApi.addDepartment(DepartmentIn(name.value, hindi.value.ifBlank { null }, icons.checkedKey))
                    else c.adminApi.editDepartment(
                        d.id,
                        DepartmentPatch(name = name.value, nameHi = hindi.value, icon = icons.checkedKey, headWorkerId = headGroup?.checkedKey, isActive = active),
                    )
                }
                save.loading = false
                when (r) {
                    is ApiResult.Ok -> { parentFragmentManager.setFragmentResult(RESULT, bundleOf()); dismiss() }
                    is ApiResult.Err -> { error.text = ErrorText.of(ctx, r.error); error.isVisible = true }
                }
            }
        }
        return scroll
    }

    companion object {
        const val RESULT = "dept_changed"
        private const val ARG_DEPT = "dept"
        private const val ARG_IDS = "ids"
        private const val ARG_NAMES = "names"
        fun add() = DepartmentSheet().apply { arguments = bundleOf() }
        fun edit(d: DepartmentOut, staff: List<WorkerOut>) = DepartmentSheet().apply {
            arguments = bundleOf(
                ARG_DEPT to EfJson.encodeToString(d),
                ARG_IDS to staff.map { it.id }.toTypedArray(),
                ARG_NAMES to staff.map { it.name }.toTypedArray(),
            )
        }
    }
}
