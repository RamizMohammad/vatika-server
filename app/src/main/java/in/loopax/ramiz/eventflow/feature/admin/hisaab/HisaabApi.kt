package `in`.loopax.ramiz.eventflow.feature.admin.hisaab

import `in`.loopax.ramiz.eventflow.core.net.ShareOut
import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/** Phase 6 Hisaab and reports. */
interface HisaabApi {
    @GET("admin/hisaab/summary")
    suspend fun summary(@Query("day") day: String?, @Query("period") period: String): HisaabOut

    @POST("admin/hisaab/entries")
    suspend fun addEntry(@Body body: EntryIn): EntryOut

    @POST("admin/hisaab/entries/{id}/void")
    suspend fun voidEntry(@Path("id") id: String, @Body body: HVoidIn): EntryOut

    @Multipart
    @PUT("admin/hisaab/entries/{id}/photo")
    suspend fun entryPhoto(@Path("id") id: String, @Part file: MultipartBody.Part): EntryOut

    @GET("admin/hisaab/dues")
    suspend fun dues(): DuesOut

    @GET("admin/hisaab/vendors")
    suspend fun vendors(): List<VendorOut>

    @POST("admin/hisaab/vendors")
    suspend fun addVendor(@Body body: VendorIn): VendorOut

    @GET("admin/hisaab/vendors/{id}")
    suspend fun vendor(@Path("id") id: String): VendorAccountOut

    @PATCH("admin/hisaab/vendors/{id}")
    suspend fun editVendor(@Path("id") id: String, @Body body: VendorPatch): VendorOut

    @POST("admin/hisaab/vendors/{id}/bills")
    suspend fun addBill(@Path("id") id: String, @Body body: VendorBillIn): VendorAccountOut

    @POST("admin/hisaab/vendors/{id}/bills/{billId}/void")
    suspend fun voidBill(@Path("id") id: String, @Path("billId") billId: String, @Body body: HVoidIn): VendorAccountOut

    @Multipart
    @PUT("admin/hisaab/vendors/{id}/bills/{billId}/photo")
    suspend fun billPhoto(@Path("id") id: String, @Path("billId") billId: String, @Part file: MultipartBody.Part): VendorAccountOut

    @POST("admin/hisaab/vendors/{id}/payments")
    suspend fun payVendor(@Path("id") id: String, @Body body: VendorPayIn): VendorPaid

    @GET("admin/hisaab/staff")
    suspend fun staff(@Query("employment_type") type: String? = null): StaffPayOut

    @POST("admin/hisaab/staff")
    suspend fun payStaff(@Body body: StaffPayIn): EntryOut

    @GET("admin/hisaab/staff/{workerId}/share")
    suspend fun staffShare(@Path("workerId") workerId: String, @Query("entry_id") entryId: String): ShareOut

    @GET("admin/reports/{kind}")
    suspend fun report(@Path("kind") kind: String, @Query("start") start: String, @Query("end") end: String): ReportOut

    @GET("admin/reports/{kind}/share")
    suspend fun reportShare(@Path("kind") kind: String, @Query("start") start: String, @Query("end") end: String): ShareOut
}
