package `in`.loopax.ramiz.eventflow.feature.client

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.CircularProgressIndicator
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.events.TaskUi
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.ui.motion.Motion
import `in`.loopax.ramiz.eventflow.ui.motion.countUp
import `in`.loopax.ramiz.eventflow.ui.motion.kenBurns
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Family app look: photo-led heroes with a soft gradient, thin rings, gold accents. */
object ClientUi {

    fun photoUrl(ctx: Context, id: String) = AdminUi.apiUrl(ctx, "client/photos/$id")

    fun dates(start: String?, end: String?): String {
        val s = Dates.parseDate(start) ?: return ""
        val e = Dates.parseDate(end)
        return if (e == null || e == s) Dates.date(s) else "${s.dayOfMonth}–${Dates.date(e)}"
    }

    /** '12 days to go', 'Tomorrow', 'Today', or null after the celebration. */
    fun countdown(ctx: Context, start: String?, end: String?): String? {
        val s = Dates.parseDate(start) ?: return null
        val e = Dates.parseDate(end) ?: s
        val today = Dates.today()
        val days = ChronoUnit.DAYS.between(today, s)
        return when {
            days > 1 -> ctx.getString(R.string.c_days_to_go, days.toInt())
            days == 1L -> ctx.getString(R.string.c_tomorrow)
            !today.isAfter(e) -> ctx.getString(R.string.c_today)
            else -> null
        }
    }

    fun whenLine(e: CEvent): String {
        val s = TaskUi.instant(e.startsAt)
        return listOfNotNull(
            s?.let { Dates.dayShort(Dates.local(it).toLocalDate()) },
            AdminUi.timeRangeInstants(e.startsAt, e.endsAt),
            e.spaces.joinToString(", ").ifBlank { null },
        ).joinToString(" · ")
    }

    fun day(d: String): LocalDate? = Dates.parseDate(d)

    /** Full-width photo with a dark gradient and white text at the bottom. */
    fun ViewGroup.hero(@DrawableRes image: Int, title: CharSequence, line: CharSequence?, gold: CharSequence? = null, height: Int = 260, top: Int = 0) {
        val ctx = context
        val card = MaterialCardView(ctx)
        card.strokeWidth = 0
        addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ctx.dpInt(height)).apply { topMargin = ctx.dpInt(top) })
        val frame = FrameLayout(ctx)
        card.addView(frame)
        // The photo breathes with a slow zoom, like a film still.
        frame.addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageResource(image); kenBurns() }, FrameLayout.LayoutParams(-1, -1))
        frame.addView(android.view.View(ctx).apply { setBackgroundResource(R.drawable.scrim_bottom) }, FrameLayout.LayoutParams(-1, -1))
        // The words sit on a panel of smoky glass floating over the photo.
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpInt(16); setPadding(p, ctx.dpInt(14), p, ctx.dpInt(14))
            background = `in`.loopax.ramiz.eventflow.ui.widget.Glass.dark(ctx, 20f)
        }
        frame.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply {
            val m = ctx.dpInt(12); setMargins(m, m, m, m)
        })
        col.text(title, R.style.TextAppearance_EventFlow_Headline).setTextColor(ctx.color(R.color.ef_on_primary))
        if (!line.isNullOrBlank()) col.text(line, R.style.TextAppearance_EventFlow_Body, top = 2).setTextColor(ctx.color(R.color.ef_on_primary))
        if (!gold.isNullOrBlank()) col.text(gold, R.style.TextAppearance_EventFlow_Title, top = 6).setTextColor(ctx.color(R.color.ef_gold))
    }

    /** A thin ring with the percent in the middle. */
    fun ViewGroup.ring(percent: Int, size: Int = 112): FrameLayout {
        val ctx = context
        val box = FrameLayout(ctx)
        val thick = if (size >= 120) 8 else 6
        val ring = CircularProgressIndicator(ctx).apply {
            isIndeterminate = false; max = 100; indicatorSize = ctx.dpInt(size); trackThickness = ctx.dpInt(thick)
            indicatorInset = 0; indicatorTrackGapSize = 0; trackCornerRadius = ctx.dpInt(thick / 2)
            setIndicatorColor(ctx.color(R.color.ef_gold)); trackColor = ctx.color(R.color.ef_hairline)
            progress = if (Motion.enabled) 0 else percent.coerceIn(0, 100)
        }
        box.addView(ring, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        // The gold ring fills to its value once it is on screen.
        if (Motion.enabled) ring.postDelayed({ ring.setProgressCompat(percent.coerceIn(0, 100), true) }, 250)
        // The number scales with the ring so '100%' always fits inside it.
        box.addView(TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_MetricLarge); text = "$percent%"; gravity = Gravity.CENTER
            countUp(percent.toLong(), durationMs = 1000) { "$it%" }
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, (size / 4.2f).coerceIn(16f, 34f)); fontFeatureSettings = "tnum"; maxLines = 1
        }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        addView(box, LinearLayout.LayoutParams(ctx.dpInt(size), ctx.dpInt(size)))
        return box
    }

    /** Small gold dot for unread rows. */
    fun goldDot(ctx: Context) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(ctx.color(R.color.ef_gold)); setSize(ctx.dpInt(8), ctx.dpInt(8))
    }
}
