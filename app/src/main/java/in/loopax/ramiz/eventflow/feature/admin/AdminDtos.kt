package `in`.loopax.ramiz.eventflow.feature.admin

import `in`.loopax.ramiz.eventflow.core.net.ShareOut
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Shapes from app/schemas/bookings.py, venue.py and services/admin_cards.py.
 * Money comes as strings ("18500.00"); read it with Money.parse. Dates are "2027-02-14", times "19:00:00".
 */

// ---------------------------------------------------------------- home (A07-A09)

@Serializable
data class HomeEvent(
    @SerialName("booking_id") val bookingId: String,
    @SerialName("event_id") val eventId: String,
    @SerialName("booking_title") val bookingTitle: String,
    @SerialName("event_title") val eventTitle: String,
    @SerialName("event_type") val eventType: String = "other",
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val guests: Int? = null,
    val spaces: List<String> = emptyList(),
    val status: String = "confirmed",
)

@Serializable
data class NeedsItem(
    val kind: String,
    val title: String,
    @SerialName("booking_id") val bookingId: String? = null,
    val amount: String? = null,
    val `when`: String? = null,
    val count: Int? = null,
)

@Serializable
data class MoneyMonth(
    val received: String,
    @SerialName("to_receive") val toReceive: String,
    val spent: String? = null,
    @SerialName("to_pay") val toPay: String? = null,
)

@Serializable
data class MoneyToday(
    @SerialName("came_in") val cameIn: String,
    @SerialName("cash_in") val cashIn: String,
    @SerialName("went_out") val wentOut: String? = null,
)

@Serializable
data class DueRow(
    @SerialName("booking_id") val bookingId: String,
    val title: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("customer_phone") val customerPhone: String? = null,
    @SerialName("first_date") val firstDate: String,
    val balance: String,
)

@Serializable
data class HomeOut(
    val today: String,
    val month: MoneyMonth? = null,
    @SerialName("today_money") val todayMoney: MoneyToday? = null,
    @SerialName("events_today") val eventsToday: List<HomeEvent> = emptyList(),
    @SerialName("next_event") val nextEvent: HomeEvent? = null,
    val needs: List<NeedsItem> = emptyList(),
    @SerialName("new_enquiries") val newEnquiries: Int = 0,
    @SerialName("upcoming_bookings") val upcomingBookings: Int = 0,
    @SerialName("due_this_week") val dueThisWeek: List<DueRow> = emptyList(),
)

// ---------------------------------------------------------------- venue

@Serializable
data class SpaceOut(
    val id: String,
    val name: String,
    val kind: String,
    val capacity: Int? = null,
    @SerialName("room_count") val roomCount: Int? = null,
    @SerialName("base_price") val basePrice: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
) {
    val isRooms: Boolean get() = kind == "rooms"
}

// ---------------------------------------------------------------- bookings

@Serializable
data class BookingCard(
    val id: String,
    val ref: String,
    val title: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("customer_phone") val customerPhone: String? = null,
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("hold_until") val holdUntil: String? = null,
    @SerialName("hold_expired") val holdExpired: Boolean = false,
    @SerialName("events_count") val eventsCount: Int = 0,
    @SerialName("rooms_count") val roomsCount: Int = 0,
    @SerialName("first_event") val firstEvent: String? = null,
    val spaces: List<String> = emptyList(),
    val total: String? = null,
    val received: String? = null,
    val balance: String? = null,
)

@Serializable
data class ContactOut(
    val id: String,
    val name: String,
    val phone: String,
    @SerialName("is_primary") val isPrimary: Boolean = false,
    @SerialName("last_login_at") val lastLoginAt: String? = null,
)

@Serializable
data class EventSpaceOut(@SerialName("space_id") val spaceId: String, val name: String, val kind: String)

@Serializable
data class EventOut(
    val id: String,
    val title: String,
    @SerialName("event_type") val eventType: String,
    @SerialName("event_date") val eventDate: String,
    @SerialName("start_time") val startTime: String,
    @SerialName("end_time") val endTime: String,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val guests: Int? = null,
    val notes: String? = null,
    val spaces: List<EventSpaceOut> = emptyList(),
)

@Serializable
data class RoomBlockOut(
    val id: String,
    @SerialName("space_id") val spaceId: String,
    @SerialName("space_name") val spaceName: String,
    @SerialName("check_in") val checkIn: String,
    @SerialName("check_out") val checkOut: String,
    val nights: Int,
    val rooms: Int,
    val notes: String? = null,
)

@Serializable
data class BookingDetail(
    val id: String,
    val ref: String,
    val title: String,
    @SerialName("customer_name") val customerName: String,
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("hold_until") val holdUntil: String? = null,
    @SerialName("hold_expired") val holdExpired: Boolean = false,
    val notes: String? = null,
    @SerialName("client_code") val clientCode: String,
    @SerialName("client_code_expires_at") val clientCodeExpiresAt: String,
    @SerialName("show_photos_to_client") val showPhotos: Boolean = true,
    @SerialName("show_payments_to_client") val showPayments: Boolean = true,
    @SerialName("invoice_no") val invoiceNo: String? = null,
    val contacts: List<ContactOut> = emptyList(),
    val events: List<EventOut> = emptyList(),
    val rooms: List<RoomBlockOut> = emptyList(),
) {
    val primary: ContactOut? get() = contacts.firstOrNull { it.isPrimary } ?: contacts.firstOrNull()
}

@Serializable
data class EventIn(
    val title: String,
    @SerialName("event_type") val eventType: String,
    @SerialName("event_date") val eventDate: String,
    @SerialName("start_time") val startTime: String,
    @SerialName("end_time") val endTime: String,
    val guests: Int? = null,
    val notes: String? = null,
    @SerialName("space_ids") val spaceIds: List<String> = emptyList(),
)

@Serializable
data class RoomBlockIn(
    @SerialName("space_id") val spaceId: String,
    @SerialName("check_in") val checkIn: String,
    @SerialName("check_out") val checkOut: String,
    val rooms: Int,
    val notes: String? = null,
)

@Serializable
data class BookingCreateIn(
    val title: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("customer_phone") val customerPhone: String,
    val status: String = "tentative",
    val notes: String? = null,
    val events: List<EventIn> = emptyList(),
    val rooms: List<RoomBlockIn> = emptyList(),
    @SerialName("start_date") val startDate: String? = null,
    @SerialName("end_date") val endDate: String? = null,
    @SerialName("enquiry_id") val enquiryId: String? = null,
)

@Serializable
data class BookingPatchIn(
    val title: String? = null,
    val status: String? = null,
    @SerialName("show_photos_to_client") val showPhotos: Boolean? = null,
    @SerialName("show_payments_to_client") val showPayments: Boolean? = null,
)

@Serializable
data class HoldIn(val days: Int)

@Serializable
data class Clash(
    @SerialName("space_id") val spaceId: String,
    @SerialName("space_name") val spaceName: String,
    @SerialName("booking_id") val bookingId: String,
    @SerialName("booking_ref") val bookingRef: String,
    @SerialName("booking_title") val bookingTitle: String,
    @SerialName("event_title") val eventTitle: String,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val status: String,
)

@Serializable
data class CheckOut(val free: Boolean, val clashes: List<Clash> = emptyList())

@Serializable
data class ClientAccessOut(
    @SerialName("client_code") val clientCode: String,
    @SerialName("valid_until") val validUntil: String,
    val contacts: List<ContactOut> = emptyList(),
    val invite: ShareOut,
)

@Serializable
data class ContactIn(val name: String, val phone: String)

// ---------------------------------------------------------------- calendar

@Serializable
data class SlotOut(
    @SerialName("space_id") val spaceId: String,
    @SerialName("booking_id") val bookingId: String,
    @SerialName("booking_ref") val bookingRef: String,
    @SerialName("booking_title") val bookingTitle: String,
    @SerialName("event_id") val eventId: String,
    @SerialName("event_title") val eventTitle: String,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val status: String,
    @SerialName("hold_until") val holdUntil: String? = null,
)

@Serializable
data class RoomNightBooking(
    @SerialName("booking_id") val bookingId: String,
    val title: String,
    @SerialName("customer_name") val customerName: String,
    val rooms: Int,
)

@Serializable
data class RoomNightOut(
    @SerialName("space_id") val spaceId: String,
    val total: Int,
    val booked: Int,
    val free: Int,
    val bookings: List<RoomNightBooking> = emptyList(),
)

@Serializable
data class DayOut(val date: String, val slots: List<SlotOut> = emptyList(), val rooms: List<RoomNightOut> = emptyList())

@Serializable
data class AvailabilityOut(val start: String, val end: String, val days: List<DayOut> = emptyList())

// ---------------------------------------------------------------- bill

@Serializable
data class LineItemOut(
    val id: String,
    @SerialName("event_id") val eventId: String? = null,
    val category: String,
    val description: String,
    val quantity: String,
    val unit: String? = null,
    @SerialName("unit_price") val unitPrice: String,
    @SerialName("tax_rate") val taxRate: String = "0",
    val amount: String,
    val tax: String = "0",
)

@Serializable
data class BillGroup(
    @SerialName("event_id") val eventId: String? = null,
    val title: String,
    @SerialName("event_date") val eventDate: String? = null,
    val items: List<LineItemOut> = emptyList(),
    val subtotal: String,
)

@Serializable
data class PaymentOut(
    val id: String,
    val kind: String,
    val amount: String,
    val method: String,
    val reference: String? = null,
    @SerialName("paid_on") val paidOn: String,
    val note: String? = null,
    @SerialName("receipt_no") val receiptNo: String,
    val voided: Boolean = false,
    @SerialName("void_reason") val voidReason: String? = null,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class Totals(
    val subtotal: String,
    @SerialName("tax_total") val taxTotal: String,
    val discount: String,
    val total: String,
    val received: String,
    val balance: String,
)

@Serializable
data class BillOut(
    @SerialName("booking_id") val bookingId: String,
    val ref: String,
    val title: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("invoice_no") val invoiceNo: String? = null,
    @SerialName("gst_enabled") val gstEnabled: Boolean = false,
    val groups: List<BillGroup> = emptyList(),
    val totals: Totals,
    val payments: List<PaymentOut> = emptyList(),
)

@Serializable
data class LineItemIn(
    @SerialName("event_id") val eventId: String? = null,
    val category: String,
    val description: String,
    val quantity: String,
    val unit: String? = null,
    @SerialName("unit_price") val unitPrice: String,
    @SerialName("tax_rate") val taxRate: String? = null,
)

@Serializable
data class DiscountIn(@SerialName("discount_amount") val discountAmount: String)

@Serializable
data class PaymentIn(
    val amount: String,
    val kind: String,
    val method: String,
    val reference: String? = null,
    @SerialName("paid_on") val paidOn: String? = null,
    val note: String? = null,
)

@Serializable
data class PaymentCreated(val payment: PaymentOut, val totals: Totals, val overpaid: Boolean = false, val receipt: ShareOut)

@Serializable
data class VoidIn(val reason: String)

// ---------------------------------------------------------------- enquiries

@Serializable
data class NoteOut(val id: String, val text: String, @SerialName("author_name") val authorName: String? = null, @SerialName("created_at") val createdAt: String)

@Serializable
data class EnquiryOut(
    val id: String,
    val source: String,
    val status: String,
    val name: String,
    val phone: String,
    val email: String? = null,
    val occasion: String? = null,
    @SerialName("event_date") val eventDate: String? = null,
    val guests: Int? = null,
    @SerialName("space_pref") val spacePref: String? = null,
    val message: String? = null,
    @SerialName("lost_reason") val lostReason: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("created_at") val createdAt: String,
    val notes: List<NoteOut> = emptyList(),
    @SerialName("free_spaces") val freeSpaces: List<String> = emptyList(),
    @SerialName("booked_spaces") val bookedSpaces: List<String> = emptyList(),
    @SerialName("whatsapp_url") val whatsappUrl: String? = null,
)

@Serializable
data class EnquiryIn(
    val source: String,
    val name: String,
    val phone: String,
    val occasion: String? = null,
    @SerialName("event_date") val eventDate: String? = null,
    val guests: Int? = null,
    @SerialName("space_pref") val spacePref: String? = null,
    val message: String? = null,
)

@Serializable
data class EnquiryPatchIn(val status: String? = null, @SerialName("lost_reason") val lostReason: String? = null)

@Serializable
data class NoteIn(val text: String)

@Serializable
data class EnquirySummary(val new: Int = 0, val called: Int = 0, @SerialName("visit_planned") val visitPlanned: Int = 0, val booked: Int = 0, val lost: Int = 0)
