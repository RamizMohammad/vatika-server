package `in`.loopax.ramiz.eventflow.feature.worker

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.google.android.material.card.MaterialCardView
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskOut
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi.pill
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.text

/** Worker app look: bigger text, 96dp task cards with a big icon, tiles, 'by 5:00 PM'. */
object WorkerUi {

    // Plain vals, not const: R ids are not true constants in AGP 9, and inlining them as const made the
    // Kotlin compiler's constant evaluator crash on incremental builds (Unknown function: STYLE_2).
    @JvmField val STYLE = R.style.TextAppearance_EventFlow_Worker
    @JvmField val STYLE_2 = R.style.TextAppearance_EventFlow_Worker_Secondary
    @JvmField val TITLE = R.style.TextAppearance_EventFlow_Worker_Title

    fun photoUrl(ctx: Context, taskId: String, photoId: String) = AdminUi.apiUrl(ctx, "worker/tasks/$taskId/photos/$photoId")

    /** 'by 5:00 PM' today; 'Sat, 22 Feb · by 5:00 PM' on other days. */
    fun by(ctx: Context, iso: String?): String? {
        val i = TaskUi.instant(iso) ?: return null
        val d = Dates.local(i).toLocalDate()
        val t = ctx.getString(R.string.w_by_time, Dates.time(i))
        return if (d == Dates.today()) t else "${Dates.dayShort(d)} · $t"
    }

    fun line(ctx: Context, w: WorkerTask): String =
        listOfNotNull(w.places.joinToString(", ").ifBlank { null }, by(ctx, w.task.dueAt)).joinToString(" · ")

    @DrawableRes
    fun icon(t: TaskOut): Int = when (t.shownStatus) {
        "done" -> R.drawable.ic_check_circle
        "stuck" -> R.drawable.ic_warning
        "waiting" -> R.drawable.ic_schedule
        else -> R.drawable.ic_task_alt
    }

    fun ViewGroup.bigIcon(@DrawableRes icon: Int, tint: Int, size: Int = 56): ImageView {
        val ctx = context
        val iv = ImageView(ctx)
        iv.setImageResource(icon)
        iv.imageTintList = ColorStateList.valueOf(ctx.color(tint))
        iv.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ctx.color(R.color.ef_accent_tint)) }
        val p = ctx.dpInt(size / 4); iv.setPadding(p, p, p, p)
        addView(iv, LinearLayout.LayoutParams(ctx.dpInt(size), ctx.dpInt(size)).apply { marginEnd = ctx.dpInt(14); gravity = Gravity.CENTER_VERTICAL })
        return iv
    }

    fun ViewGroup.card(top: Int = 12): LinearLayout {
        val ctx = context
        val card = MaterialCardView(ctx)
        addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = ctx.dpInt(top) })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(18); setPadding(p, p, p, p) }
        card.addView(col)
        return col
    }

    /** W07 task card: big icon, name, place and time, one status pill; 'after Stage ready' when waiting; done ones faded. */
    fun ViewGroup.workCard(w: WorkerTask, top: Int = 12, onClick: () -> Unit) {
        val ctx = context
        val t = w.task
        val col = card(top)
        (col.parent as MaterialCardView).setOnClickListener { onClick() }
        (col.parent as MaterialCardView).alpha = if (t.status == "done") 0.6f else 1f
        col.minimumHeight = ctx.dpInt(96)
        val r = col.row()
        r.bigIcon(icon(t), TaskUi.statusColor(t.shownStatus))
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        texts.text(t.title, TITLE)
        line(ctx, w).ifBlank { null }?.let { texts.text(it, STYLE_2, top = 2) }
        texts.pill(t.shownStatus, top = 8)
        when {
            t.shownStatus == "waiting" && t.waitingFor.isNotEmpty() ->
                texts.text(ctx.getString(R.string.after_task, t.waitingFor.joinToString(", ")), STYLE_2, top = 6, colorRes = R.color.ef_status_waiting)
            t.status == "stuck" && !t.stuckReason.isNullOrBlank() ->
                texts.text(t.stuckReason, STYLE_2, top = 6, colorRes = R.color.ef_status_stuck)
            t.late -> texts.text(ctx.getString(R.string.task_late), STYLE_2, top = 6, colorRes = R.color.ef_status_stuck)
        }
    }

    /** A big tile: number on top, word under it ('To do 3'). */
    fun LinearLayout.tile(number: Int, label: CharSequence, color: Int, onClick: () -> Unit) {
        val ctx = context
        val card = MaterialCardView(ctx)
        addView(card, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = ctx.dpInt(10) })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(18); setPadding(p, p, p, p) }
        card.addView(col)
        col.text(number.toString(), R.style.TextAppearance_EventFlow_MetricLarge, colorRes = color)
        col.text(label, STYLE_2)
        card.setOnClickListener { onClick() }
    }

    /** Large row with an icon and text, used on Me and in the stuck confirmation. */
    fun ViewGroup.bigRow(@DrawableRes icon: Int, label: CharSequence, line: CharSequence? = null, top: Int = 10, onClick: (() -> Unit)? = null): TextView {
        val ctx = context
        val col = card(top)
        val r = col.row()
        r.bigIcon(icon, R.color.ef_worker_saffron, size = 48)
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        r.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val main = texts.text(label, TITLE)
        if (!line.isNullOrBlank()) texts.text(line, STYLE_2, top = 2)
        if (onClick != null) (col.parent as MaterialCardView).setOnClickListener { onClick() }
        return main
    }
}
