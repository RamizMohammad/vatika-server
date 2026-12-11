package `in`.loopax.ramiz.eventflow.feature.client

import `in`.loopax.ramiz.eventflow.feature.admin.PaymentOut
import `in`.loopax.ramiz.eventflow.feature.admin.Totals
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/* Phase 9 family app (C02-C09): app/api/routes/client_app.py and client_me.py. */

@Serializable
data class Venue(
    val name: String,
    val phone: String? = null,
    @SerialName("phone_label") val phoneLabel: String = "",
    val address: String? = null,
    @SerialName("map_url") val mapUrl: String? = null,
)

@Serializable
data class CEvent(
    val id: String,
    val title: String,
    @SerialName("event_type") val eventType: String,
    @SerialName("starts_at") val startsAt: String,
    @SerialName("ends_at") val endsAt: String,
    val spaces: List<String> = emptyList(),
    val guests: Int? = null,
    val ready: Int = 0,
    @SerialName("has_tasks") val hasTasks: Boolean = false,
)

@Serializable
data class CPhoto(
    val id: String,
    @SerialName("event_id") val eventId: String? = null,
    val caption: String,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class Area(
    val name: String,
    val status: String,
    val ready: Int = 0,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("photo_id") val photoId: String? = null,
)

@Serializable
data class ClientHome(
    val title: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    val ready: Int = 0,
    @SerialName("has_tasks") val hasTasks: Boolean = false,
    @SerialName("doing_line") val doingLine: String? = null,
    val events: List<CEvent> = emptyList(),
    val photos: List<CPhoto> = emptyList(),
    @SerialName("show_photos") val showPhotos: Boolean = true,
    @SerialName("show_payments") val showPayments: Boolean = true,
    val venue: Venue,
    val unread: Int = 0,
)

@Serializable
data class PlanItem(val at: String, val title: String, val done: Boolean = false)

@Serializable
data class CEventDetail(val event: CEvent, val plan: List<PlanItem> = emptyList(), val notes: String? = null, val venue: Venue)

@Serializable
data class ProgressOut(val ready: Int = 0, @SerialName("has_tasks") val hasTasks: Boolean = false, val areas: List<Area> = emptyList())

@Serializable
data class DayItem(
    val at: String,
    val title: String,
    @SerialName("event_id") val eventId: String,
    @SerialName("event_type") val eventType: String,
    @SerialName("is_event") val isEvent: Boolean,
)

@Serializable
data class Day(val day: String, val items: List<DayItem> = emptyList())

@Serializable
data class CUpdate(
    val id: String,
    val kind: String,
    val title: String,
    val line: String? = null,
    @SerialName("ref_type") val refType: String? = null,
    @SerialName("ref_id") val refId: String? = null,
    val unread: Boolean = false,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class FamilyContact(val name: String, @SerialName("is_primary") val isPrimary: Boolean = false, @SerialName("is_me") val isMe: Boolean = false)

@Serializable
data class ClientBill(
    val totals: Totals,
    val payments: List<PaymentOut> = emptyList(),
    @SerialName("invoice_url") val invoiceUrl: String,
    @SerialName("receipt_urls") val receiptUrls: Map<String, String> = emptyMap(),
)

interface ClientApi {
    @GET("client/home")
    suspend fun home(): ClientHome

    @GET("client/events/{id}")
    suspend fun event(@Path("id") id: String): CEventDetail

    @GET("client/progress")
    suspend fun progress(@Query("event_id") eventId: String? = null): ProgressOut

    @GET("client/photos")
    suspend fun photos(@Query("event_id") eventId: String? = null): List<CPhoto>

    @GET("client/days")
    suspend fun days(): List<Day>

    @GET("client/updates")
    suspend fun updates(): List<CUpdate>

    @POST("client/updates/read-all")
    suspend fun readAll(): Response<Unit>

    @GET("client/family")
    suspend fun family(): List<FamilyContact>

    @GET("client/bill")
    suspend fun bill(): ClientBill
}
