package `in`.loopax.ramiz.eventflow.feature.auth

import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part

/** app/api/routes/auth_admin.py, auth_worker.py, auth_client.py and the /me routes (admin/me, worker/me, client/me). */
interface AuthFlowApi {
    // ---- admin (owner, manager, accountant)
    @POST("auth/admin/otp/request")
    suspend fun adminOtp(@Body body: AdminOtpRequest): OtpSentOut

    @POST("auth/admin/otp/verify")
    suspend fun adminVerify(@Body body: OtpVerifyIn): LoginOut

    @POST("auth/admin/password-login")
    suspend fun adminPassword(@Body body: AdminPasswordLogin): LoginOut

    @POST("auth/admin/setup")
    suspend fun adminSetup(@Body body: AdminSetupIn): LoginOut

    @GET("admin/me")
    suspend fun adminMe(): AdminMeOut

    @Multipart
    @PUT("admin/me/photo")
    suspend fun adminPhoto(@Part file: MultipartBody.Part): AdminMeOut

    // ---- worker
    @POST("auth/worker/otp/request")
    suspend fun workerOtp(@Body body: CodePhoneIn): OtpSentOut

    @POST("auth/worker/otp/verify")
    suspend fun workerVerify(@Body body: OtpVerifyIn): LoginOut

    @POST("auth/worker/pin-login")
    suspend fun workerPin(@Body body: WorkerPinLoginIn): LoginOut

    @GET("worker/me")
    suspend fun workerMe(): WorkerMeOut

    @Multipart
    @PUT("worker/me/photo")
    suspend fun workerPhoto(@Part file: MultipartBody.Part, @Part("consent") consent: RequestBody): WorkerMeOut

    @PUT("worker/me/pin")
    suspend fun workerSetPin(@Body body: PinIn): WorkerMeOut

    // ---- client (family)
    @POST("auth/client/otp/request")
    suspend fun clientOtp(@Body body: CodePhoneIn): OtpSentOut

    @POST("auth/client/otp/verify")
    suspend fun clientVerify(@Body body: OtpVerifyIn): LoginOut

    @GET("client/me")
    suspend fun clientMe(): ClientMeOut
}
