package `in`.loopax.ramiz.eventflow.feature.auth

import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import coil.load
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/** Small helpers shared by the sign-in screens. */

/** The soft red banner under a form (A03 'Phone/email or password is not right.'). */
fun TextView.showBanner(error: ApiError) {
    text = ErrorText.of(context, error)
    isVisible = true
}

fun TextView.showBanner(message: CharSequence) {
    text = message
    isVisible = true
}

fun TextView.hideBanner() {
    isVisible = false
}

/** Indian mobile numbers: '98350 41280', '098350...', '+91 98350...' -> '+919835041280'. Null if not 10 digits. */
fun indianPhone(raw: String?): String? {
    var d = raw.orEmpty().filter { it.isDigit() }
    if (d.length == 12 && d.startsWith("91")) d = d.drop(2)
    if (d.length == 11 && d.startsWith("0")) d = d.drop(1)
    return if (d.length == 10 && d[0] in '6'..'9') "+91$d" else null
}

/** 'vv-4821' / 'VV 4821' -> 'VV-4821'. The server accepts either; this keeps what we store tidy. */
fun cleanCode(raw: String?): String {
    val s = raw.orEmpty().trim().uppercase().replace(" ", "-")
    return s.replace(Regex("^([A-Z]+)(\\d+)$"), "$1-$2")
}

/** Venue logo, or a soft brand circle when there is none. */
fun ImageView.venueLogo(url: String? = VenueTheme.branding.value.logoUrl) {
    // No venue logo yet: EventFlow's own gold mandap emblem instead of a generic shop icon.
    if (url.isNullOrBlank()) {
        setImageResource(R.drawable.emblem_gold)
        imageTintList = null
        scaleType = ImageView.ScaleType.FIT_CENTER
    } else {
        scaleType = ImageView.ScaleType.CENTER_CROP
        load(url) {
            crossfade(true)
            error(R.drawable.emblem_gold)
        }
    }
}

fun roleWord(role: String?): Int = when (role) {
    "owner" -> R.string.role_owner
    "manager" -> R.string.role_manager
    "accountant" -> R.string.role_accountant
    else -> R.string.role_owner
}
