package `in`.loopax.ramiz.eventflow.feature.auth

import `in`.loopax.ramiz.eventflow.core.net.BrandingOut
import `in`.loopax.ramiz.eventflow.core.net.DeviceIn
import `in`.loopax.ramiz.eventflow.core.net.TokenOut
import `in`.loopax.ramiz.eventflow.core.net.VenueBrief
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Shapes from app/schemas/auth.py and the /me routes (admin/me, worker/me, client/me). */

@Serializable
data class OtpSentOut(
    @SerialName("challenge_id") val challengeId: String,
    @SerialName("sent_to") val sentTo: String,
    val channel: String,
    @SerialName("expires_in") val expiresIn: Int = 300,
    @SerialName("resend_after") val resendAfter: Int = 30,
    /** Only when the server runs with OTP_DEBUG_ECHO=true (local testing). */
    @SerialName("dev_code") val devCode: String? = null,
)

@Serializable
data class LoginOut(
    val tokens: TokenOut,
    /** home | setup_profile | register_photo | set_pin */
    @SerialName("next_step") val nextStep: String,
    val venue: VenueBrief? = null,
    val role: String? = null,
    val name: String? = null,
)

@Serializable
data class AdminOtpRequest(val identifier: String, val venue: String? = null)

@Serializable
data class OtpVerifyIn(
    @SerialName("challenge_id") val challengeId: String,
    val code: String,
    val device: DeviceIn,
)

@Serializable
data class AdminPasswordLogin(val identifier: String, val password: String, val venue: String? = null, val device: DeviceIn)

@Serializable
data class AdminSetupIn(
    val name: String,
    @SerialName("display_name") val displayName: String? = null,
    val email: String? = null,
    val password: String,
    val device: DeviceIn,
)

/** Worker (employee code) and client (booking code) OTP request. */
@Serializable
data class CodePhoneIn(val code: String, val phone: String)

@Serializable
data class WorkerPinLoginIn(val code: String, val pin: String, @SerialName("device_id") val deviceId: String)

@Serializable
data class PinIn(val pin: String)

@Serializable
data class AdminMeOut(
    val id: String,
    val role: String,
    val status: String,
    val name: String,
    @SerialName("display_name") val displayName: String? = null,
    val phone: String? = null,
    val email: String? = null,
    @SerialName("setup_complete") val setupComplete: Boolean = false,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    val permissions: List<String> = emptyList(),
    val venue: BrandingOut,
)

@Serializable
data class WorkerMeOut(
    val id: String,
    val code: String,
    val name: String,
    val phone: String,
    @SerialName("employment_type") val employmentType: String,
    @SerialName("department_name") val departmentName: String? = null,
    @SerialName("job_title") val jobTitle: String? = null,
    @SerialName("is_outside_vendor") val isOutsideVendor: Boolean = false,
    @SerialName("valid_until") val validUntil: String? = null,
    @SerialName("has_photo") val hasPhoto: Boolean = false,
    @SerialName("has_pin") val hasPin: Boolean = false,
    @SerialName("next_step") val nextStep: String = "home",
    val venue: BrandingOut,
    @SerialName("booking_title") val bookingTitle: String? = null,
    @SerialName("booking_start") val bookingStart: String? = null,
    @SerialName("booking_end") val bookingEnd: String? = null,
    @SerialName("pay_amount") val payAmount: String? = null,
    @SerialName("pay_unit") val payUnit: String? = null,
    @SerialName("manager_name") val managerName: String? = null,
    @SerialName("manager_phone") val managerPhone: String? = null,
    @SerialName("days_worked") val daysWorked: Int = 0,
    val earned: String? = null,
) {
    val isOneTime: Boolean get() = employmentType == "one_time"
}

@Serializable
data class ClientMeOut(
    @SerialName("booking_id") val bookingId: String,
    val ref: String,
    val title: String,
    val status: String,
    @SerialName("start_date") val startDate: String,
    @SerialName("end_date") val endDate: String,
    @SerialName("code_valid_until") val codeValidUntil: String,
    @SerialName("my_name") val myName: String,
    @SerialName("show_photos") val showPhotos: Boolean = true,
    @SerialName("show_payments") val showPayments: Boolean = true,
    val venue: BrandingOut,
)
