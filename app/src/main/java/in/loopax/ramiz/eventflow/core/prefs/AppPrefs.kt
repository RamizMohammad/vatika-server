package `in`.loopax.ramiz.eventflow.core.prefs

import android.content.Context
import androidx.core.content.edit
import `in`.loopax.ramiz.eventflow.core.session.AppMode

/** Small, non-secret app settings. Tokens never go here (see SessionStore). */
class AppPrefs(context: Context) {
    private val p = context.getSharedPreferences("ef_prefs", Context.MODE_PRIVATE)

    /** Last chosen experience on E03, so the next launch opens the right sign-in. */
    var lastMode: AppMode?
        get() = p.getString("last_mode", null)?.let { runCatching { AppMode.valueOf(it) }.getOrNull() }
        set(v) = p.edit { if (v == null) remove("last_mode") else putString("last_mode", v.name) }

    /** Venue look (JSON of Branding) so the app opens in the venue's colours before the network answers. */
    var brandingJson: String?
        get() = p.getString("branding", null)
        set(v) = p.edit { if (v == null) remove("branding") else putString("branding", v) }

    // ---------------------------------------------------------------- admin app lock (A05 / A06)

    /** "biometric", "pin" or null (no lock). */
    var appLockMethod: String?
        get() = p.getString("lock_method", null)
        set(v) = p.edit { if (v == null) remove("lock_method") else putString("lock_method", v) }

    val appLockEnabled: Boolean get() = appLockMethod != null

    /** A05 was shown once (chosen or 'Not now'), so it is not asked again on every sign-in. */
    var appLockAsked: Boolean
        get() = p.getBoolean("lock_asked", false)
        set(v) = p.edit { putBoolean("lock_asked", v) }

    /** PBKDF2 hash and salt of the 4-digit app lock PIN (never the PIN itself). */
    var lockPinHash: String?
        get() = p.getString("lock_pin_hash", null)
        set(v) = p.edit { if (v == null) remove("lock_pin_hash") else putString("lock_pin_hash", v) }

    var lockPinFails: Int
        get() = p.getInt("lock_pin_fails", 0)
        set(v) = p.edit { putInt("lock_pin_fails", v) }

    /**
     * Whose lock this is: the signed-in admin's account id. The lock (fingerprint or PIN) belongs to
     * that person on this phone and survives signing out; a different person signing in starts fresh.
     */
    var lockOwner: String?
        get() = p.getString("lock_owner", null)
        set(v) = p.edit { if (v == null) remove("lock_owner") else putString("lock_owner", v) }

    // ---------------------------------------------------------------- worker quick sign-in (W02)

    /** The worker's employee code (VV-4821), kept so W02 needs only the PIN next time. */
    var workerCode: String?
        get() = p.getString("worker_code", null)
        set(v) = p.edit { if (v == null) remove("worker_code") else putString("worker_code", v) }

    var workerName: String?
        get() = p.getString("worker_name", null)
        set(v) = p.edit { if (v == null) remove("worker_name") else putString("worker_name", v) }

    var workerHasPin: Boolean
        get() = p.getBoolean("worker_has_pin", false)
        set(v) = p.edit { putBoolean("worker_has_pin", v) }

    /** The worker's PIN, encrypted with a Keystore key, only when they turned on 'Use fingerprint too'. */
    var workerPinSealed: String?
        get() = p.getString("worker_pin_sealed", null)
        set(v) = p.edit { if (v == null) remove("worker_pin_sealed") else putString("worker_pin_sealed", v) }

    /** More / settings page: how many cards in a row (1, 2 or 3), chosen with the switch at the top. */
    var moreColumns: Int
        get() = p.getInt("more_columns", 2).coerceIn(1, 3)
        set(v) = p.edit { putInt("more_columns", v.coerceIn(1, 3)) }

    /** Worker alerts (W12): when the list was last opened, so newer rows show the saffron dot. */
    var workerAlertsSeenAt: String?
        get() = p.getString("worker_alerts_seen", null)
        set(v) = p.edit { if (v == null) remove("worker_alerts_seen") else putString("worker_alerts_seen", v) }

    /** One-time welcome (W05) already shown for this code. */
    var welcomedCode: String?
        get() = p.getString("welcomed_code", null)
        set(v) = p.edit { if (v == null) remove("welcomed_code") else putString("welcomed_code", v) }

    /**
     * Signing out of the venue: forget its look. The admin's app lock stays with its owner on this phone
     * (see [lockOwner]), so signing back in does not ask to set up fingerprint again. Worker quick sign-in stays.
     */
    fun clearVenue() = p.edit {
        remove("branding")
    }

    /** Forget the admin app lock entirely (a different person signed in, or the PIN was forgotten). */
    fun clearLock() = p.edit {
        remove("lock_method")
        remove("lock_asked")
        remove("lock_pin_hash")
        remove("lock_pin_fails")
        remove("lock_owner")
    }

    /** 'Sign in with code instead' or a code that ended: forget the worker's saved quick sign-in. */
    fun clearWorker() = p.edit {
        remove("worker_code")
        remove("worker_name")
        remove("worker_has_pin")
        remove("worker_pin_sealed")
    }
}
