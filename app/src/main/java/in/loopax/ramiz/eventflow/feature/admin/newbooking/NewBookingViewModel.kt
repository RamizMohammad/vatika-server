package `in`.loopax.ramiz.eventflow.feature.admin.newbooking

import androidx.lifecycle.ViewModel
import `in`.loopax.ramiz.eventflow.feature.admin.EventIn
import `in`.loopax.ramiz.eventflow.feature.admin.RoomBlockIn
import `in`.loopax.ramiz.eventflow.feature.admin.SpaceOut
import java.time.LocalDate

/**
 * The draft for A15-A18, kept by the activity so the four steps share it and Back keeps what was typed.
 * Nothing is sent until 'Save booking' on the review step.
 */
class NewBookingViewModel : ViewModel() {
    var title = ""
    var customerName = ""
    var phone = ""
    var notes = ""
    var status = "tentative"
    val events = mutableListOf<EventIn>()
    val rooms = mutableListOf<RoomBlockIn>()
    var enquiryId: String? = null
    var presetDate: LocalDate? = null
    var presetType: String? = null
    var presetGuests: Int? = null
    var spaces: List<SpaceOut> = emptyList()

    fun reset() {
        title = ""
        customerName = ""
        phone = ""
        notes = ""
        status = "tentative"
        events.clear()
        rooms.clear()
        enquiryId = null
        presetDate = null
        presetType = null
        presetGuests = null
    }

    /** First date across events and rooms, for the 'Book rooms' defaults. */
    fun firstDate(): LocalDate? =
        (events.mapNotNull { runCatching { LocalDate.parse(it.eventDate) }.getOrNull() } +
            rooms.mapNotNull { runCatching { LocalDate.parse(it.checkIn) }.getOrNull() }).minOrNull() ?: presetDate
}
