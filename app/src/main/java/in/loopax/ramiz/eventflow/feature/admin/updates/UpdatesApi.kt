package `in`.loopax.ramiz.eventflow.feature.admin.updates

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path

/* Phase 9: A10 Updates and A58-A59 DG and diesel (app/api/routes/admin_updates.py). */

@Serializable
data class UpdateRow(
    val id: String,
    val kind: String,
    val title: String,
    val line: String? = null,
    @SerialName("booking_id") val bookingId: String? = null,
    @SerialName("ref_type") val refType: String? = null,
    @SerialName("ref_id") val refId: String? = null,
    val unread: Boolean = false,
    @SerialName("created_at") val createdAt: String,
)

@Serializable
data class UpdatesOut(val unread: Int = 0, val items: List<UpdateRow> = emptyList())

@Serializable
data class UnreadOut(val unread: Int = 0)

@Serializable
data class DgIn(
    val kind: String,
    @SerialName("entry_date") val entryDate: String? = null,
    @SerialName("meter_start") val meterStart: String? = null,
    @SerialName("meter_end") val meterEnd: String? = null,
    val hours: String? = null,
    val litres: String? = null,
    val amount: String? = null,
    val method: String = "cash",
    val result: String? = null,
    @SerialName("event_id") val eventId: String? = null,
    val note: String? = null,
    @SerialName("tell_owner") val tellOwner: Boolean = false,
)

@Serializable
data class DgRow(
    val id: String,
    val kind: String,
    @SerialName("entry_date") val entryDate: String,
    val hours: String? = null,
    val litres: String? = null,
    val amount: String? = null,
    val result: String? = null,
    @SerialName("event_title") val eventTitle: String? = null,
    @SerialName("booking_title") val bookingTitle: String? = null,
    val note: String? = null,
    @SerialName("by_name") val byName: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val resolved: Boolean = false,
    @SerialName("money_entry_id") val moneyEntryId: String? = null,
)

@Serializable
data class DgPoint(val label: String, val litres: String)

@Serializable
data class DgOut(
    @SerialName("last_test") val lastTest: String? = null,
    @SerialName("last_test_ok") val lastTestOk: Boolean? = null,
    @SerialName("next_test_due") val nextTestDue: String? = null,
    @SerialName("hours_month") val hoursMonth: String = "0",
    @SerialName("litres_month") val litresMonth: String = "0",
    @SerialName("diesel_amount_month") val dieselAmountMonth: String = "0",
    @SerialName("open_problems") val openProblems: Int = 0,
    @SerialName("per_event") val perEvent: List<DgPoint> = emptyList(),
    val log: List<DgRow> = emptyList(),
)

interface UpdatesApi {
    @GET("admin/updates")
    suspend fun updates(): UpdatesOut

    @GET("admin/updates/unread")
    suspend fun unread(): UnreadOut

    @POST("admin/updates/read-all")
    suspend fun readAll(): UpdatesOut

    @POST("admin/updates/{id}/read")
    suspend fun read(@Path("id") id: String): Response<Unit>

    @GET("admin/dg")
    suspend fun dg(): DgOut

    @POST("admin/dg")
    suspend fun addDg(@Body body: DgIn): DgRow

    @Multipart
    @PUT("admin/dg/{id}/photo")
    suspend fun dgPhoto(@Path("id") id: String, @Part file: MultipartBody.Part): DgRow

    @POST("admin/dg/{id}/resolve")
    suspend fun resolve(@Path("id") id: String): DgRow
}
