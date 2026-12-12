package `in`.loopax.ramiz.eventflow.feature.worker

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import coil.load
import coil.transform.CircleCropTransformation
import com.google.android.material.card.MaterialCardView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ImageBytes
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.pill
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.STYLE
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.STYLE_2
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.TITLE
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.bigIcon
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.bigRow
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.card
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.tile
import `in`.loopax.ramiz.eventflow.feature.worker.WorkerUi.workCard
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import java.io.File
import java.time.Instant

private fun Fragment.openTask(id: String) = AuthSession.push(findNavController(), R.id.workerTask, bundleOf(WorkerTaskFragment.ARG_ID to id))

private fun Fragment.firstName(): String =
    requireContext().container.sessions.current()?.name?.trim()?.split(" ")?.firstOrNull().orEmpty()

/** Tab screens: no top bar, worker look, big page title. */
private fun FragmentSimpleListBinding.workerTab(title: CharSequence?) {
    VenueTheme.setLook(Look.WORKER)
    bar.root.isVisible = false
    tabBar.root.isVisible = false
    if (title != null) content.text(title, R.style.TextAppearance_EventFlow_Headline, bottom = 8)
}

/** W06 Home: Namaste, the next task with one big button, To do / Done tiles, today's event, call manager. */
class WorkerHomeFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.workerApi.home() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(h: WorkerHome) {
        val ctx = requireContext()
        b.content.removeAllViews()
        b.workerTab(getString(R.string.w_namaste, firstName()))
        val col = b.content
        val next = h.next
        if (next == null) {
            col.emptyArt(R.drawable.ill_tasks, getString(R.string.w_no_work), getString(R.string.w_no_work_line))
        } else {
            val t = next.task
            val hero = col.card(top = 8)
            (hero.parent as MaterialCardView).setOnClickListener { openTask(t.id) }
            val r = hero.row()
            r.bigIcon(WorkerUi.icon(t), TaskUi.statusColor(t.shownStatus), size = 64)
            val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            r.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            texts.text(getString(R.string.w_next_work), STYLE_2)
            texts.text(t.title, TITLE)
            WorkerUi.line(ctx, next).ifBlank { null }?.let { texts.text(it, STYLE_2, top = 2) }
            if (t.shownStatus == "waiting") hero.text(getString(R.string.after_task, t.waitingFor.joinToString(", ")), STYLE, top = 10, colorRes = R.color.ef_status_waiting)
            val btn = hero.button(ctx.bilingual(if (t.status == "doing") R.string.w_done else R.string.w_start), top = 16) {}
            btn.minimumHeight = ctx.dpInt(64)
            btn.isEnabled = t.shownStatus != "waiting"
            btn.setOnClickListener {
                if (t.status == "doing") openTask(t.id)
                else {
                    btn.loading = true
                    viewLifecycleOwner.lifecycleScope.launch {
                        val res = apiCall { ctx.container.workerApi.setStatus(t.id, WorkerStatusIn("doing")) }
                        btn.loading = false
                        when (res) {
                            is ApiResult.Ok -> openTask(t.id)
                            is ApiResult.Err -> b.root.showError(res.error)
                        }
                    }
                }
            }
        }
        val tiles = col.row(top = 16)
        tiles.tile(h.todo, getString(R.string.w_left), R.color.ef_worker_saffron) { AuthSession.go(findNavController(), R.id.myWork) }
        tiles.tile(h.done, getString(R.string.w_finished), R.color.ef_status_done) { AuthSession.go(findNavController(), R.id.myWork) }
        h.events.forEach { e ->
            val time = TaskUi.instant(e.startsAt)?.let(Dates::time)
            col.bigRow(R.drawable.ic_celebration, listOfNotNull(e.bookingTitle, time).joinToString(" · "), listOfNotNull(e.title, e.spaces.joinToString(", ").ifBlank { null }).joinToString(" · "), top = 12)
        }
        h.manager?.let { m ->
            if (m.phone != null) col.bigRow(R.drawable.ic_call, getString(R.string.w_call_manager), m.name, top = 12) { AdminUi.call(ctx, m.phone) }
        }
    }
}

/** W07 My work: Today / Tomorrow, big cards, done ones faded at the end. */
class MyWorkFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.workerApi.tasks(day) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(list: List<WorkerTask>) {
        b.content.removeAllViews()
        b.workerTab(getString(R.string.w_tab_work))
        val col = b.content
        val chips = col.chipGroup(single = true, top = 4)
        listOf("today" to R.string.today, "tomorrow" to R.string.w_tomorrow).forEach { (k, l) -> chips.chip(getString(l), k, checked = k == day).minimumHeight = requireContext().dpInt(48) }
        chips.onChecked { day = chips.checkedKey ?: "today"; load() }
        if (list.isEmpty()) { col.emptyArt(R.drawable.ill_tasks, getString(R.string.w_no_work), getString(R.string.w_no_work_line)); return }
        list.forEach { w -> col.workCard(w) { openTask(w.task.id) } }
    }

    companion object {
        private var day = "today"
    }
}

/** W08 Task: name, place, time, helpers, the manager's note and photo; Start → Done; I am stuck. */
class WorkerTaskFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        b.bar.setUp(this, getString(R.string.w_task))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.workerApi.task(id) }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(d: WorkerTaskDetail) {
        val ctx = requireContext()
        val t = d.task
        b.bar.setUp(this, t.eventTitle ?: getString(R.string.w_task), t.bookingTitle)
        val col = b.content
        col.removeAllViews()
        col.text(t.title, R.style.TextAppearance_EventFlow_Headline)
        col.pill(t.shownStatus, top = 8)

        val info = col.card()
        fun infoRow(icon: Int, value: String, top: Int) {
            val r = info.row(top = top)
            r.bigIcon(icon, R.color.ef_worker_saffron, size = 44)
            r.addView(android.widget.TextView(ctx).apply { setTextAppearance(STYLE); text = value }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        var first = true
        fun add(icon: Int, value: String?) { if (!value.isNullOrBlank()) { infoRow(icon, value, if (first) 0 else 12); first = false } }
        add(R.drawable.ic_meeting_room, d.places.joinToString(", ").ifBlank { t.departmentName })
        add(R.drawable.ic_schedule, WorkerUi.by(ctx, t.dueAt))
        val me = ctx.container.sessions.current()?.name
        val others = (listOfNotNull(t.assigneeName) + t.helperNames).filter { it != me }
        if (others.isNotEmpty()) add(R.drawable.ic_groups, getString(R.string.w_with, others.joinToString(", ")))
        if (first) info.text(getString(R.string.w_no_details), STYLE_2)

        when {
            t.shownStatus == "waiting" -> col.card().text(getString(R.string.w_wait_for, t.waitingFor.joinToString(", ")), STYLE, colorRes = R.color.ef_status_waiting)
            t.status == "stuck" -> col.card().text(getString(R.string.w_you_said_stuck, t.stuckReason.orEmpty()), STYLE, colorRes = R.color.ef_status_stuck)
        }

        val notes = listOfNotNull(t.notes?.takeIf { it.isNotBlank() }) + d.managerNotes
        val managerPhotos = d.photos.filter { it.fromManager }
        if (notes.isNotEmpty() || managerPhotos.isNotEmpty()) {
            val n = col.card()
            n.text(getString(R.string.w_from_manager), STYLE_2)
            notes.forEach { n.text(it, STYLE, top = 6) }
            managerPhotos.forEach { p ->
                val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                n.addView(iv, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, ctx.dpInt(180)).apply { topMargin = ctx.dpInt(10) })
                iv.load(WorkerUi.photoUrl(ctx, t.id, p.id)) { placeholder(R.color.ef_skeleton) }
            }
        }

        val mine = d.photos.filter { !it.fromManager }
        if (t.photoRequired || mine.isNotEmpty()) {
            val p = col.card()
            p.text(getString(if (mine.isEmpty()) R.string.w_photo_needed else R.string.w_photos_n, mine.size), STYLE)
            if (t.status != "done") p.button(ctx.bilingual(R.string.w_take_photos), BrandButton.Role.OUTLINE, R.drawable.ic_photo_camera, top = 10) {
                AuthSession.push(findNavController(), R.id.workerPhotos, bundleOf(WorkerPhotosFragment.ARG_ID to t.id))
            }
        }

        if (t.status != "done") col.button(ctx.bilingual(R.string.w_stuck_button), BrandButton.Role.OUTLINE, R.drawable.ic_warning, top = 16) {
            AuthSession.push(findNavController(), R.id.workerStuck, bundleOf(WorkerStuckFragment.ARG_ID to t.id))
        }

        b.bottom.root.isVisible = t.status != "done"
        b.bottom.main.minimumHeight = ctx.dpInt(64)
        b.bottom.main.isEnabled = t.shownStatus != "waiting"
        val starting = t.status != "doing"
        b.bottom.main.text = ctx.bilingual(if (starting) (if (t.status == "stuck") R.string.w_start_again else R.string.w_start) else R.string.w_done)
        b.bottom.main.setOnClickListener {
            if (!starting && t.photoRequired && mine.isEmpty()) {
                AuthSession.push(findNavController(), R.id.workerPhotos, bundleOf(WorkerPhotosFragment.ARG_ID to t.id, WorkerPhotosFragment.ARG_THEN_DONE to true))
                return@setOnClickListener
            }
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { ctx.container.workerApi.setStatus(t.id, WorkerStatusIn(if (starting) "doing" else "done")) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> if (starting) show(r.value) else WorkerDoneFragment.open(this@WorkerTaskFragment, r.value)
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}

/** W09 Show your work: three big photo slots (camera), retake, then Send (and finish when asked). */
class WorkerPhotosFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private val thenDone: Boolean get() = requireArguments().getBoolean(ARG_THEN_DONE)
    private var detail: WorkerTaskDetail? = null
    private var shot: Uri? = null

    private val askCamera = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) takeNow() else b.root.showError(getString(R.string.w_camera_needed)) }
    private val take = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok -> val u = shot; if (ok && u != null) upload(u) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        b.bar.setUp(this, getString(R.string.w_show_work))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.workerApi.task(id) }) {
                is ApiResult.Ok -> { detail = r.value; show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun takeNow() {
        val ctx = requireContext()
        val dir = File(ctx.cacheDir, "photos").apply { mkdirs() }
        val f = File(dir, "task-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
        shot = uri
        take.launch(uri)
    }

    private fun camera() {
        if (ContextCompat.checkSelfPermission(requireContext(), Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) takeNow()
        else askCamera.launch(Manifest.permission.CAMERA)
    }

    private fun upload(uri: Uri) {
        val ctx = requireContext()
        b.state.showLoading()
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { ctx.container.workerApi.addPhoto(id, ImageBytes.part(ImageBytes.fromUri(ctx, uri))) }
            b.state.showContent()
            when (r) {
                is ApiResult.Ok -> { detail = r.value; show(r.value) }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    private fun show(d: WorkerTaskDetail) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        col.text(d.task.title, TITLE)
        col.text(getString(R.string.w_photo_line), STYLE_2, top = 4)
        val mine = d.photos.filter { it.mine }
        val slots = col.row(top = 16)
        for (i in 0 until 3) {
            val p = mine.getOrNull(i)
            val card = MaterialCardView(ctx)
            slots.addView(card, LinearLayout.LayoutParams(0, ctx.dpInt(132), 1f).apply { if (i < 2) marginEnd = ctx.dpInt(10) })
            val frame = FrameLayout(ctx)
            card.addView(frame)
            if (p != null) {
                val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                frame.addView(iv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                iv.load(WorkerUi.photoUrl(ctx, d.task.id, p.id)) { placeholder(R.color.ef_skeleton) }
                val redo = ImageView(ctx).apply {
                    setImageResource(R.drawable.ic_refresh); contentDescription = getString(R.string.w_retake)
                    setBackgroundResource(R.drawable.bg_icon_circle); val pad = ctx.dpInt(6); setPadding(pad, pad, pad, pad)
                }
                frame.addView(redo, FrameLayout.LayoutParams(ctx.dpInt(36), ctx.dpInt(36), Gravity.END or Gravity.TOP).apply { setMargins(0, ctx.dpInt(6), ctx.dpInt(6), 0) })
                card.setOnClickListener { retake(p.id) }
            } else {
                val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
                frame.addView(box, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
                val icon = ImageView(ctx).apply { setImageResource(R.drawable.ic_photo_camera); imageTintList = android.content.res.ColorStateList.valueOf(ctx.color(R.color.ef_worker_saffron)) }
                box.addView(icon, LinearLayout.LayoutParams(ctx.dpInt(40), ctx.dpInt(40)))
                box.text(getString(R.string.click), STYLE_2, top = 4).gravity = Gravity.CENTER
                card.setOnClickListener { camera() }
            }
        }
        b.bottom.root.isVisible = true
        b.bottom.main.minimumHeight = ctx.dpInt(64)
        b.bottom.main.text = ctx.bilingual(if (thenDone) R.string.w_send_and_done else R.string.w_send)
        b.bottom.main.isEnabled = mine.isNotEmpty()
        b.bottom.main.setOnClickListener {
            if (!thenDone) { findNavController().navigateUp(); return@setOnClickListener }
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { ctx.container.workerApi.setStatus(id, WorkerStatusIn("done")) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> WorkerDoneFragment.open(this@WorkerPhotosFragment, r.value)
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
    }

    private fun retake(photoId: String) {
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { ctx.container.workerApi.deletePhoto(id, photoId) }) {
                is ApiResult.Ok -> { detail = r.value; show(r.value); camera() }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
        const val ARG_THEN_DONE = "then_done"
    }
}

/** W10 Well done: big tick, the task name, the next task with 'Start next', Go home. */
class WorkerDoneFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.workerTab(null)
        val ctx = requireContext()
        val a = requireArguments()
        val col = b.content
        col.gravity = Gravity.CENTER_HORIZONTAL
        val tick = ImageView(ctx).apply {
            setImageResource(R.drawable.ic_check_circle)
            imageTintList = android.content.res.ColorStateList.valueOf(ctx.color(R.color.ef_status_done))
            background = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(ctx.color(R.color.ef_status_done_bg)) }
            val p = ctx.dpInt(22); setPadding(p, p, p, p)
            alpha = 0f; scaleX = 0.8f; scaleY = 0.8f
        }
        col.addView(tick, LinearLayout.LayoutParams(ctx.dpInt(120), ctx.dpInt(120)).apply { topMargin = ctx.dpInt(48); gravity = Gravity.CENTER_HORIZONTAL })
        tick.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).start()
        col.text(getString(R.string.w_well_done, firstName()), R.style.TextAppearance_EventFlow_Headline, top = 20).gravity = Gravity.CENTER
        col.text(getString(R.string.w_is_done, a.getString(ARG_TITLE).orEmpty()), STYLE_2, top = 6).gravity = Gravity.CENTER
        val nextId = a.getString(ARG_NEXT_ID)
        if (nextId != null) {
            val n = col.card(top = 28)
            n.text(getString(R.string.w_next_line, a.getString(ARG_NEXT_TITLE).orEmpty()), TITLE)
            a.getString(ARG_NEXT_LINE)?.takeIf { it.isNotBlank() }?.let { n.text(it, STYLE_2, top = 2) }
            n.button(ctx.bilingual(R.string.w_start_next), top = 14) {
                AuthSession.go(findNavController(), R.id.workerHome)
                AuthSession.push(findNavController(), R.id.workerTask, bundleOf(WorkerTaskFragment.ARG_ID to nextId))
            }.minimumHeight = ctx.dpInt(64)
        }
        col.button(ctx.bilingual(R.string.w_go_home), BrandButton.Role.TEXT, top = 16) { AuthSession.go(findNavController(), R.id.workerHome) }
    }

    companion object {
        private const val ARG_TITLE = "title"
        private const val ARG_NEXT_ID = "next_id"
        private const val ARG_NEXT_TITLE = "next_title"
        private const val ARG_NEXT_LINE = "next_line"

        fun open(from: Fragment, d: WorkerTaskDetail) {
            val n = d.next
            AuthSession.go(from.findNavController(), R.id.workerDone, bundleOf(
                ARG_TITLE to d.task.title,
                ARG_NEXT_ID to n?.task?.id,
                ARG_NEXT_TITLE to n?.task?.title,
                ARG_NEXT_LINE to n?.let { WorkerUi.line(from.requireContext(), it) },
            ))
        }
    }
}

/** W11 I am stuck: five big problem tiles, an optional line, Tell manager; then 'He will call you' with Call. */
class WorkerStuckFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!
    private var problem: String? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        b.bar.setUp(this, getString(R.string.w_stuck_title))
        b.state.showContent()
        ask()
    }

    private fun ask() {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        col.text(getString(R.string.w_what_problem), R.style.TextAppearance_EventFlow_Headline)
        val tiles = mutableListOf<MaterialCardView>()
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(grid)
        var line: LinearLayout? = null
        PROBLEMS.forEachIndexed { i, (key, label, icon) ->
            if (i % 2 == 0) line = grid.row(top = 10)
            val card = MaterialCardView(ctx)
            line!!.addView(card, LinearLayout.LayoutParams(0, ctx.dpInt(120), 1f).apply { if (i % 2 == 0) marginEnd = ctx.dpInt(10) })
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; val p = ctx.dpInt(10); setPadding(p, p, p, p) }
            card.addView(box)
            box.bigIcon(icon, R.color.ef_worker_saffron, size = 48).let { (it.layoutParams as LinearLayout.LayoutParams).apply { marginEnd = 0; gravity = Gravity.CENTER_HORIZONTAL } }
            box.text(getString(label), STYLE, top = 6).gravity = Gravity.CENTER
            card.strokeWidth = ctx.dpInt(2)
            card.strokeColor = ctx.color(R.color.ef_hairline)
            card.setOnClickListener {
                problem = key
                tiles.forEach { t -> t.strokeColor = ctx.color(R.color.ef_hairline) }
                card.strokeColor = ctx.color(R.color.ef_worker_saffron)
                b.bottom.main.isEnabled = true
            }
            tiles += card
            if (i == PROBLEMS.lastIndex && i % 2 == 0) line!!.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        }
        val more = col.input(getString(R.string.w_say_more), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, top = 16)
        b.bottom.root.isVisible = true
        b.bottom.main.minimumHeight = ctx.dpInt(64)
        b.bottom.main.text = ctx.bilingual(R.string.w_tell_manager)
        b.bottom.main.isEnabled = false
        b.bottom.main.setOnClickListener {
            val p = problem ?: return@setOnClickListener
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { ctx.container.workerApi.stuck(id, StuckIn(p, more.value.ifBlank { null })) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> told(r.value.manager)
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
    }

    private fun told(m: Contact?) {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.text(if (m != null) getString(R.string.w_manager_told, m.name) else getString(R.string.w_manager_told_any), R.style.TextAppearance_EventFlow_Headline, top = 32).gravity = Gravity.CENTER
        col.text(getString(R.string.w_will_call), STYLE_2, top = 8).gravity = Gravity.CENTER
        if (m?.phone != null) col.button(ctx.bilingual(R.string.call), icon = R.drawable.ic_call, top = 28) { AdminUi.call(ctx, m.phone) }.minimumHeight = ctx.dpInt(64)
        b.bottom.root.isVisible = false
        col.button(ctx.bilingual(R.string.w_go_home), BrandButton.Role.TEXT, top = 12) { AuthSession.go(findNavController(), R.id.workerHome) }
    }

    companion object {
        const val ARG_ID = "id"
        private val PROBLEMS = listOf(
            Triple("material", R.string.w_p_material, R.drawable.ic_category),
            Triple("people", R.string.w_p_people, R.drawable.ic_groups),
            Triple("broken", R.string.w_p_broken, R.drawable.ic_engineering),
            Triple("place", R.string.w_p_place, R.drawable.ic_meeting_room),
            Triple("other", R.string.w_p_other, R.drawable.ic_more_horiz),
        )
    }
}

/** W12 Alerts: new task, time changed, note from the manager, photo approved; new ones with a saffron dot. */
class WorkerAlertsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.workerApi.alerts() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(list: List<AlertOut>) {
        val ctx = requireContext()
        val prefs = ctx.container.prefs
        val seen = prefs.workerAlertsSeenAt?.let { runCatching { Instant.parse(it) }.getOrNull() }
        b.content.removeAllViews()
        b.workerTab(getString(R.string.w_tab_alerts))
        val col = b.content
        if (list.isEmpty()) { col.emptyArt(R.drawable.ill_bell, getString(R.string.w_no_alerts)); return }
        list.forEach { a ->
            val at = TaskUi.instant(a.createdAt)
            val fresh = seen == null || (at != null && at > seen)
            val (icon, line) = when (a.kind) {
                "new_task" -> R.drawable.ic_task_alt to getString(R.string.w_a_new, a.taskTitle)
                "changed" -> R.drawable.ic_schedule to getString(R.string.w_a_time, a.taskTitle, TaskUi.due(a.text).ifBlank { "—" })
                "reopened" -> R.drawable.ic_refresh to getString(R.string.w_a_reopened, a.taskTitle)
                "photo_ok" -> R.drawable.ic_verified to getString(R.string.w_a_photo_ok, a.taskTitle)
                else -> R.drawable.ic_sticky_note_2 to getString(R.string.w_a_note, a.taskTitle)
            }
            val main = col.bigRow(icon, line, listOfNotNull(if (a.kind == "note") a.text else null, at?.let { Dates.ago(it) }).joinToString(" · "), top = 10) {
                AuthSession.push(findNavController(), R.id.workerTask, bundleOf(WorkerTaskFragment.ARG_ID to a.taskId))
            }
            if (fresh) {
                val dot = android.graphics.drawable.GradientDrawable().apply { shape = android.graphics.drawable.GradientDrawable.OVAL; setColor(ctx.color(R.color.ef_worker_saffron)); setSize(ctx.dpInt(10), ctx.dpInt(10)) }
                main.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, dot, null)
                main.compoundDrawablePadding = ctx.dpInt(8)
            }
        }
        list.firstOrNull()?.createdAt?.let { prefs.workerAlertsSeenAt = TaskUi.instant(it)?.toString() }
    }
}

/** W13 Me: photo, name, team, code, language, change PIN, call my manager; one-time: days worked and pay; sign out. */
class WorkerMeFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.authFlowApi.workerMe() }) {
                is ApiResult.Ok -> { show(r.value); b.state.showContent() }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(me: `in`.loopax.ramiz.eventflow.feature.auth.WorkerMeOut) {
        val ctx = requireContext()
        b.content.removeAllViews()
        b.workerTab(null)
        val col = b.content
        val photo = ImageView(ctx).apply { setImageResource(R.drawable.char_worker) }
        col.addView(photo, LinearLayout.LayoutParams(ctx.dpInt(120), ctx.dpInt(120)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = ctx.dpInt(16) })
        if (me.hasPhoto) photo.load(AdminUi.apiUrl(ctx, "worker/me/photo")) { transformations(CircleCropTransformation()); placeholder(R.drawable.char_worker) }
        col.text(me.name, R.style.TextAppearance_EventFlow_Headline, top = 12).gravity = Gravity.CENTER
        col.text(listOfNotNull(me.departmentName ?: me.jobTitle, getString(if (me.isOneTime) R.string.one_time else R.string.full_time)).joinToString(" · "), STYLE_2, top = 2).gravity = Gravity.CENTER
        val code = col.card(top = 16)
        code.text(getString(R.string.w_my_code), STYLE_2).gravity = Gravity.CENTER
        code.text(me.code, R.style.TextAppearance_EventFlow_MetricLarge, top = 2).gravity = Gravity.CENTER

        if (me.isOneTime) {
            val pay = me.earned?.let { Money.inr(it) }
            col.bigRow(R.drawable.ic_payments, getString(R.string.w_days_worked, me.daysWorked) + (pay?.let { " · $it" } ?: ""), null, top = 12)
            Dates.parseInstant(me.validUntil)?.let { col.bigRow(R.drawable.ic_calendar_month, getString(R.string.code_works_till, Dates.dateTime(it)), null) }
        }
        col.bigRow(R.drawable.ic_translate, getString(R.string.change_language), if (Language.isHindi()) "हिन्दी" else "English", top = 12) {
            Language.set(if (Language.isHindi()) Language.ENGLISH else Language.HINDI)
        }
        col.bigRow(R.drawable.ic_key, getString(R.string.w_change_pin)) { AuthSession.push(findNavController(), R.id.workerSetPin) }
        if (me.managerPhone != null) col.bigRow(R.drawable.ic_call, getString(R.string.w_call_manager), me.managerName) { AdminUi.call(ctx, me.managerPhone) }
        col.bigRow(R.drawable.ic_lock, getString(R.string.link_privacy)) {
            AdminUi.open(ctx, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(`in`.loopax.ramiz.eventflow.core.Links.PRIVACY)))
        }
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
