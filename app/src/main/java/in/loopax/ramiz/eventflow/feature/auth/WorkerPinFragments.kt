package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import android.view.View
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.security.BiometricGate
import `in`.loopax.ramiz.eventflow.core.security.LocalPin
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.session.SecureBox
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentPinBinding
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/** Keystore box for the worker's PIN, used only for 'Use fingerprint too'. */
internal val workerPinBox by lazy { SecureBox("eventflow_worker_pin_v1") }

/** W02 Quick sign-in with PIN, on the phone that already did the code once. */
class WorkerPinFragment : Fragment(R.layout.fragment_pin) {

    private val b by viewBinding(FragmentPinBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = requireContext().container
        VenueTheme.setLook(Look.WORKER)
        b.logo.venueLogo()
        b.title.text = getString(R.string.namaste_plain, c.prefs.workerName?.split(" ")?.firstOrNull().orEmpty())
        b.pad.bigKeys = true
        val canFinger = c.prefs.workerPinSealed != null && BiometricGate.status(requireContext()) == BiometricGate.Status.READY
        b.pad.showFingerprintKey = canFinger
        b.pad.onFingerprint = { fingerprint() }
        b.pad.onComplete = { signIn(it) }
        b.link.text = requireContext().bilingual(R.string.sign_in_with_code)
        b.link.setOnClickListener { withCode(null) }
        if (canFinger && savedInstanceState == null) view.post { fingerprint() }
    }

    private fun fingerprint() {
        val sealed = requireContext().container.prefs.workerPinSealed ?: return
        BiometricGate.unlock(this, onSuccess = {
            workerPinBox.decrypt(sealed)?.let { signIn(it) } ?: run { requireContext().container.prefs.workerPinSealed = null }
        }, onFail = { })
    }

    private fun signIn(pin: String) {
        val c = requireContext().container
        val code = c.prefs.workerCode ?: return withCode(null)
        b.pad.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.authFlowApi.workerPin(WorkerPinLoginIn(code, pin, c.device.id)) }
            b.pad.isEnabled = true
            when (r) {
                is ApiResult.Ok -> {
                    AuthSession.complete(c, AppMode.WORKER, r.value, code)
                    AuthSession.go(findNavController(), AuthSession.nextAfterLogin(c, AppMode.WORKER, r.value))
                }
                is ApiResult.Err -> when (r.error.code) {
                    "wrong_pin" -> {
                        b.pad.showError()
                        b.line.text = ErrorText.of(requireContext(), r.error)
                        b.line.setTextColor(requireContext().color(R.color.ef_status_stuck))
                    }
                    "pin_locked", "new_phone", "code_ended", "code_not_found", "account_disabled" -> {
                        if (r.error.code != "pin_locked") c.prefs.clearWorker()
                        withCode(ErrorText.of(requireContext(), r.error))
                    }
                    else -> {
                        b.pad.clear()
                        b.line.text = ErrorText.of(requireContext(), r.error)
                        b.line.setTextColor(requireContext().color(R.color.ef_status_stuck))
                    }
                }
            }
        }
    }

    private fun withCode(message: String?) {
        if (message == null) requireContext().container.prefs.workerHasPin = false
        AuthSession.go(findNavController(), R.id.workerSignIn, bundleOf(WorkerSignInFragment.ARG_MESSAGE to message))
    }
}

/** W04 Make a 4-digit PIN, with 'Use fingerprint too'. */
class WorkerSetPinFragment : Fragment(R.layout.fragment_pin) {

    private val b by viewBinding(FragmentPinBinding::bind)
    private var first: String? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        b.logo.venueLogo()
        b.pad.bigKeys = true
        b.pad.onComplete = { onPin(it) }
        val canFinger = BiometricGate.status(requireContext()) == BiometricGate.Status.READY
        b.fingerprintCard.isVisible = canFinger
        b.fingerprintSwitch.isChecked = canFinger
        b.link.isVisible = false
        ask(R.string.make_pin, R.string.make_pin_line)
    }

    private fun ask(title: Int, line: Int, error: Boolean = false) {
        b.title.setText(title)
        b.titleHi.text = Language.hindi(requireContext(), title)
        b.titleHi.isVisible = Language.showSecond()
        b.line.setText(line)
        b.line.setTextColor(requireContext().color(if (error) R.color.ef_status_stuck else R.color.ef_ink_2))
    }

    private fun onPin(pin: String) {
        val f = first
        when {
            f == null && LocalPin.tooEasy(pin) -> {
                b.pad.showError()
                ask(R.string.make_pin, R.string.pin_too_easy, error = true)
            }
            f == null -> {
                first = pin
                b.pad.clear()
                ask(R.string.enter_again, R.string.make_pin_line)
            }
            f != pin -> {
                first = null
                b.pad.showError()
                ask(R.string.make_pin, R.string.pin_mismatch, error = true)
            }
            else -> save(pin)
        }
    }

    private fun save(pin: String) {
        val c = requireContext().container
        b.pad.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.authFlowApi.workerSetPin(PinIn(pin)) }
            b.pad.isEnabled = true
            when (r) {
                is ApiResult.Ok -> {
                    c.prefs.workerHasPin = true
                    c.prefs.workerPinSealed = if (b.fingerprintSwitch.isChecked && b.fingerprintCard.isVisible) workerPinBox.encrypt(pin) else null
                    b.entry.isVisible = false
                    b.done.isVisible = true
                    b.doneTitle.text = requireContext().bilingual(R.string.pin_ready)
                    b.doneButton.text = requireContext().bilingual(R.string.go_home_short)
                    b.doneButton.setOnClickListener { AuthSession.go(findNavController(), AuthSession.nextForWorker(c, r.value)) }
                }
                is ApiResult.Err -> {
                    first = null
                    b.pad.showError()
                    b.title.setText(R.string.make_pin)
                    b.line.text = ErrorText.of(requireContext(), r.error)
                    b.line.setTextColor(requireContext().color(R.color.ef_status_stuck))
                }
            }
        }
    }
}
