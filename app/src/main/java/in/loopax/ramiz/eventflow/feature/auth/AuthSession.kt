package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import androidx.navigation.NavController
import androidx.navigation.NavOptions
import `in`.loopax.ramiz.eventflow.AppContainer
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.security.AppLock
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.session.SessionStore
import `in`.loopax.ramiz.eventflow.ui.theme.Branding
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** What happens after a successful sign-in, and where each person goes next. */
object AuthSession {

    fun complete(c: AppContainer, mode: AppMode, login: LoginOut, workerCode: String? = null) {
        c.sessions.save(SessionStore.fromLogin(mode, login.tokens, login.venue?.slug, login.role, login.name))
        login.venue?.let { VenueTheme.setBranding(Branding.from(it)) }
        VenueTheme.setLook(if (mode == AppMode.WORKER) Look.WORKER else Look.VENUE)
        c.prefs.lastMode = mode
        if (mode == AppMode.WORKER) {
            if (workerCode != null) c.prefs.workerCode = workerCode.uppercase()
            c.prefs.workerName = login.name
            c.prefs.workerHasPin = login.nextStep == "home"
        }
        if (mode == AppMode.ADMIN) keepLockForSamePerson(c, login)
        AppLock.markUnlocked()
    }

    /**
     * The app lock is set up once per person per phone. Signing out and back in as the same admin keeps
     * it (no 'Keep it safe' screen again); someone else signing in on this phone starts fresh.
     */
    private fun keepLockForSamePerson(c: AppContainer, login: LoginOut) {
        val owner = accountId(login.tokens.accessToken) ?: "${login.venue?.slug}|${login.role}|${login.name}"
        val prefs = c.prefs
        if (prefs.lockOwner != owner) {
            prefs.clearLock()
            prefs.lockOwner = owner
        }
    }

    /** The account id ('sub') inside the access token. Read only to recognise the person; never trusted for access. */
    private fun accountId(jwt: String): String? = runCatching {
        val part = jwt.split(".")[1]
        val json = String(android.util.Base64.decode(part, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP))
        `in`.loopax.ramiz.eventflow.core.net.EfJson.parseToJsonElement(json).jsonObject["sub"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()

    /** Screen after the login answer. */
    fun nextAfterLogin(c: AppContainer, mode: AppMode, login: LoginOut): Int = when (mode) {
        AppMode.ADMIN -> when {
            login.nextStep == "setup_profile" -> R.id.adminProfile
            !c.prefs.appLockAsked -> R.id.appLock
            else -> R.id.adminHome
        }
        AppMode.WORKER -> when (login.nextStep) {
            "register_photo" -> R.id.workerPhoto
            "set_pin" -> R.id.workerSetPin
            else -> workerHomeOrWelcome(c, oneTime = login.role == "one_time")
        }
        AppMode.CLIENT -> R.id.clientHome
    }

    /** After photo / PIN: the next worker step. */
    fun nextForWorker(c: AppContainer, me: WorkerMeOut): Int = when (me.nextStep) {
        "register_photo" -> R.id.workerPhoto
        "set_pin" -> R.id.workerSetPin
        else -> workerHomeOrWelcome(c, me.isOneTime)
    }

    private fun workerHomeOrWelcome(c: AppContainer, oneTime: Boolean): Int =
        if (oneTime && c.prefs.welcomedCode != c.prefs.workerCode) R.id.oneTimeWelcome else R.id.workerHome

    /** Go to [destination] and forget the screens before it (Back then leaves the app). */
    fun go(nav: NavController, destination: Int, args: Bundle? = null) {
        val opts = NavOptions.Builder()
            .setPopUpTo(R.id.nav_graph, inclusive = true)
            .setEnterAnim(R.anim.ef_enter)
            .setExitAnim(R.anim.ef_exit)
            .setPopEnterAnim(R.anim.ef_pop_enter)
            .setPopExitAnim(R.anim.ef_pop_exit)
            .build()
        nav.navigate(destination, args, opts)
    }

    /** Forward, keeping Back to the previous screen. */
    fun push(nav: NavController, destination: Int, args: Bundle? = null) {
        val opts = NavOptions.Builder()
            .setEnterAnim(R.anim.ef_enter)
            .setExitAnim(R.anim.ef_exit)
            .setPopEnterAnim(R.anim.ef_pop_enter)
            .setPopExitAnim(R.anim.ef_pop_exit)
            .build()
        nav.navigate(destination, args, opts)
    }

    /** Sign-in screen for a mode (E03 choices, 'Sign in another way'). */
    fun signInFor(mode: AppMode): Int = when (mode) {
        AppMode.ADMIN -> R.id.adminSignIn
        AppMode.WORKER -> R.id.workerSignIn
        AppMode.CLIENT -> R.id.clientSignIn
    }
}
