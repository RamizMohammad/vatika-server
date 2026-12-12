package `in`.loopax.ramiz.eventflow.feature.entry

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentWelcomeBinding
import `in`.loopax.ramiz.eventflow.databinding.ItemChoiceCardBinding
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.AuthViewModel
import `in`.loopax.ramiz.eventflow.ui.motion.kenBurns
import `in`.loopax.ramiz.eventflow.ui.motion.revealChildren
import `in`.loopax.ramiz.eventflow.ui.motion.rise
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/** E03 Welcome: I run a venue / I work at a venue / I booked an event. */
class WelcomeFragment : Fragment(R.layout.fragment_welcome) {

    private val b by viewBinding(FragmentWelcomeBinding::bind)
    private val auth: AuthViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.ENTRY)
        b.lineHi.text = Language.hindi(requireContext(), R.string.welcome_line)
        b.lineHi.isVisible = Language.showSecond()

        card(b.admin, R.drawable.char_owner, R.string.role_admin, R.string.role_admin_desc) { open(AppMode.ADMIN) }
        card(b.worker, R.drawable.char_worker, R.string.role_worker, R.string.role_worker_desc) { open(AppMode.WORKER) }
        card(b.client, R.drawable.char_family, R.string.role_client, R.string.role_client_desc) { open(AppMode.CLIENT) }

        // The venue photo breathes slowly; the name and the three choices arrive one after another.
        b.hero.kenBurns()
        b.wordmark.rise(delayMs = 80)
        if (savedInstanceState == null) b.body.revealChildren(delayMs = 120, stepMs = 70)

        b.language.setOnClickListener {
            Language.set(if (Language.isHindi()) Language.ENGLISH else Language.HINDI)
        }
    }

    private fun card(card: ItemChoiceCardBinding, icon: Int, label: Int, desc: Int, onClick: () -> Unit) {
        // The illustrated character for this kind of person, inside a larger soft circle.
        val ctx = requireContext()
        card.iconBox.layoutParams = card.iconBox.layoutParams.apply { width = ctx.dpInt(64); height = ctx.dpInt(64) }
        card.icon.layoutParams = card.icon.layoutParams.apply { width = ctx.dpInt(52); height = ctx.dpInt(56) }
        card.icon.setImageResource(icon)
        card.icon.imageTintList = null
        card.icon.scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        card.iconBox.backgroundTintList = ColorStateList.valueOf(0xFFEDEDF5.toInt())
        card.label.setText(label)
        card.hindi.text = Language.hindi(requireContext(), label)
        card.hindi.isVisible = Language.showSecond()
        card.desc.setText(desc)
        card.root.isCheckable = false
        card.root.setOnClickListener { onClick() }
    }

    private fun open(mode: AppMode) {
        auth.start(mode)
        VenueTheme.setLook(if (mode == AppMode.WORKER) Look.WORKER else Look.VENUE)
        AuthSession.push(findNavController(), AuthSession.signInFor(mode))
    }
}
