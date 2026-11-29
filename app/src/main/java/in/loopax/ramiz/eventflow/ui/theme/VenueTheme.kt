package `in`.loopax.ramiz.eventflow.ui.theme

import android.graphics.Color
import androidx.core.graphics.ColorUtils
import `in`.loopax.ramiz.eventflow.core.net.BrandingOut
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.VenueBrief
import `in`.loopax.ramiz.eventflow.core.prefs.AppPrefs
import `in`.loopax.ramiz.eventflow.core.ui.parseColorOr
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable

/** Which look a screen wears. */
enum class Look {
    /** E01-E03 and before a venue is known: EventFlow indigo and gold. */
    ENTRY,
    /** Admin and Client apps: the venue's brand colour. */
    VENUE,
    /** Worker app: saffron main buttons on the venue's look (design system). */
    WORKER,
}

/** A venue's look from the Super Admin Brand step (S06). */
@Serializable
data class Branding(
    val slug: String? = null,
    val name: String? = null,
    val tagline: String? = null,
    val logoUrl: String? = null,
    val brandColor: String = DEFAULT_BRAND,
    val accentColor: String? = null,
    val onBrandText: String? = null,
) {
    companion object {
        const val DEFAULT_BRAND = "#7A1631"
        const val DEFAULT_ACCENT = "#B8925A"

        fun from(b: BrandingOut) = Branding(b.slug, b.name, b.tagline, b.logoUrl, b.brandColor, b.highlightColor, b.onBrandText)
        fun from(v: VenueBrief) = Branding(v.slug, v.name, v.tagline, v.logoUrl, v.brandColor, v.highlightColor, null)
    }
}

/** Resolved colours the widgets paint with. */
data class BrandColors(
    /** Main button, active tab, hero card. */
    val primary: Int,
    /** Text and icons on [primary]. */
    val onPrimary: Int,
    /** Light wash of the brand colour: selected rows, active tab indicator. */
    val primaryTint: Int,
    /** Thin rules, rings, success shimmer. */
    val accent: Int,
    val look: Look,
)

/**
 * The venue's colours at runtime. Each venue sets its own logo and colour in the console, and the
 * one app wears it. Widgets in ui.widget (BrandButton, BrandHeroCard ...) follow [colors] live.
 */
object VenueTheme {
    private val INDIGO = Color.parseColor("#2B2A5E")
    private val GOLD = Color.parseColor("#C8A46A")
    private val SAFFRON = Color.parseColor("#C8641E")
    private val DARK_TEXT = Color.parseColor("#1F2340")

    private var prefs: AppPrefs? = null
    private val _branding = MutableStateFlow(Branding())
    private val _look = MutableStateFlow(Look.ENTRY)
    private val _colors = MutableStateFlow(resolve(Branding(), Look.ENTRY))

    val branding: StateFlow<Branding> = _branding.asStateFlow()
    val look: StateFlow<Look> = _look.asStateFlow()
    val colors: StateFlow<BrandColors> = _colors.asStateFlow()

    /** Call once from Application.onCreate: reopens in the last venue's colours. */
    fun init(appPrefs: AppPrefs) {
        prefs = appPrefs
        appPrefs.brandingJson?.let { json ->
            runCatching { EfJson.decodeFromString(Branding.serializer(), json) }.getOrNull()?.let { _branding.value = it }
        }
        publish()
    }

    fun setBranding(b: Branding) {
        _branding.value = b
        prefs?.brandingJson = EfJson.encodeToString(Branding.serializer(), b)
        publish()
    }

    fun setLook(look: Look) {
        _look.value = look
        publish()
    }

    /** Signed out of the venue: back to the EventFlow look. */
    fun reset() {
        _branding.value = Branding()
        prefs?.brandingJson = null
        _look.value = Look.ENTRY
        publish()
    }

    val current: BrandColors get() = _colors.value

    private fun publish() {
        _colors.value = resolve(_branding.value, _look.value)
    }

    private fun resolve(b: Branding, look: Look): BrandColors {
        val brand = parseColorOr(b.brandColor, Color.parseColor(Branding.DEFAULT_BRAND))
        val accent = parseColorOr(b.accentColor, Color.parseColor(Branding.DEFAULT_ACCENT))
        val primary = when (look) {
            Look.ENTRY -> INDIGO
            Look.VENUE -> brand
            Look.WORKER -> SAFFRON
        }
        val onPrimary = when {
            look == Look.VENUE && b.onBrandText != null -> parseColorOr(b.onBrandText, Color.WHITE)
            else -> readableOn(primary)
        }
        return BrandColors(
            primary = primary,
            onPrimary = onPrimary,
            primaryTint = ColorUtils.blendARGB(Color.WHITE, primary, 0.10f),
            accent = if (look == Look.ENTRY) GOLD else accent,
            look = look,
        )
    }

    /** Same rule as the API (app/core/text.py readable_on): white or deep ink, whichever reads better. */
    fun readableOn(color: Int): Int {
        val white = ColorUtils.calculateContrast(Color.WHITE, ColorUtils.setAlphaComponent(color, 255))
        val dark = ColorUtils.calculateContrast(DARK_TEXT, ColorUtils.setAlphaComponent(color, 255))
        return if (white >= dark) Color.WHITE else DARK_TEXT
    }

    fun easyToRead(color: Int): Boolean {
        val c = ColorUtils.setAlphaComponent(color, 255)
        return maxOf(ColorUtils.calculateContrast(Color.WHITE, c), ColorUtils.calculateContrast(DARK_TEXT, c)) >= 4.5
    }
}
