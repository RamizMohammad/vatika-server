package `in`.loopax.ramiz.eventflow.feature.admin

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.ui.widget.StatusPillView
import kotlinx.serialization.builtins.ListSerializer
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Labels, pills and small actions shared by the admin screens. */
object AdminUi {

    val EVENT_TYPES = listOf("wedding", "reception", "mehendi", "haldi", "sangeet", "engagement", "birthday", "anniversary", "corporate", "religious", "other")

    @StringRes
    fun eventType(type: String): Int = when (type) {
        "wedding" -> R.string.et_wedding
        "reception" -> R.string.et_reception
        "engagement" -> R.string.et_engagement
        "mehendi" -> R.string.et_mehendi
        "haldi" -> R.string.et_haldi
        "sangeet" -> R.string.et_sangeet
        "birthday" -> R.string.et_birthday
        "anniversary" -> R.string.et_anniversary
        "corporate" -> R.string.et_corporate
        "religious" -> R.string.et_religious
        else -> R.string.et_other
    }

    val CATEGORIES = listOf("space", "catering", "decoration", "rooms", "lighting", "sound", "staff", "extra", "other")

    @StringRes
    fun category(c: String): Int = when (c) {
        "space" -> R.string.cat_space
        "catering" -> R.string.cat_catering
        "decoration" -> R.string.cat_decoration
        "rooms" -> R.string.cat_rooms
        "lighting" -> R.string.cat_lighting
        "sound" -> R.string.cat_sound
        "staff" -> R.string.cat_staff
        "extra" -> R.string.cat_extra
        else -> R.string.cat_other
    }

    @StringRes
    fun payMethod(m: String): Int = when (m) {
        "cash" -> R.string.m_cash
        "upi" -> R.string.m_upi
        "bank" -> R.string.m_bank
        "cheque" -> R.string.m_cheque
        else -> R.string.m_other
    }

    @StringRes
    fun payKind(k: String): Int = when (k) {
        "advance" -> R.string.kind_advance
        "final" -> R.string.kind_final
        "refund" -> R.string.kind_refund
        else -> R.string.kind_installment
    }

    @StringRes
    fun enquiryStatus(s: String): Int = when (s) {
        "called" -> R.string.enq_called
        "visit_planned" -> R.string.enq_visit
        "booked" -> R.string.enq_booked
        "lost" -> R.string.enq_lost
        else -> R.string.enq_new
    }

    @StringRes
    fun source(s: String): Int = when (s) {
        "website" -> R.string.src_website
        "whatsapp" -> R.string.src_whatsapp
        "phone" -> R.string.src_phone
        "walk_in" -> R.string.src_walk_in
        else -> R.string.src_other
    }

    /** Booking status pill: Confirmed green, Tentative gold (with hold days), Completed grey, Cancelled red. */
    fun bookingPill(pill: StatusPillView, status: String, holdUntil: String?, holdExpired: Boolean) {
        val ctx = pill.context
        when (status) {
            "confirmed" -> pill.set(StatusPillView.Status.DONE, R.string.status_confirmed)
            "completed" -> pill.set(StatusPillView.Status.TODO, R.string.status_completed)
            "cancelled" -> pill.set(StatusPillView.Status.STUCK, R.string.status_cancelled)
            else -> {
                if (holdExpired) {
                    pill.set(StatusPillView.Status.TODO, R.string.status_hold_lapsed)
                    return
                }
                val until = Dates.parseInstant(holdUntil)?.let { Dates.local(it).toLocalDate() }
                val days = until?.let { ChronoUnit.DAYS.between(Dates.today(), it).toInt() }
                val text = when {
                    days == null -> ctx.getString(R.string.status_tentative)
                    days <= 0 -> ctx.getString(R.string.hold_ends_today)
                    else -> ctx.getString(R.string.hold_ends_in, days)
                }
                pill.set(StatusPillView.Status.WAITING, text)
            }
        }
    }

    /** "19:00:00" -> 7:00 PM */
    fun time(t: String?): String = Dates.parseTime(t)?.let { Dates.time(it) } ?: ""

    /** "7:00 PM – 2:00 AM" */
    fun timeRange(start: String?, end: String?): String = "${time(start)} – ${time(end)}"

    fun timeRangeInstants(startsAt: String, endsAt: String): String {
        val s = Dates.parseInstant(startsAt) ?: return ""
        val e = Dates.parseInstant(endsAt) ?: return ""
        return "${Dates.time(s)} – ${Dates.time(e)}"
    }

    /** 14–16 Feb 2027, or 14 Feb 2027 for one day. */
    fun dateSpan(start: String?, end: String?): String {
        val s = Dates.parseDate(start) ?: return ""
        val e = Dates.parseDate(end) ?: s
        return when {
            e == s -> Dates.date(s)
            e.month == s.month && e.year == s.year -> "${s.dayOfMonth}–${Dates.date(e)}"
            else -> "${Dates.dayShort(s).substringAfter(", ")} – ${Dates.date(e)}"
        }
    }

    fun days(start: String?, end: String?): Int {
        val s = Dates.parseDate(start) ?: return 1
        val e = Dates.parseDate(end) ?: s
        return (ChronoUnit.DAYS.between(s, e).toInt() + 1).coerceAtLeast(1)
    }

    fun clashes(error: ApiError): List<Clash> = runCatching {
        EfJson.decodeFromJsonElement(ListSerializer(Clash.serializer()), error.extra.getValue("clashes"))
    }.getOrDefault(emptyList())

    fun clashLine(ctx: Context, c: Clash): String =
        ctx.getString(R.string.booked_for, c.bookingTitle, timeRangeInstants(c.startsAt, c.endsAt))

    fun iso(d: LocalDate): String = d.toString()
    fun iso(t: LocalTime): String = "%02d:%02d:00".format(t.hour, t.minute)

    // ---------------------------------------------------------------- actions

    fun call(ctx: Context, phone: String?) {
        if (phone.isNullOrBlank()) return
        open(ctx, Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
    }

    /** Opens a wa.me link from the API, or a chat with the number. */
    fun whatsapp(ctx: Context, url: String?, phone: String? = null) {
        val target = url ?: phone?.let { "https://wa.me/${it.trimStart('+')}" } ?: return
        open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(target)))
    }

    fun open(ctx: Context, intent: Intent) {
        try {
            ctx.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
        }
    }

    /** Full URL for an API path the signed-in image loader can fetch (worker / staff photos). */
    fun apiUrl(ctx: Context, path: String): String =
        ctx.container.api.retrofit.baseUrl().resolve(path)?.toString() ?: path

    @StringRes
    fun personStatus(status: String, expired: Boolean = false): Int = when {
        expired -> R.string.st_ended
        status == "active" -> R.string.st_active
        status == "disabled" -> R.string.st_off
        else -> R.string.st_invited
    }
}
