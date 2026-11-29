package `in`.loopax.ramiz.eventflow.ui.dev

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import coil.load
import `in`.loopax.ramiz.eventflow.BuildConfig
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.security.BiometricGate
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentGalleryBinding
import `in`.loopax.ramiz.eventflow.ui.theme.Branding
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * Phase 2 check screen. Everything here uses the shared pieces the real screens will use:
 * venue colours, Hindi, money, status pills, states, the API client and fingerprint unlock.
 */
class GalleryFragment : Fragment(R.layout.fragment_gallery) {

    private val b by viewBinding(FragmentGalleryBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.heroCompact.text = "Short form: ${Money.compact(BigDecimal(1850000))} · ${Money.compact(BigDecimal(23400000))}"
        b.baseUrl.text = "API: ${BuildConfig.API_BASE_URL}"

        // ------------------------------------------------ look
        val checkedLook = when (VenueTheme.look.value) {
            Look.ENTRY -> R.id.look_entry
            Look.WORKER -> R.id.look_worker
            Look.VENUE -> when (VenueTheme.branding.value.brandColor.uppercase()) {
                EMERALD -> R.id.look_emerald
                NAVY -> R.id.look_navy
                else -> R.id.look_wine
            }
        }
        b.looks.check(checkedLook)
        b.looks.setOnCheckedStateChangeListener { _, ids ->
            when (ids.firstOrNull()) {
                R.id.look_entry -> VenueTheme.setLook(Look.ENTRY)
                R.id.look_wine -> venue(WINE)
                R.id.look_emerald -> venue(EMERALD)
                R.id.look_navy -> venue(NAVY)
                R.id.look_worker -> VenueTheme.setLook(Look.WORKER)
            }
        }

        // ------------------------------------------------ language (recreates the screen)
        b.languages.check(if (Language.isHindi()) R.id.lang_hi else R.id.lang_en)
        b.languages.setOnCheckedStateChangeListener { _, ids ->
            val tag = if (ids.firstOrNull() == R.id.lang_hi) Language.HINDI else Language.ENGLISH
            if (tag != Language.currentTag()) Language.set(tag)
        }

        // ------------------------------------------------ buttons
        b.btnSaved.setOnClickListener { showSaved() }
        b.btnMain.setOnClickListener { it.showSaved("Main action pressed") }
        b.btnConfirm.setOnClickListener {
            requireContext().confirm(
                title = "Cancel this booking?",
                message = "The dates become free for others. Payments stay recorded.",
                confirmText = getString(R.string.action_yes_cancel),
            ) { view.showSaved("Cancelled (demo)") }
        }
        b.btnUnlock.setOnClickListener {
            when (BiometricGate.status(requireContext())) {
                BiometricGate.Status.READY -> BiometricGate.unlock(this, onSuccess = { view.showSaved("Unlocked") }, onFail = { cancelled ->
                    if (!cancelled) view.showSaved(getString(R.string.unlock_failed))
                })
                BiometricGate.Status.NOT_SET_UP -> view.showSaved(getString(R.string.unlock_not_set))
                BiometricGate.Status.NOT_AVAILABLE -> view.showSaved("This phone cannot use fingerprint or screen lock unlock.")
            }
        }

        // ------------------------------------------------ states
        b.states.setOnCheckedStateChangeListener { _, ids ->
            val retry = { b.states.check(R.id.st_content) }
            when (ids.firstOrNull()) {
                R.id.st_loading -> b.state.showLoading()
                R.id.st_empty -> b.state.showEmpty(R.string.state_empty_title, R.string.state_error_body, R.string.action_try_again) { retry() }
                R.id.st_error -> b.state.showError(ApiError(500, ApiError.SERVER, ""), retry)
                R.id.st_offline -> b.state.showOffline(retry)
                R.id.st_denied -> b.state.showNotAllowed()
                else -> b.state.showContent()
            }
        }

        // ------------------------------------------------ server
        b.btnHealth.setOnClickListener {
            b.serverResult.text = getString(R.string.state_loading)
            viewLifecycleOwner.lifecycleScope.launch {
                b.serverResult.text = when (val r = apiCall { requireContext().container.publicApi.health() }) {
                    is ApiResult.Ok -> "Server is ${r.value.status}"
                    is ApiResult.Err -> "${ErrorText.of(requireContext(), r.error)}  (${r.error.code})"
                }
            }
        }
        b.btnBrand.setOnClickListener {
            val slug = b.slug.text?.toString()?.trim().orEmpty()
            if (slug.isEmpty()) return@setOnClickListener
            b.serverResult.text = getString(R.string.state_loading)
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { requireContext().container.publicApi.branding(slug) }) {
                    is ApiResult.Ok -> {
                        VenueTheme.setBranding(Branding.from(r.value))
                        VenueTheme.setLook(Look.VENUE)
                        b.looks.clearCheck()
                        b.serverResult.text = "${r.value.name} · ${r.value.brandColor}" +
                            if (r.value.easyToRead) "" else " (colour is hard to read)"
                        b.logo.isVisible = r.value.logoUrl != null
                        r.value.logoUrl?.let { b.logo.load(it) }
                    }
                    is ApiResult.Err -> b.serverResult.text = "${ErrorText.of(requireContext(), r.error)}  (${r.error.code})"
                }
            }
        }
    }

    private fun venue(color: String) {
        VenueTheme.setBranding(VenueTheme.branding.value.copy(brandColor = color))
        VenueTheme.setLook(Look.VENUE)
    }

    private companion object {
        const val WINE = "#7A1631"
        const val EMERALD = "#1F6B4F"
        const val NAVY = "#1E3A6E"
    }
}
