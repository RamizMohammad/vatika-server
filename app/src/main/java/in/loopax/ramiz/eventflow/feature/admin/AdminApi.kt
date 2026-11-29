package `in`.loopax.ramiz.eventflow.feature.admin

import `in`.loopax.ramiz.eventflow.core.net.ShareOut
import `in`.loopax.ramiz.eventflow.feature.auth.AdminMeOut
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

/** Admin-mode API used by Phase 4 screens (home, bookings, calendar, bill, payments, enquiries). */
interface AdminApi {
    @GET("admin/home")
    suspend fun home(): HomeOut

    @GET("admin/spaces")
    suspend fun spaces(): List<SpaceOut>

    // ---- bookings
    @GET("admin/bookings/cards")
    suspend fun bookingCards(@Query("status") status: String? = null): List<BookingCard>

    @POST("admin/bookings")
    suspend fun createBooking(@Body body: BookingCreateIn): BookingDetail

    @GET("admin/bookings/{id}")
    suspend fun booking(@Path("id") id: String): BookingDetail

    @PATCH("admin/bookings/{id}")
    suspend fun editBooking(@Path("id") id: String, @Body body: BookingPatchIn): BookingDetail

    @POST("admin/bookings/{id}/hold")
    suspend fun extendHold(@Path("id") id: String, @Body body: HoldIn): BookingDetail

    @POST("admin/bookings/{id}/events")
    suspend fun addEvent(@Path("id") id: String, @Body body: EventIn): BookingDetail

    @PATCH("admin/bookings/{id}/events/{eventId}")
    suspend fun editEvent(@Path("id") id: String, @Path("eventId") eventId: String, @Body body: EventIn): BookingDetail

    @DELETE("admin/bookings/{id}/events/{eventId}")
    suspend fun deleteEvent(@Path("id") id: String, @Path("eventId") eventId: String): BookingDetail

    @POST("admin/bookings/{id}/rooms")
    suspend fun addRooms(@Path("id") id: String, @Body body: RoomBlockIn): BookingDetail

    @DELETE("admin/bookings/{id}/rooms/{blockId}")
    suspend fun deleteRooms(@Path("id") id: String, @Path("blockId") blockId: String): BookingDetail

    // ---- family app (A26)
    @GET("admin/bookings/{id}/client-access")
    suspend fun clientAccess(@Path("id") id: String): ClientAccessOut

    @POST("admin/bookings/{id}/contacts")
    suspend fun addContact(@Path("id") id: String, @Body body: ContactIn): ClientAccessOut

    @DELETE("admin/bookings/{id}/contacts/{contactId}")
    suspend fun removeContact(@Path("id") id: String, @Path("contactId") contactId: String): ClientAccessOut

    @POST("admin/bookings/{id}/client-code/new")
    suspend fun newClientCode(@Path("id") id: String): ClientAccessOut

    // ---- calendar
    @GET("admin/availability")
    suspend fun availability(@Query("start") start: String, @Query("end") end: String): AvailabilityOut

    @GET("admin/availability/check")
    suspend fun check(
        @Query("event_date") date: String,
        @Query("start_time") start: String,
        @Query("end_time") end: String,
        @Query("space_ids") spaceIds: List<String>,
        @Query("exclude_booking_id") excludeBookingId: String? = null,
    ): CheckOut

    // ---- bill and payments
    @GET("admin/bookings/{id}/bill")
    suspend fun bill(@Path("id") id: String): BillOut

    @POST("admin/bookings/{id}/items")
    suspend fun addItem(@Path("id") id: String, @Body body: LineItemIn): LineItemOut

    @PATCH("admin/bookings/{id}/items/{itemId}")
    suspend fun editItem(@Path("id") id: String, @Path("itemId") itemId: String, @Body body: LineItemIn): LineItemOut

    @DELETE("admin/bookings/{id}/items/{itemId}")
    suspend fun deleteItem(@Path("id") id: String, @Path("itemId") itemId: String): Response<Unit>

    @PUT("admin/bookings/{id}/discount")
    suspend fun setDiscount(@Path("id") id: String, @Body body: DiscountIn): BillOut

    @POST("admin/bookings/{id}/payments")
    suspend fun addPayment(@Path("id") id: String, @Body body: PaymentIn): PaymentCreated

    @POST("admin/bookings/{id}/payments/{paymentId}/void")
    suspend fun voidPayment(@Path("id") id: String, @Path("paymentId") paymentId: String, @Body body: VoidIn): BillOut

    @GET("admin/bookings/{id}/share/{kind}")
    suspend fun share(@Path("id") id: String, @Path("kind") kind: String, @Query("payment_id") paymentId: String? = null): ShareOut

    // ---- enquiries
    @GET("admin/enquiries/summary")
    suspend fun enquirySummary(): EnquirySummary

    @GET("admin/enquiries")
    suspend fun enquiries(@Query("status") status: String? = null, @Query("q") q: String? = null, @Query("limit") limit: Int = 100): List<EnquiryOut>

    @POST("admin/enquiries")
    suspend fun addEnquiry(@Body body: EnquiryIn): EnquiryOut

    @GET("admin/enquiries/{id}")
    suspend fun enquiry(@Path("id") id: String): EnquiryOut

    @PATCH("admin/enquiries/{id}")
    suspend fun editEnquiry(@Path("id") id: String, @Body body: EnquiryPatchIn): EnquiryOut

    @POST("admin/enquiries/{id}/notes")
    suspend fun addNote(@Path("id") id: String, @Body body: NoteIn): EnquiryOut

    // ---- Phase 5: people
    @GET("admin/workers")
    suspend fun workers(@Query("employment_type") type: String? = null, @Query("department_id") departmentId: String? = null, @Query("include_ended") includeEnded: Boolean = false): List<WorkerOut>

    @POST("admin/workers")
    suspend fun addWorker(@Body body: WorkerCreate): WorkerCreated

    @GET("admin/workers/{id}")
    suspend fun worker(@Path("id") id: String): WorkerOut

    @PATCH("admin/workers/{id}")
    suspend fun editWorker(@Path("id") id: String, @Body body: WorkerPatch): WorkerOut

    @GET("admin/workers/{id}/invite")
    suspend fun workerInvite(@Path("id") id: String): ShareOut

    @POST("admin/workers/{id}/new-code")
    suspend fun newWorkerCode(@Path("id") id: String): WorkerCreated

    @GET("admin/staff")
    suspend fun staff(): List<StaffOut>

    @POST("admin/staff")
    suspend fun inviteStaff(@Body body: StaffInvite): StaffInvited

    @PATCH("admin/staff/{id}")
    suspend fun editStaff(@Path("id") id: String, @Body body: StaffPatch): StaffOut

    @POST("admin/staff/{id}/invite")
    suspend fun staffInvite(@Path("id") id: String): ShareOut

    // ---- Phase 5: venue
    @GET("admin/departments")
    suspend fun departments(): List<DepartmentOut>

    @POST("admin/departments")
    suspend fun addDepartment(@Body body: DepartmentIn): DepartmentOut

    @PATCH("admin/departments/{id}")
    suspend fun editDepartment(@Path("id") id: String, @Body body: DepartmentPatch): DepartmentOut

    @POST("admin/spaces")
    suspend fun addSpace(@Body body: SpaceIn): SpaceOut

    @PATCH("admin/spaces/{id}")
    suspend fun editSpace(@Path("id") id: String, @Body body: SpacePatch): SpaceOut

    @GET("admin/settings/permissions")
    suspend fun permissions(): PermissionsOut

    @PUT("admin/settings/permissions")
    suspend fun setPermissions(@Body body: RolePermissions): PermissionsOut

    @GET("admin/settings/venue")
    suspend fun venueSettings(): VenueSettings

    @PUT("admin/settings/venue")
    suspend fun setVenueSettings(@Body body: VenueSettings): VenueSettings

    @GET("admin/venue")
    suspend fun venueProfile(): VenueProfileOut

    @PATCH("admin/venue")
    suspend fun editVenueProfile(@Body body: VenueProfilePatch): VenueProfileOut

    // ---- Phase 5: me
    @PATCH("admin/me")
    suspend fun editMe(@Body body: MePatch): AdminMeOut

    @POST("admin/me/password")
    suspend fun changePassword(@Body body: PasswordIn): Response<Unit>

    @GET("admin/me/devices")
    suspend fun myDevices(): List<DeviceOut>

    @POST("admin/me/sign-out-others")
    suspend fun signOutOthers(): Response<Unit>

    @GET("admin/help")
    suspend fun help(): HelpOut
}
