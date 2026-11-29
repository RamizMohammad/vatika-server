package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentCodeSignInBinding
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/**
 * W01 (worker: employee code + phone) and C01 (family: booking code + phone). Same form, different
 * look and words. The code step that follows is OtpFragment.
 */
abstract class CodeSignInFragment(private val mode: AppMode) : Fragment(R.layout.fragment_code_sign_in) {

    protected val b by viewBinding(FragmentCodeSignInBinding::bind)
    protected val auth: AuthViewModel by activityViewModels()

    abstract fun dress()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        auth.start(mode)
        dress()
        if (auth.code.isNotEmpty()) b.code.setText(auth.code)
        if (auth.phone.isNotEmpty()) b.phone.setText(auth.phone.removePrefix("+91"))
        b.phone.setOnEditorActionListener { _, a, _ -> (a == EditorInfo.IME_ACTION_DONE).also { if (it) send() } }
        b.send.setOnClickListener { send() }
        b.back.setOnClickListener { findNavController().navigateUp() }
        b.back.isVisible = findNavController().previousBackStackEntry != null
        b.language.setOnClickListener { Language.set(if (Language.isHindi()) Language.ENGLISH else Language.HINDI) }
    }

    protected fun title(id: Int) {
        b.title.setText(id)
        b.titleHi.text = Language.hindi(requireContext(), id)
        b.titleHi.isVisible = Language.showSecond()
    }

    private fun send() {
        b.error.hideBanner()
        val code = cleanCode(b.code.text?.toString())
        if (code.length < 4) {
            b.codeLayout.error = getString(R.string.err_code_not_found)
            return
        }
        b.codeLayout.error = null
        val phone = indianPhone(b.phone.text?.toString())
        if (phone == null) {
            b.phoneLayout.error = getString(R.string.err_invalid_phone)
            return
        }
        b.phoneLayout.error = null
        auth.code = code
        auth.phone = phone
        b.send.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = auth.requestOtp()
            b.send.loading = false
            when (r) {
                is ApiResult.Ok -> AuthSession.push(findNavController(), R.id.otp)
                is ApiResult.Err -> {
                    b.error.showBanner(r.error)
                    if (mode == AppMode.WORKER && r.error.code == "code_ended") requireContext().container.prefs.clearWorker()
                }
            }
        }
    }
}

/** W01 Enter your code (worker). */
class WorkerSignInFragment : CodeSignInFragment(AppMode.WORKER) {
    override fun dress() {
        VenueTheme.setLook(Look.WORKER)
        b.hero.setImageResource(R.drawable.hero_stage)
        title(R.string.worker_title)
        b.codeLayout.hint = getString(R.string.field_code)
        b.codeLayout.helperText = getString(R.string.worker_code_help)
        b.codeLayout.placeholderText = "VV-4821"
        b.send.text = requireContext().bilingual(R.string.get_code)
        if (auth.code.isEmpty()) requireContext().container.prefs.workerCode?.let { auth.code = it }
        arguments?.getString(ARG_MESSAGE)?.let { b.error.showBanner(it) }
    }

    companion object {
        const val ARG_MESSAGE = "message"
    }
}

/** C01 Enter your booking code (family). */
class ClientSignInFragment : CodeSignInFragment(AppMode.CLIENT) {
    override fun dress() {
        VenueTheme.setLook(Look.VENUE)
        b.hero.setImageResource(R.drawable.hero_mandap)
        // The venue is known only if this phone was used for it before.
        val known = VenueTheme.branding.value
        if (known.name != null) {
            b.heroTitle.text = known.name
            b.heroLogo.isVisible = true
            b.heroLogo.venueLogo(known.logoUrl)
        }
        b.heroLine.isVisible = true
        b.heroLine.setText(R.string.client_tagline)
        title(R.string.client_title)
        b.codeLayout.hint = getString(R.string.field_booking_code)
        b.codeLayout.helperText = getString(R.string.client_code_help)
        b.codeLayout.placeholderText = "VVC-7310"
        b.send.text = requireContext().bilingual(R.string.get_code)
        b.send.minHeight = resources.getDimensionPixelSize(R.dimen.ef_tap)
    }
}
