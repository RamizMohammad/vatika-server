package `in`.loopax.ramiz.eventflow.feature.admin.events

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import coil.load
import coil.transform.CircleCropTransformation
import com.google.android.material.card.MaterialCardView
import `in`.loopax.ramiz.eventflow.ui.widget.EfDialog
import com.google.android.material.progressindicator.LinearProgressIndicator
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.StatusPillView
import kotlinx.coroutines.launch
import java.time.Instant

/** Shared look for events and tasks: status pills, readiness bars, event cards, task cards, quick status change. */
object TaskUi {

    val canManage: Boolean get() = AdminSession.can("tasks.manage")

    val STATUSES = listOf("todo", "doing", "waiting", "stuck", "done")

    fun pillStatus(s: String): StatusPillView.Status = when (s) {
        "done" -> StatusPillView.Status.DONE
        "doing" -> StatusPillView.Status.DOING
        "waiting" -> StatusPillView.Status.WAITING
        "stuck" -> StatusPillView.Status.STUCK
        else -> StatusPillView.Status.TODO
    }

    @StringRes
    fun statusLabel(s: String): Int = when (s) {
        "done" -> R.string.task_done
        "doing" -> R.string.task_doing
        "waiting" -> R.string.task_waiting
        "stuck" -> R.string.task_stuck
        else -> R.string.task_todo
    }

    fun statusColor(s: String): Int = pillStatus(s).dot

    @DrawableRes
    fun hero(eventType: String): Int = when (eventType) {
        "wedding", "engagement", "sagai" -> R.drawable.hero_mandap
        "reception", "birthday", "anniversary", "corporate" -> R.drawable.hero_stage
        else -> R.drawable.hero_lawn
    }

    @StringRes
    fun repeatLabel(r: String?): Int = when (r) {
        "daily" -> R.string.repeat_daily
        "weekly" -> R.string.repeat_weekly
        "before_event" -> R.string.repeat_before_event
        else -> R.string.repeat_once
    }

    fun instant(iso: String?): Instant? = Dates.parseInstant(iso)

    /** '5:00 PM' today, 'Sat, 22 Feb · 5:00 PM' on other days. */
    fun due(iso: String?): String {
        val i = instant(iso) ?: return ""
        val d = Dates.local(i).toLocalDate()
        return if (d == Dates.today()) Dates.time(i) else "${Dates.dayShort(d)} · ${Dates.time(i)}"
    }

    /** 'Sat 15 Feb · 7:00 PM – 2:00 AM · Wedding Lawn · 1,200 guests'. */
    fun whenLine(ctx: Context, startsAt: String, endsAt: String, spaces: List<String>, guests: Int?): String {
        val s = instant(startsAt)
        return listOfNotNull(
            s?.let { Dates.dayShort(Dates.local(it).toLocalDate()) },
            AdminUi.timeRangeInstants(startsAt, endsAt),
            spaces.joinToString(", ").ifBlank { null },
            guests?.let { ctx.getString(R.string.n_guests, "%,d".format(it)) },
        ).joinToString(" · ")
    }

    fun personUrl(ctx: Context, workerId: String) = AdminUi.apiUrl(ctx, "admin/workers/$workerId/photo")

    fun photoUrl(ctx: Context, taskId: String, photoId: String) = AdminUi.apiUrl(ctx, "admin/tasks/$taskId/photos/$photoId")

    fun ViewGroup.pill(status: String, top: Int = 0): StatusPillView {
        val p = StatusPillView(context)
        p.set(pillStatus(status), statusLabel(status))
        addView(p, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpInt(top) })
        return p
    }

    /** A flat 6 dp bar with fully rounded ends (radius = half the thickness), no gap, no end dot. */
    fun ViewGroup.bar(percent: Int, top: Int = 8, color: Int? = null): LinearProgressIndicator {
        val bar = LinearProgressIndicator(context)
        bar.max = 100
        bar.trackThickness = context.dpInt(6)
        bar.trackCornerRadius = context.dpInt(3)
        bar.indicatorTrackGapSize = 0
        bar.trackStopIndicatorSize = 0
        bar.progress = percent.coerceIn(0, 100)
        bar.setIndicatorColor(color?.let { context.color(it) } ?: VenueTheme.current.primary)
        bar.trackColor = context.color(R.color.ef_hairline)
        addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpInt(top) })
        return bar
    }

    /**
     * Label on the left, value on the right (tabular figures), the bar right under them, all on the same
     * left and right edges. Use this wherever a bar has words next to it.
     */
    fun ViewGroup.progressRow(
        label: CharSequence,
        value: CharSequence?,
        percent: Int,
        top: Int = 0,
        color: Int? = null,
        valueColor: Int? = null,
        @androidx.annotation.StyleRes labelStyle: Int = R.style.TextAppearance_EventFlow_Label,
    ): LinearProgressIndicator {
        val ctx = context
        val r = row(top)
        r.addView(TextView(ctx).apply {
            setTextAppearance(labelStyle); text = label; maxLines = 2
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = ctx.dpInt(12) })
        if (!value.isNullOrBlank()) r.addView(TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_Label_Secondary); text = value; fontFeatureSettings = "tnum"
            gravity = Gravity.END
            valueColor?.let { setTextColor(ctx.color(it)) }
        })
        return bar(percent, top = 6, color = color)
    }

    private fun dot(ctx: Context, color: Int) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(ctx.color(color))
        val s = ctx.dpInt(8)
        setSize(s, s)
    }

    /** 'Done 18 · Doing 4 · Stuck 1' with coloured dots; [all] shows every status, even at zero. */
    fun ViewGroup.counts(c: Counts, all: Boolean = false, top: Int = 8) {
        val ctx = context
        val r = `in`.loopax.ramiz.eventflow.ui.widget.FlowRow(ctx, ctx.dpInt(16), ctx.dpInt(6))
        addView(r, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpInt(top) })
        listOf("done" to c.done, "doing" to c.doing, "waiting" to c.waiting, "stuck" to c.stuck, "todo" to c.todo)
            .filter { all || it.second > 0 || it.first == "done" }
            .forEach { (s, n) ->
                val t = TextView(ctx)
                t.setTextAppearance(R.style.TextAppearance_EventFlow_Label_Secondary)
                t.text = ctx.getString(R.string.count_of, ctx.getString(statusLabel(s)), n)
                t.setCompoundDrawablesRelativeWithIntrinsicBounds(dot(ctx, statusColor(s)), null, null, null)
                t.compoundDrawablePadding = ctx.dpInt(6)
                t.fontFeatureSettings = "tnum"
                t.maxLines = 1
                r.addView(t, ViewGroup.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
    }

    private fun ViewGroup.card(top: Int): MaterialCardView {
        val card = MaterialCardView(context)
        addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = context.dpInt(top) })
        return card
    }

    /** A27 event card: photo strip, event and booking, when and where, readiness bar and counts. */
    fun ViewGroup.eventCard(e: EventCard, top: Int = 12, onClick: () -> Unit) {
        val ctx = context
        val card = card(top)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(col)
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageResource(hero(e.eventType)); importantForAccessibility = ImageView.IMPORTANT_FOR_ACCESSIBILITY_NO }
        col.addView(img, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dpInt(88)))
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(16); setPadding(p, p * 3 / 4, p, p) }
        col.addView(body)
        val head = body.row()
        val name = TextView(ctx).apply { setTextAppearance(R.style.TextAppearance_EventFlow_Title); text = e.title.ifBlank { ctx.getString(AdminUi.eventType(e.eventType)) } }
        head.addView(name, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (e.bookingStatus == "tentative") head.pill("waiting").setText(R.string.status_tentative)
        body.text(e.bookingTitle, R.style.TextAppearance_EventFlow_LabelLarge, top = 2)
        body.text(whenLine(ctx, e.startsAt, e.endsAt, e.spaces, e.guests), R.style.TextAppearance_EventFlow_Body_Secondary, top = 2)
        if (e.counts.total == 0) {
            body.text(ctx.getString(R.string.no_tasks_yet), R.style.TextAppearance_EventFlow_Label_Secondary, top = 10)
        } else {
            body.progressRow(
                ctx.getString(R.string.ready_pct, e.counts.ready), if (e.counts.late > 0) ctx.getString(R.string.n_late, e.counts.late) else null,
                e.counts.ready, top = 12, color = if (e.counts.stuck > 0) R.color.ef_status_waiting else R.color.ef_status_done,
                valueColor = R.color.ef_status_stuck, labelStyle = R.style.TextAppearance_EventFlow_LabelLarge,
            )
            body.counts(e.counts)
        }
        card.setOnClickListener { onClick() }
    }

    /** A31 task card: title + pill, department · person · due, 'After: …' when waiting, the reason in red when stuck. */
    fun ViewGroup.taskCard(t: TaskOut, top: Int = 8, showEvent: Boolean = false, onLong: (() -> Unit)? = null, onClick: () -> Unit) {
        val ctx = context
        val card = card(top)
        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(14); setPadding(p, p, p, p) }
        card.addView(body)
        val head = body.row()
        val title = TextView(ctx).apply { setTextAppearance(R.style.TextAppearance_EventFlow_LabelLarge); text = t.title }
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = ctx.dpInt(8) })
        head.pill(t.shownStatus)
        val meta = body.row(top = 6)
        if (t.assigneeId != null) {
            val face = ImageView(ctx)
            val s = ctx.dpInt(22)
            meta.addView(face, LinearLayout.LayoutParams(s, s).apply { marginEnd = ctx.dpInt(6) })
            face.setImageResource(R.drawable.ic_person)
            face.imageTintList = ColorStateList.valueOf(ctx.color(R.color.ef_ink_3))
            if (t.assigneeHasPhoto) face.load(personUrl(ctx, t.assigneeId)) {
                transformations(CircleCropTransformation())
                listener(onSuccess = { _, _ -> face.imageTintList = null })
            }
        }
        val line = listOfNotNull(
            if (showEvent) t.eventTitle?.let { e -> listOfNotNull(e, t.bookingTitle).joinToString(", ") } else null,
            t.departmentName,
            t.assigneeName?.let { n -> if (t.helperNames.isEmpty()) n else "$n +${t.helperNames.size}" } ?: ctx.getString(R.string.no_one_yet),
            due(t.dueAt).ifBlank { null },
        ).joinToString(" · ")
        meta.addView(TextView(ctx).apply { setTextAppearance(R.style.TextAppearance_EventFlow_Label_Secondary); text = line }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (t.photoRequired || t.photos > 0) {
            meta.addView(TextView(ctx).apply {
                setTextAppearance(R.style.TextAppearance_EventFlow_Label_Secondary)
                text = if (t.photos > 0) "${t.photos}" else ""
                setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_photo_camera, 0, 0, 0)
                compoundDrawableTintList = ColorStateList.valueOf(ctx.color(R.color.ef_ink_3))
                compoundDrawablePadding = ctx.dpInt(2)
            })
        }
        when {
            t.shownStatus == "waiting" && t.waitingFor.isNotEmpty() ->
                body.text(ctx.getString(R.string.after_task, t.waitingFor.joinToString(", ")), R.style.TextAppearance_EventFlow_Label, top = 6, colorRes = R.color.ef_status_waiting)
            t.status == "stuck" && !t.stuckReason.isNullOrBlank() ->
                body.text(t.stuckReason, R.style.TextAppearance_EventFlow_Label, top = 6, colorRes = R.color.ef_status_stuck)
            t.late -> body.text(ctx.getString(R.string.task_late), R.style.TextAppearance_EventFlow_Label, top = 6, colorRes = R.color.ef_status_stuck)
        }
        card.setOnClickListener { onClick() }
        if (onLong != null) card.setOnLongClickListener { onLong(); true }
    }

    /** Quick status change (long press, or the task screen): To do, Doing, Stuck (asks why), Done. */
    fun Fragment.changeStatus(t: TaskOut, onDone: (TaskDetail) -> Unit) {
        if (!canManage) return
        val ctx = requireContext()
        val options = listOf("todo", "doing", "stuck", "done").filter { it != t.status }
        EfDialog(ctx)
            .setTitle(t.title)
            .setItems(options.map { ctx.getString(R.string.mark_as, ctx.getString(statusLabel(it))) }.toTypedArray()) { _, which ->
                val s = options[which]
                if (s == "stuck") markStuck(t, onDone) else send(t.id, StatusIn(s), onDone)
            }
            .show()
    }

    fun Fragment.markStuck(t: TaskOut, onDone: (TaskDetail) -> Unit) {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
        val reason = box.input(ctx.getString(R.string.stuck_why), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        val dialog = EfDialog(ctx).setTitle(R.string.mark_stuck).setView(box)
            .setNegativeButton(R.string.action_keep, null).setPositiveButton(R.string.mark_stuck, null).show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (reason.value.length < 3) { reason.error = ctx.getString(R.string.stuck_why); return@setOnClickListener }
            dialog.dismiss()
            send(t.id, StatusIn("stuck", reason.value), onDone)
        }
    }

    private fun Fragment.send(id: String, body: StatusIn, onDone: (TaskDetail) -> Unit) {
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { ctx.container.taskApi.setStatus(id, body) }) {
                is ApiResult.Ok -> onDone(r.value)
                is ApiResult.Err -> view?.showError(r.error)
            }
        }
    }

    /** A small round photo (or person icon) of [size] dp. */
    fun ViewGroup.face(url: String?, size: Int = 40): ImageView {
        val ctx = context
        val iv = ImageView(ctx)
        iv.setImageResource(R.drawable.ic_person)
        iv.imageTintList = ColorStateList.valueOf(ctx.color(R.color.ef_ink_3))
        iv.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ctx.color(R.color.ef_status_todo_bg)) }
        val pad = ctx.dpInt(size / 5); iv.setPadding(pad, pad, pad, pad)
        if (url != null) iv.load(url) {
            transformations(CircleCropTransformation())
            listener(onSuccess = { _, _ -> iv.imageTintList = null; iv.setPadding(0, 0, 0, 0) })
        }
        addView(iv, LinearLayout.LayoutParams(ctx.dpInt(size), ctx.dpInt(size)).apply { gravity = Gravity.CENTER_VERTICAL })
        return iv
    }

    fun hide(v: android.view.View, on: Boolean) { v.isVisible = on }
}
