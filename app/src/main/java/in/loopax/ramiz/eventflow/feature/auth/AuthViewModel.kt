package `in`.loopax.ramiz.eventflow.feature.auth

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.VenueBrief
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.net.onOk
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import kotlinx.serialization.builtins.ListSerializer

/**
 * State shared by the sign-in screens of one flow (activity scoped): who is signing in, the code that
 * was sent, and the login answer. Screens call the suspend functions from their view lifecycle scope.
 */
class AuthViewModel(app: Application) : AndroidViewModel(app) {

    private val c = app.container
    val api: AuthFlowApi get() = c.authFlowApi

    var mode: AppMode = AppMode.ADMIN

    // admin
    var identifier: String = ""
    var identifierIsEmail: Boolean = false
    var venueSlug: String? = null
    var venueChoices: List<VenueBrief> = emptyList()

    // worker and client
    var code: String = ""
    var phone: String = ""

    var otp: OtpSentOut? = null
        private set
    /** elapsedRealtime when the last code was sent, for the 'Send again in 0:24' countdown. */
    var otpSentAt: Long = 0
        private set
    var login: LoginOut? = null
        private set

    fun start(mode: AppMode) {
        if (this.mode != mode) {
            identifier = ""; code = ""; phone = ""; venueSlug = null; venueChoices = emptyList()
        }
        this.mode = mode
        otp = null
        login = null
    }

    suspend fun requestOtp(): ApiResult<OtpSentOut> = apiCall {
        when (mode) {
            AppMode.ADMIN -> api.adminOtp(AdminOtpRequest(identifier, venueSlug))
            AppMode.WORKER -> api.workerOtp(CodePhoneIn(code, phone))
            AppMode.CLIENT -> api.clientOtp(CodePhoneIn(code, phone))
        }
    }.onOk {
        otp = it
        otpSentAt = SystemClock.elapsedRealtime()
    }

    suspend fun verify(otpCode: String): ApiResult<LoginOut> {
        val ch = otp ?: return ApiResult.Err(ApiError(400, "otp_expired", ""))
        val body = OtpVerifyIn(ch.challengeId, otpCode, c.device.asDeviceIn())
        return apiCall {
            when (mode) {
                AppMode.ADMIN -> api.adminVerify(body)
                AppMode.WORKER -> api.workerVerify(body)
                AppMode.CLIENT -> api.clientVerify(body)
            }
        }.onOk { done(it) }
    }

    suspend fun adminPassword(identifier: String, password: String): ApiResult<LoginOut> {
        this.identifier = identifier
        return apiCall { api.adminPassword(AdminPasswordLogin(identifier, password, venueSlug, c.device.asDeviceIn())) }
            .onOk { done(it) }
    }

    private fun done(result: LoginOut) {
        login = result
        AuthSession.complete(c, mode, result, workerCode = code.takeIf { mode == AppMode.WORKER })
    }

    /** Seconds before 'Send again' is allowed. */
    fun resendWaitSeconds(): Int {
        val ch = otp ?: return 0
        val passed = ((SystemClock.elapsedRealtime() - otpSentAt) / 1000).toInt()
        return (ch.resendAfter - passed).coerceAtLeast(0)
    }

    companion object {
        /** 'You work at more than one venue' answer (409 choose_venue) carries the venues. */
        fun venuesFrom(error: ApiError): List<VenueBrief> = runCatching {
            EfJson.decodeFromJsonElement(ListSerializer(VenueBrief.serializer()), error.extra.getValue("venues"))
        }.getOrDefault(emptyList())
    }
}
