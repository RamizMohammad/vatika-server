package `in`.loopax.ramiz.eventflow.feature.entry

import android.os.Bundle
import android.view.View
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.motion.Motion
import `in`.loopax.ramiz.eventflow.ui.motion.popIn
import `in`.loopax.ramiz.eventflow.ui.motion.rise
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** E01 Splash: decides where the app opens. */
class SplashFragment : Fragment(R.layout.fragment_splash) {

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        animateIn(view)
        viewLifecycleOwner.lifecycleScope.launch {
            delay(950) // long enough for the entrance to land
            AuthSession.go(findNavController(), route())
        }
    }

    /** The emblem blooms in, the name rises under it, the gold rule draws itself, then the tagline. */
    private fun animateIn(view: View) {
        if (!Motion.enabled) return
        view.findViewById<View>(R.id.emblem)?.popIn(durationMs = 620)
        view.findViewById<View>(R.id.wordmark)?.rise(delayMs = 140)
        view.findViewById<View>(R.id.rule)?.let { rule ->
            rule.scaleX = 0f
            rule.animate().scaleX(1f).setStartDelay(300).setDuration(420).setInterpolator(Motion.EASE).start()
        }
        view.findViewById<View>(R.id.tagline)?.rise(delayMs = 380)
    }

    private suspend fun route(): Int {
        val c = requireContext().container
        if (!Language.isChosen()) {
            VenueTheme.setLook(Look.ENTRY)
            return R.id.language
        }
        val s = c.sessions.current()
        if (s == null) {
            VenueTheme.setLook(Look.ENTRY)
            val p = c.prefs
            return if (p.lastMode == AppMode.WORKER && p.workerCode != null && p.workerHasPin) R.id.workerPin else R.id.welcome
        }
        return when (s.mode) {
            AppMode.ADMIN -> {
                VenueTheme.setLook(Look.VENUE)
                when {
                    s.isSetupOnly -> R.id.adminProfile
                    c.prefs.appLockEnabled -> R.id.unlock
                    else -> R.id.adminHome
                }
            }
            AppMode.WORKER -> {
                VenueTheme.setLook(Look.WORKER)
                // A worker may have closed the app before the photo or PIN step.
                when (val r = apiCall { c.authFlowApi.workerMe() }) {
                    is ApiResult.Ok -> AuthSession.nextForWorker(c, r.value)
                    is ApiResult.Err -> if (c.sessions.current() == null) R.id.welcome else R.id.workerHome
                }
            }
            AppMode.CLIENT -> {
                VenueTheme.setLook(Look.VENUE)
                R.id.clientHome
            }
        }
    }
}
