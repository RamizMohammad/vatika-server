package `in`.loopax.ramiz.eventflow.feature.home

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.BuildConfig
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentHomePlaceholderBinding
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.roleWord
import `in`.loopax.ramiz.eventflow.feature.auth.venueLogo
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/** Temporary home after sign-in. Replaced by A07-A09 (Phase 4), W06 (Phase 8) and C02 (Phase 9). */
class HomePlaceholderFragment : Fragment(R.layout.fragment_home_placeholder) {

    private val b by viewBinding(FragmentHomePlaceholderBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = requireContext().container
        val s = c.sessions.current() ?: run { AuthSession.go(findNavController(), R.id.welcome); return }
        b.logo.venueLogo()
        b.venue.text = VenueTheme.branding.value.name ?: getString(R.string.brand_wordmark)
        val role = when (s.mode) {
            AppMode.ADMIN -> getString(roleWord(s.role))
            AppMode.WORKER -> getString(R.string.role_worker)
            AppMode.CLIENT -> getString(R.string.role_client)
        }
        b.who.text = listOfNotNull(s.name, role).joinToString(" · ")

        b.language.setOnClickListener { Language.set(if (Language.isHindi()) Language.ENGLISH else Language.HINDI) }
        b.gallery.isVisible = BuildConfig.DEBUG
        b.gallery.setOnClickListener { AuthSession.push(findNavController(), R.id.gallery) }
        b.signOut.setOnClickListener {
            val nav = findNavController()
            viewLifecycleOwner.lifecycleScope.launch {
                c.signOut()
                AuthSession.go(nav, R.id.welcome)
            }
        }
    }
}
