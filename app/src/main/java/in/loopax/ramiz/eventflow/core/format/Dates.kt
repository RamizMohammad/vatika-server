package `in`.loopax.ramiz.eventflow.core.format

import `in`.loopax.ramiz.eventflow.core.i18n.Language
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale

/**
 * Dates and times as people read them: '22 Feb 2027', 'Sat, 22 Feb', '7:30 PM'.
 * Times are shown in the venue's time zone (Asia/Kolkata unless the venue says otherwise).
 */
object Dates {
    var zone: ZoneId = ZoneId.of("Asia/Kolkata")

    private fun locale(): Locale = if (Language.isHindi()) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")

    fun parseInstant(iso: String?): Instant? = iso?.let {
        try {
            OffsetDateTime.parse(it).toInstant()
        } catch (_: DateTimeParseException) {
            runCatching { Instant.parse(it) }.getOrNull()
        }
    }

    fun parseDate(iso: String?): LocalDate? = iso?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    fun parseTime(iso: String?): LocalTime? = iso?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

    fun local(instant: Instant): ZonedDateTime = instant.atZone(zone)

    /** 22 Feb 2027 */
    fun date(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("d MMM yyyy", locale()))
    fun date(i: Instant): String = date(local(i).toLocalDate())

    /** Sat, 22 Feb */
    fun dayShort(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEE, d MMM", locale()))

    /** Saturday, 22 February */
    fun dayLong(d: LocalDate): String = d.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", locale()))

    /** 7:30 PM */
    fun time(t: LocalTime): String = t.format(DateTimeFormatter.ofPattern("h:mm a", locale()))
    fun time(i: Instant): String = time(local(i).toLocalTime())

    /** 22 Feb, 7:30 PM */
    fun dateTime(i: Instant): String = local(i).format(DateTimeFormatter.ofPattern("d MMM, h:mm a", locale()))

    fun today(): LocalDate = LocalDate.now(zone)

    /** '5 minutes ago', '2 days ago' (English and Hindi). */
    fun ago(i: Instant, now: Instant = Instant.now()): String {
        val d = Duration.between(i, now)
        val hi = Language.isHindi()
        return when {
            d.toMinutes() < 1 -> if (hi) "अभी" else "just now"
            d.toMinutes() < 60 -> d.toMinutes().let { if (hi) "$it मिनट पहले" else "$it minute${if (it == 1L) "" else "s"} ago" }
            d.toHours() < 24 -> d.toHours().let { if (hi) "$it घंटे पहले" else "$it hour${if (it == 1L) "" else "s"} ago" }
            d.toDays() < 30 -> d.toDays().let { if (hi) "$it दिन पहले" else "$it day${if (it == 1L) "" else "s"} ago" }
            else -> date(i)
        }
    }
}
