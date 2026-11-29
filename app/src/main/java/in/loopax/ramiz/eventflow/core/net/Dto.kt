package `in`.loopax.ramiz.eventflow.core.net

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Shared shapes from app/schemas/auth.py and app/schemas/platform.py. Screen DTOs live with their screens. */

@Serializable
data class TokenOut(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("token_type") val tokenType: String = "bearer",
    @SerialName("expires_in") val expiresIn: Int,
    val scope: String = "full",
)

@Serializable
data class RefreshIn(
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("device_id") val deviceId: String,
)

@Serializable
data class DeviceIn(
    @SerialName("device_id") val deviceId: String,
    val platform: String = "android",
    val name: String? = null,
)

/** GET /public/venues/{slug} */
@Serializable
data class BrandingOut(
    val slug: String,
    val name: String,
    val tagline: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("brand_color") val brandColor: String,
    @SerialName("highlight_color") val highlightColor: String? = null,
    @SerialName("on_brand_text") val onBrandText: String = "#FFFFFF",
    @SerialName("easy_to_read") val easyToRead: Boolean = true,
)

/** The short venue block that login answers carry. */
@Serializable
data class VenueBrief(
    val slug: String,
    val name: String,
    val tagline: String? = null,
    @SerialName("logo_url") val logoUrl: String? = null,
    @SerialName("brand_color") val brandColor: String,
    @SerialName("highlight_color") val highlightColor: String? = null,
)

@Serializable
data class HealthOut(val status: String)

@Serializable
data class ShareOut(
    val message: String,
    @SerialName("whatsapp_url") val whatsappUrl: String? = null,
)
