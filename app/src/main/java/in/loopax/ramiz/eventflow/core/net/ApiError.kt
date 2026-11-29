package `in`.loopax.ramiz.eventflow.core.net

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.ResponseBody
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import kotlin.coroutines.cancellation.CancellationException

/**
 * Every API error has the same shape: {"error": {"code": "...", "message": "...", ...extra}}.
 * The app shows its own English/Hindi text for each [code] (see ErrorText); [message] is the
 * server's English text, used only when the app does not know the code.
 */
class ApiError(
    val status: Int,
    val code: String,
    override val message: String,
    val extra: JsonObject = JsonObject(emptyMap()),
) : Exception(message) {

    fun int(key: String): Int? = extra[key]?.jsonPrimitive?.intOrNull
    fun string(key: String): String? = runCatching { extra[key]?.jsonPrimitive?.contentOrNull }.getOrNull()

    val isOffline: Boolean get() = code == OFFLINE
    val isSignedOut: Boolean get() = status == 401

    override fun toString(): String = "ApiError($status, $code, $message)"

    companion object {
        const val OFFLINE = "offline"
        const val TIMEOUT = "timeout"
        const val SERVER = "server_error"
        const val UNKNOWN = "unknown"

        fun offline() = ApiError(0, OFFLINE, "No internet")
        fun timeout() = ApiError(0, TIMEOUT, "Timed out")

        /** Read the error envelope from a failed response body. */
        fun from(status: Int, body: String?): ApiError {
            if (!body.isNullOrBlank()) {
                try {
                    val root = EfJson.parseToJsonElement(body).jsonObject
                    val err = root["error"]?.jsonObject
                    if (err != null) {
                        val code = err["code"]?.jsonPrimitive?.contentOrNull ?: UNKNOWN
                        val msg = err["message"]?.jsonPrimitive?.contentOrNull ?: ""
                        return ApiError(status, code, msg, JsonObject(err - "code" - "message"))
                    }
                } catch (_: SerializationException) {
                } catch (_: IllegalArgumentException) {
                }
            }
            val code = when {
                status >= 500 -> SERVER
                status == 401 -> "not_signed_in"
                status == 403 -> "not_allowed"
                status == 404 -> "not_found"
                else -> UNKNOWN
            }
            return ApiError(status, code, "HTTP $status")
        }

        fun from(status: Int, body: ResponseBody?): ApiError = from(status, runCatching { body?.string() }.getOrNull())

        fun from(t: Throwable): ApiError = when (t) {
            is ApiError -> t
            is HttpException -> from(t.code(), t.response()?.errorBody())
            is SocketTimeoutException -> timeout()
            is InterruptedIOException -> timeout()
            is IOException -> offline()
            is SerializationException -> ApiError(0, UNKNOWN, t.message ?: "Bad data from server")
            else -> ApiError(0, UNKNOWN, t.message ?: t.javaClass.simpleName)
        }
    }
}

/** Result of one API call. Use [apiCall] to get one; it never throws except for coroutine cancellation. */
sealed interface ApiResult<out T> {
    data class Ok<T>(val value: T) : ApiResult<T>
    data class Err(val error: ApiError) : ApiResult<Nothing>
}

inline fun <T> ApiResult<T>.onOk(block: (T) -> Unit): ApiResult<T> = also { if (it is ApiResult.Ok) block(it.value) }
inline fun <T> ApiResult<T>.onErr(block: (ApiError) -> Unit): ApiResult<T> = also { if (it is ApiResult.Err) block(it.error) }
fun <T> ApiResult<T>.getOrNull(): T? = (this as? ApiResult.Ok)?.value

suspend fun <T> apiCall(block: suspend () -> T): ApiResult<T> = try {
    ApiResult.Ok(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Throwable) {
    ApiResult.Err(ApiError.from(e))
}
