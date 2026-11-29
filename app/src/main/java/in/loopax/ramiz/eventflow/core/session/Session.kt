package `in`.loopax.ramiz.eventflow.core.session

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The three experiences inside the one app (E03: continue as Admin, Worker or Client). */
@Serializable
enum class AppMode {
    @SerialName("admin") ADMIN,
    @SerialName("worker") WORKER,
    @SerialName("client") CLIENT,
}

/** What we keep about the signed-in person. Tokens are stored encrypted (SessionStore). */
@Serializable
data class Session(
    val mode: AppMode,
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    /** "setup" = invited admin still has to set name and password (A04). */
    val scope: String = "full",
    @SerialName("access_expires_at") val accessExpiresAt: Long = 0,
    @SerialName("venue_slug") val venueSlug: String? = null,
    val role: String? = null,
    val name: String? = null,
) {
    val isSetupOnly: Boolean get() = scope == "setup"
}
