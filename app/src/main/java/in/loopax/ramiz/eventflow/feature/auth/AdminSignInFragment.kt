package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import `in`.loopax.ramiz.eventflow.ui.motion.kenBurns
import `in`.loopax.ramiz.eventflow.ui.motion.rise
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.VenueBrief
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentAdminSignInBinding
import `in`.loopax.ramiz.eventflow.databinding.ItemVenueChoiceBinding
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/** A01 Sign in to your venue: phone or email, then a code. Two venues -> 'Which venue?'. */
class AdminSignInFragment : Fragment(R.layout.fragment_admin_sign_in) {

    private val b by viewBinding(FragmentAdminSignInBinding::bind)
    private val auth: AuthViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        auth.start(AppMode.ADMIN)
        VenueTheme.setLook(Look.VENUE)
        b.titleHi.text = Language.hindi(requireContext(), R.string.admin_title)
        b.titleHi.isVisible = Language.showSecond()
        b.send.text = requireContext().bilingual(R.string.send_code)

        // The hero breathes, the venue (or EventFlow) sits on a glass chip over it, and the form rises in.
        b.hero.kenBurns()
        b.brand.background = `in`.loopax.ramiz.eventflow.ui.widget.Glass.dark(requireContext(), -1f)
        b.logo.venueLogo()
        b.brandName.text = `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme.branding.value.name ?: getString(R.string.brand_wordmark)
        if (savedInstanceState == null) {
            b.brand.rise(delayMs = 80)
            b.sheet.rise(delayMs = 140, distance = requireContext().resources.displayMetrics.density * 40f)
        }

        b.kind.check(if (auth.identifierIsEmail) R.id.kind_email else R.id.kind_phone)
        showKind(auth.identifierIsEmail)
        b.kind.addOnButtonCheckedListener { _, id, checked -> if (checked) showKind(id == R.id.kind_email) }
        if (auth.identifier.isNotEmpty()) {
            if (auth.identifierIsEmail) b.email.setText(auth.identifier) else b.phone.setText(auth.identifier.removePrefix("+91"))
        }

        b.phone.setOnEditorActionListener { _, a, _ -> (a == EditorInfo.IME_ACTION_DONE).also { if (it) send() } }
        b.email.setOnEditorActionListener { _, a, _ -> (a == EditorInfo.IME_ACTION_DONE).also { if (it) send() } }
        b.send.setOnClickListener { send() }
        b.password.setOnClickListener { AuthSession.push(findNavController(), R.id.adminPassword) }
        b.back.setOnClickListener { findNavController().navigateUp() }
        b.venuesBack.setOnClickListener { showVenues(emptyList()) }
    }

    private fun showKind(email: Boolean) {
        auth.identifierIsEmail = email
        b.phoneLayout.isVisible = !email
        b.emailLayout.isVisible = email
        b.error.hideBanner()
    }

    private fun send() {
        b.error.hideBanner()
        val id = if (auth.identifierIsEmail) {
            val e = b.email.text?.toString()?.trim().orEmpty()
            if (!e.contains("@") || !e.contains(".")) {
                b.emailLayout.error = getString(R.string.err_email_bad)
                return
            }
            b.emailLayout.error = null
            e
        } else {
            val p = indianPhone(b.phone.text?.toString())
            if (p == null) {
                b.phoneLayout.error = getString(R.string.err_invalid_phone)
                return
            }
            b.phoneLayout.error = null
            p
        }
        auth.identifier = id
        auth.venueSlug = null
        request()
    }

    private fun request() {
        b.send.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = auth.requestOtp()
            b.send.loading = false
            when (r) {
                is ApiResult.Ok -> AuthSession.push(findNavController(), R.id.otp)
                is ApiResult.Err -> if (r.error.code == "choose_venue") {
                    showVenues(AuthViewModel.venuesFrom(r.error))
                } else {
                    b.error.showBanner(r.error)
                }
            }
        }
    }

    private fun showVenues(list: List<VenueBrief>) {
        b.form.isVisible = list.isEmpty()
        b.venuesBox.isVisible = list.isNotEmpty()
        b.venues.removeAllViews()
        list.forEach { v ->
            val row = ItemVenueChoiceBinding.inflate(LayoutInflater.from(requireContext()), b.venues, false)
            row.name.text = v.name
            row.line.text = v.tagline.orEmpty()
            row.line.isVisible = !v.tagline.isNullOrBlank()
            row.logo.venueLogo(v.logoUrl)
            row.root.setOnClickListener {
                auth.venueSlug = v.slug
                showVenues(emptyList())
                request()
            }
            b.venues.addView(row.root)
        }
    }
}
