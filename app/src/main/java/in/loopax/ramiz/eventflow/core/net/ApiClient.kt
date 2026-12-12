package `in`.loopax.ramiz.eventflow.core.net

import `in`.loopax.ramiz.eventflow.BuildConfig
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.session.DeviceIdentity
import `in`.loopax.ramiz.eventflow.core.session.SessionEvent
import `in`.loopax.ramiz.eventflow.core.session.SessionEvents
import `in`.loopax.ramiz.eventflow.core.session.SessionStore
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Authenticator
import okhttp3.CertificatePinner
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit

/**
 * Retrofit + OkHttp for the EventFlow API (BuildConfig.API_BASE_URL, ends with /api/v1/).
 *
 * * Adds the access token to every call when someone is signed in.
 * * When the API answers 401 token_expired, swaps the refresh token for a new pair once and repeats
 *   the call (TokenAuthenticator). Two calls failing at once refresh only once.
 * * When the API says the session is over (other 401s) the session is cleared and SessionEvents
 *   tells the screens. 403 venue_paused is reported too.
 */
class ApiClient(
    private val sessions: SessionStore,
    private val device: DeviceIdentity,
    private val events: SessionEvents,
    baseUrl: String = BuildConfig.API_BASE_URL,
) {
    private val converter = EfJson.asConverterFactory("application/json".toMediaType())

    private val logging = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BASIC else HttpLoggingInterceptor.Level.NONE
        redactHeader("Authorization")
    }

    private val commonHeaders = Interceptor { chain ->
        chain.proceed(
            chain.request().newBuilder()
                .header("Accept", "application/json")
                .header("Accept-Language", Language.currentTag())
                .header("X-EventFlow-App", "android/${BuildConfig.VERSION_NAME}")
                .build()
        )
    }

    /**
     * Release builds pin the API host to the certificate authorities in BuildConfig.CERT_PINS, so a
     * fake certificate (a proxy, a user-installed CA, a compromised CA) cannot read or change traffic.
     */
    private val pinner: CertificatePinner? = BuildConfig.CERT_PINS.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        .takeIf { it.isNotEmpty() }
        ?.let { pins ->
            val host = baseUrl.toHttpUrl().host
            CertificatePinner.Builder().apply { pins.forEach { add(host, "sha256/$it") } }.build()
        }

    /** Plain client with no tokens: used for refresh itself and for public calls. */
    private val bare: OkHttpClient = OkHttpClient.Builder()
        .apply { pinner?.let { certificatePinner(it) } }
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(commonHeaders)
        .addInterceptor(logging)
        .build()

    private val refreshApi: AuthApi = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(bare)
        .addConverterFactory(converter)
        .build()
        .create(AuthApi::class.java)

    private val authed: OkHttpClient = bare.newBuilder()
        .addInterceptor(SessionGuard())
        .addInterceptor(BearerInterceptor())
        .authenticator(TokenAuthenticator())
        .build()

    val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(authed)
        .addConverterFactory(converter)
        .build()

    inline fun <reified T> create(): T = retrofit.create(T::class.java)

    /** Same client, for loading images (logos, photos) that need the token. */
    val httpClient: OkHttpClient get() = authed

    // ------------------------------------------------------------ interceptors

    private inner class BearerInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val token = sessions.current()?.accessToken
            if (token == null || req.header("Authorization") != null || req.header(NO_AUTH) != null) {
                return chain.proceed(req.newBuilder().removeHeader(NO_AUTH).build())
            }
            return chain.proceed(req.newBuilder().header("Authorization", "Bearer $token").build())
        }
    }

    /** Runs on the final answer, after any refresh retry. */
    private inner class SessionGuard : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val response = chain.proceed(chain.request())
            if (response.code == 401 || response.code == 403) {
                val sentToken = response.request.header("Authorization") != null
                val code = errorCode(response)
                when {
                    response.code == 401 && sentToken && code != "token_expired" -> signOut(code ?: "session_ended")
                    response.code == 403 && code == "venue_paused" -> events.emit(SessionEvent.VenuePaused)
                }
            }
            return response
        }
    }

    private val refreshLock = Any()

    private inner class TokenAuthenticator : Authenticator {
        override fun authenticate(route: Route?, response: Response): Request? {
            val sent = response.request.header("Authorization")?.removePrefix("Bearer ") ?: return null
            if (priorCount(response) >= 2) return null
            if (errorCode(response) != "token_expired") return null

            synchronized(refreshLock) {
                val current = sessions.current() ?: return null
                // Another call already refreshed while we waited: just use the new token.
                if (current.accessToken != sent) return response.request.withBearer(current.accessToken)
                val refresh = current.refreshToken ?: run { signOut("session_ended"); return null }

                // Network trouble here throws IOException: the call fails as 'offline' and the session stays.
                val r = refreshApi.refreshBlocking(RefreshIn(refresh, device.id)).execute()
                if (r.isSuccessful) {
                    val tokens = r.body() ?: return null
                    sessions.updateTokens(tokens)
                    return response.request.withBearer(tokens.accessToken)
                }
                if (r.code() == 401 || r.code() == 403) {
                    signOut(ApiError.from(r.code(), r.errorBody()).code)
                }
                return null
            }
        }
    }

    private fun signOut(code: String) {
        if (sessions.current() == null) return
        sessions.clear()
        events.emit(SessionEvent.SignedOut(code))
    }

    private fun Request.withBearer(token: String): Request = newBuilder().header("Authorization", "Bearer $token").build()

    private fun priorCount(response: Response): Int {
        var n = 1
        var r = response.priorResponse
        while (r != null) {
            n++
            r = r.priorResponse
        }
        return n
    }

    private fun errorCode(response: Response): String? = runCatching {
        val body = response.peekBody(16_384).string()
        EfJson.parseToJsonElement(body).jsonObject["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    companion object {
        /** Add this header to a Retrofit method to send it without the token. */
        const val NO_AUTH = "X-EventFlow-No-Auth"
    }
}
