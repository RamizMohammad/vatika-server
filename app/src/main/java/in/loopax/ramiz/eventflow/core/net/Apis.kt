package `in`.loopax.ramiz.eventflow.core.net

import retrofit2.Call
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Path

/** No sign-in needed. */
interface PublicApi {
    @GET("health")
    suspend fun health(): HealthOut

    @GET("public/venues/{slug}")
    suspend fun branding(@Path("slug") slug: String): BrandingOut
}

/** Token refresh and sign out (app/api/routes/auth_common.py). */
interface AuthApi {
    /** Blocking on purpose: OkHttp's Authenticator runs on a network thread and needs a result there. */
    @POST("auth/refresh")
    fun refreshBlocking(@Body body: RefreshIn): Call<TokenOut>

    @POST("auth/logout")
    suspend fun logout(@Body body: RefreshIn): Response<Unit>
}
