package `in`.loopax.ramiz.eventflow.feature.admin.hisaab

import `in`.loopax.ramiz.eventflow.core.net.ShareOut
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/* Phase 6 Hisaab (A39-A46). Money is a String, as everywhere in the app. */

@Serializable
data class DayRow(
    val id: String,
    val source: String, // payment | entry
    val direction: String, // in | out
    val category: String,
    val title: String,
    val method: String,
    val amount: String,
    @SerialName("entry_date") val entryDate: String,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("booking_title") val bookingTitle: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val voided: Boolean = false,
    val note: String? = null,
)

@Serializable
data class HisaabOut(
    val start: String,
    val end: String,
    @SerialName("came_in") val cameIn: String,
    @SerialName("went_out") val wentOut: String,
    @SerialName("cash_in_hand") val cashInHand: String,
    @SerialName("customers_to_receive") val customersToReceive: String,
    @SerialName("vendors_to_pay") val vendorsToPay: String,
    @SerialName("staff_to_pay") val staffToPay: String,
    val entries: List<DayRow> = emptyList(),
)

@Serializable
data class EntryIn(
    val direction: String,
    val category: String,
    val amount: String,
    val method: String,
    val reference: String? = null,
    @SerialName("entry_date") val entryDate: String? = null,
    val note: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("vendor_id") val vendorId: String? = null,
    @SerialName("worker_id") val workerId: String? = null,
)

@Serializable
data class EntryOut(
    val id: String,
    val direction: String,
    val category: String,
    val amount: String,
    val method: String,
    val reference: String? = null,
    @SerialName("entry_date") val entryDate: String,
    val note: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("vendor_id") val vendorId: String? = null,
    @SerialName("worker_id") val workerId: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val voided: Boolean = false,
    @SerialName("void_reason") val voidReason: String? = null,
)

@Serializable
data class HVoidIn(val reason: String)

@Serializable
data class DueBooking(
    @SerialName("booking_id") val bookingId: String,
    val ref: String,
    val title: String,
    @SerialName("customer_name") val customerName: String,
    @SerialName("customer_phone") val customerPhone: String? = null,
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    val total: String,
    val received: String,
    val balance: String,
    @SerialName("overdue_days") val overdueDays: Int = 0,
)

@Serializable
data class DuesOut(val total: String, val bookings: Int, @SerialName("due_this_week") val dueThisWeek: String, val rows: List<DueBooking> = emptyList())

@Serializable
data class VendorOut(
    val id: String,
    val name: String,
    val work: String? = null,
    val phone: String? = null,
    val notes: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    val bills: String,
    val paid: String,
    @SerialName("to_pay") val toPay: String,
)

@Serializable
data class VendorIn(val name: String, val work: String? = null, val phone: String? = null, val notes: String? = null)

@Serializable
data class VendorPatch(val name: String? = null, val work: String? = null, val phone: String? = null, val notes: String? = null, @SerialName("is_active") val isActive: Boolean? = null)

@Serializable
data class VendorBillIn(val description: String, val amount: String, @SerialName("bill_date") val billDate: String? = null, @SerialName("booking_id") val bookingId: String? = null)

@Serializable
data class BillRow(
    val id: String,
    @SerialName("bill_date") val billDate: String,
    val description: String,
    val amount: String,
    val unpaid: String,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("booking_title") val bookingTitle: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val voided: Boolean = false,
)

@Serializable
data class LedgerRow(
    val id: String,
    val kind: String, // bill | payment
    @SerialName("entry_date") val entryDate: String,
    val line: String,
    val amount: String,
    val balance: String,
    val method: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val voided: Boolean = false,
)

@Serializable
data class VendorAccountOut(val vendor: VendorOut, val bills: List<BillRow> = emptyList(), val ledger: List<LedgerRow> = emptyList())

@Serializable
data class VendorPayIn(
    val amount: String,
    val method: String,
    val reference: String? = null,
    @SerialName("paid_on") val paidOn: String? = null,
    val note: String? = null,
    @SerialName("bill_ids") val billIds: List<String> = emptyList(),
)

@Serializable
data class VendorPaid(val entry: EntryOut, val vendor: VendorOut, val share: ShareOut)

@Serializable
data class StaffPayRow(
    @SerialName("worker_id") val workerId: String,
    val name: String,
    @SerialName("employment_type") val employmentType: String,
    val department: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    @SerialName("pay_amount") val payAmount: String,
    @SerialName("pay_unit") val payUnit: String,
    val units: Int,
    val earned: String,
    val paid: String,
    val advance: String,
    val due: String,
    @SerialName("paid_till") val paidTill: String? = null,
    @SerialName("booking_title") val bookingTitle: String? = null,
)

@Serializable
data class StaffPayOut(@SerialName("to_pay") val toPay: String, val rows: List<StaffPayRow> = emptyList())

@Serializable
data class StaffPayIn(
    @SerialName("worker_id") val workerId: String,
    val amount: String,
    val kind: String = "pay",
    val method: String,
    val reference: String? = null,
    @SerialName("paid_on") val paidOn: String? = null,
    val note: String? = null,
)

@Serializable
data class Figure(val label: String, val value: String)

@Serializable
data class Bar(val label: String, val value: String, val value2: String? = null)

@Serializable
data class ReportOut(
    val kind: String,
    val title: String,
    val start: String,
    val end: String,
    val figures: List<Figure> = emptyList(),
    val bars: List<Bar> = emptyList(),
    val columns: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList(),
)
