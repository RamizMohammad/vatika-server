package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.BuildConfig
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentOtpBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A02 Enter the 6-digit code (also the code step of W01 and C01), then the welcome card:
 * admin 'Found your venue', worker 'Namaste Rahul!', family 'Welcome, Pooja ji'.
 */
class OtpFragment : Fragment(R.layout.fragment_otp) {

    private val b by viewBinding(FragmentOtpBinding::bind)
    private val auth: AuthViewModel by activityViewModels()
    private var ticker: Job? = null
    private var verifying = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val otp = auth.otp ?: run { findNavController().navigateUp(); return }
        val c = requireContext()

        b.sentTo.text = getString(
            when (otp.channel) {
                "email" -> R.string.otp_sent_email
                "sms" -> R.string.otp_sent_sms
                else -> R.string.otp_sent_whatsapp
            },
            otp.sentTo,
        )
        b.verify.text = c.bilingual(if (auth.mode == AppMode.WORKER) R.string.check else R.string.verify)
        if (auth.mode == AppMode.WORKER) b.verify.minHeight = resources.getDimensionPixelSize(R.dimen.ef_tap_worker)
        showDevCode(otp.devCode)

        b.otp.onChange = { b.error.hideBanner() }
        b.otp.onComplete = { verify(it) }
        b.verify.setOnClickListener { if (b.otp.value.length == 6) verify(b.otp.value) else b.otp.focus() }
        b.resend.setOnClickListener { resend() }
        b.back.setOnClickListener { findNavController().navigateUp() }
        startTicker()
        b.otp.focus()
    }

    private fun showDevCode(code: String?) {
        // Only when the server runs with OTP_DEBUG_ECHO=true, and only in debug builds.
        b.devCode.isVisible = BuildConfig.DEBUG && code != null
        if (code != null) {
            b.devCode.text = getString(R.string.dev_code, code)
            b.devCode.setOnClickListener { b.otp.setValue(code) }
        }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = viewLifecycleOwner.lifecycleScope.launch {
            while (true) {
                val wait = auth.resendWaitSeconds()
                if (wait <= 0) {
                    b.resend.isEnabled = true
                    b.resend.text = getString(R.string.resend)
                    break
                }
                b.resend.isEnabled = false
                b.resend.text = getString(R.string.resend_in, "0:%02d".format(wait))
                delay(1000)
            }
        }
    }

    private fun resend() {
        b.resend.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = auth.requestOtp()) {
                is ApiResult.Ok -> {
                    b.otp.clear()
                    b.otp.setError(false)
                    b.error.hideBanner()
                    showDevCode(r.value.devCode)
                    view?.showSaved(getString(R.string.otp_resent))
                }
                is ApiResult.Err -> b.error.showBanner(r.error)
            }
            startTicker()
        }
    }

    private fun verify(code: String) {
        if (verifying) return
        verifying = true
        b.verify.loading = true
        b.otp.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val r = auth.verify(code)
            verifying = false
            b.verify.loading = false
            b.otp.isEnabled = true
            when (r) {
                is ApiResult.Ok -> showWelcome(r.value)
                is ApiResult.Err -> {
                    b.otp.setError(true)
                    b.otp.clear()
                    b.error.showBanner(r.error)
                    if (r.error.code in setOf("otp_expired", "otp_attempts", "otp_used")) b.resend.isEnabled = true
                    b.otp.focus()
                }
            }
        }
    }

    private suspend fun showWelcome(login: LoginOut) {
        val c = requireContext()
        b.enter.isVisible = false
        b.done.isVisible = true
        b.doneLogo.venueLogo(login.venue?.logoUrl)
        b.doneContinue.text = c.bilingual(R.string.continue_next)
        when (auth.mode) {
            AppMode.ADMIN -> {
                b.doneKicker.text = getString(R.string.found_venue)
                b.doneTitle.text = login.venue?.name
                b.doneLine.text = login.venue?.tagline ?: ""
                b.doneLine2.isVisible = true
                b.doneLine2.text = getString(R.string.you_are_role, getString(roleWord(login.role)))
            }
            AppMode.WORKER -> {
                b.doneTitle.text = getString(R.string.namaste_name, firstName(login.name))
                b.doneLine.text = getString(R.string.you_work_at, login.venue?.name.orEmpty())
                if (login.nextStep == "home" || login.nextStep == "set_pin" || login.nextStep == "register_photo") {
                    val me = apiCall { c.container.authFlowApi.workerMe() }
                    if (me is ApiResult.Ok) {
                        me.value.departmentName?.let { b.doneLine.text = getString(R.string.you_work_in, it) }
                    }
                }
                b.doneContinue.minHeight = resources.getDimensionPixelSize(R.dimen.ef_tap_worker)
            }
            AppMode.CLIENT -> {
                b.doneTitle.text = getString(R.string.welcome_ji, firstName(login.name))
                b.doneContinue.text = c.bilingual(R.string.open_celebration)
                val me = apiCall { c.container.authFlowApi.clientMe() }
                if (me is ApiResult.Ok) {
                    val start = Dates.parseDate(me.value.startDate)
                    val end = Dates.parseDate(me.value.endDate)
                    val dates = when {
                        start == null -> ""
                        end == null || end == start -> Dates.date(start)
                        else -> "${Dates.dayShort(start).substringAfter(", ")} – ${Dates.date(end)}"
                    }
                    b.doneLine.text = listOf(me.value.title, dates).filter { it.isNotBlank() }.joinToString(" · ")
                } else {
                    b.doneLine.text = login.venue?.name.orEmpty()
                }
            }
        }
        b.doneContinue.setOnClickListener {
            AuthSession.go(findNavController(), AuthSession.nextAfterLogin(c.container, auth.mode, login))
        }
    }

    private fun firstName(name: String?): String = name?.trim()?.split(" ")?.firstOrNull().orEmpty()
}
