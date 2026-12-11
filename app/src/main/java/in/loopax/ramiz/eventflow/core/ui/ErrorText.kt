package `in`.loopax.ramiz.eventflow.core.ui

import android.content.Context
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.net.ApiError

/** The app's own English / Hindi sentence for an API error code. Unknown codes fall back to the server text. */
object ErrorText {

    private val byCode: Map<String, Int> = mapOf(
        ApiError.OFFLINE to R.string.err_offline,
        ApiError.TIMEOUT to R.string.err_timeout,
        ApiError.SERVER to R.string.err_server,
        "not_signed_in" to R.string.err_not_signed_in,
        "token_expired" to R.string.err_token_expired,
        "session_ended" to R.string.err_session_ended,
        "wrong_device" to R.string.err_wrong_device,
        "new_phone" to R.string.err_new_phone,
        "account_disabled" to R.string.err_account_disabled,
        "account_not_found" to R.string.err_account_not_found,
        "choose_venue" to R.string.err_choose_venue,
        "venue_paused" to R.string.err_venue_paused,
        "venue_not_found" to R.string.err_venue_not_found,
        "not_allowed" to R.string.err_not_allowed,
        "not_found" to R.string.err_not_found,
        "finish_setup" to R.string.err_finish_setup,
        "invalid_input" to R.string.err_invalid_input,
        "invalid_phone" to R.string.err_invalid_phone,
        "otp_invalid" to R.string.err_otp_invalid,
        "otp_expired" to R.string.err_otp_expired,
        "otp_used" to R.string.err_otp_used,
        "otp_attempts" to R.string.err_otp_attempts,
        "otp_limit" to R.string.err_otp_limit,
        "wrong_password" to R.string.err_wrong_password,
        "code_not_found" to R.string.err_code_not_found,
        "phone_mismatch" to R.string.err_phone_mismatch,
        "code_ended" to R.string.err_code_ended,
        "phone_not_on_booking" to R.string.err_phone_not_on_booking,
        "wrong_pin" to R.string.err_wrong_pin,
        "pin_locked" to R.string.err_pin_locked,
        "pin_too_easy" to R.string.err_pin_too_easy,
        "consent_needed" to R.string.err_consent_needed,
        "space_clash" to R.string.err_space_clash,
        "rooms_full" to R.string.err_rooms_full,
        "reference_needed" to R.string.err_reference_needed,
        "refund_too_big" to R.string.err_refund_too_big,
        "enquiry_limit" to R.string.err_enquiry_limit,
        "link_expired" to R.string.err_link_expired,
        "file_too_big" to R.string.err_file_too_big,
        "not_an_image" to R.string.err_not_an_image,
        "rate_limited" to R.string.err_rate_limited,
        "login_locked" to R.string.err_login_locked,
        "too_large" to R.string.err_too_large,
        "image_too_big" to R.string.err_image_too_big,
        "storage_unavailable" to R.string.err_storage_unavailable,
        "worker_turned_off" to R.string.err_worker_turned_off,
        "task_waiting" to R.string.err_task_waiting,
        "photo_needed" to R.string.err_photo_needed,
        "reason_needed" to R.string.err_reason_needed,
        "link_loop" to R.string.err_link_loop,
        "other_event" to R.string.err_other_event,
        "list_exists" to R.string.err_list_exists,
        "task_done" to R.string.err_task_done,
        "task_not_found" to R.string.err_task_not_found,
        "meter_back" to R.string.err_meter_back,
        "event_needed" to R.string.err_event_needed,
        "diesel_needed" to R.string.err_diesel_needed,
        "note_needed" to R.string.err_note_needed,
        "not_shared" to R.string.err_not_shared,
    )

    fun of(context: Context, error: ApiError): String {
        // Codes that carry a number.
        when (error.code) {
            "otp_invalid" -> error.int("attempts_left")?.let { return context.getString(R.string.err_otp_invalid_left, it) }
            "otp_wait" -> return context.getString(R.string.err_otp_wait, error.int("retry_after") ?: 30)
            "wrong_pin" -> error.int("attempts_left")?.let { return context.getString(R.string.err_wrong_pin_left, it) }
        }
        byCode[error.code]?.let { return context.getString(it) }
        return error.message.takeIf { it.isNotBlank() && !it.startsWith("HTTP ") } ?: context.getString(R.string.err_unknown)
    }

    fun known(code: String): Boolean = code in byCode
}
