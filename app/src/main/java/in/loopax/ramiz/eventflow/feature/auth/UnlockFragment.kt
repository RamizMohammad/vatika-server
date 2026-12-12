package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.security.AppLock
import `in`.loopax.ramiz.eventflow.core.security.BiometricGate
import `in`.loopax.ramiz.eventflow.core.security.LocalPin
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dp
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.ui.motion.kenBurns
import `in`.loopax.ramiz.eventflow.ui.motion.revealChildren
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentPinBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A06 Unlock: fingerprint/face or the 4-digit PIN. Opened at start-up, and again when the admin app
 * comes back after a while in the background (argument resume = true: success returns to where they were).
 */
class UnlockFragment : Fragment(R.layout.fragment_pin) {

    private val b by viewBinding(FragmentPinBinding::bind)
    private val resume: Boolean get() = arguments?.getBoolean(ARG_RESUME) ?: false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = requireContext().container
        b.logo.venueLogo()
        val first = c.sessions.current()?.name?.trim()?.split(" ")?.firstOrNull().orEmpty()
        b.title.text = getString(R.string.welcome_back_name, first)
        b.link.setText(R.string.sign_in_another_way)
        b.link.setOnClickListener { signInAgain() }

        val pinMode = c.prefs.appLockMethod == "pin"
        b.pad.isVisible = pinMode
        b.bigFingerprint.isVisible = !pinMode
        b.line.text = if (pinMode) "" else getString(R.string.unlock_subtitle)
        b.pad.onComplete = { checkPin(it) }
        b.bigFingerprint.setOnClickListener { askBiometric() }
        if (!pinMode && savedInstanceState == null) view.post { askBiometric() }
        dressUp(view, pinMode, animate = savedInstanceState == null)

        // Back leaves the app instead of skipping the lock.
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                requireActivity().finish()
            }
        })
    }

    /**
     * The welcome-back screen: the page sits on the soft aura, the venue's logo (or EventFlow's emblem)
     * floats in a glass circle ringed in gold, and the fingerprint button is a venue-coloured disc that
     * breathes gently, inviting a touch. Everything rises in on arrival.
     */
    private fun dressUp(view: View, pinMode: Boolean, animate: Boolean) {
        val ctx = requireContext()
        val brand = `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme.current
        view.background = `in`.loopax.ramiz.eventflow.ui.widget.AuraDrawable(ctx)

        b.logo.layoutParams = b.logo.layoutParams.apply { width = ctx.dpInt(96); height = ctx.dpInt(96) }
        b.logo.background = `in`.loopax.ramiz.eventflow.ui.widget.Glass.light(ctx)
        b.logo.strokeColor = android.content.res.ColorStateList.valueOf(brand.accent)
        b.logo.strokeWidth = ctx.dp(1.5f)
        val pad = ctx.dpInt(if (b.logo.scaleType == android.widget.ImageView.ScaleType.FIT_CENTER) 10 else 3)
        b.logo.setPadding(pad, pad, pad, pad)
        b.logo.elevation = ctx.dp(6f)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) b.logo.outlineSpotShadowColor = brand.primary

        if (!pinMode) {
            val fp = b.bigFingerprint
            fp.layoutParams = fp.layoutParams.apply { width = ctx.dpInt(128); height = ctx.dpInt(128) }
            fp.backgroundTintList = android.content.res.ColorStateList.valueOf(brand.primary)
            fp.iconTint = android.content.res.ColorStateList.valueOf(brand.onPrimary)
            fp.strokeColor = android.content.res.ColorStateList.valueOf(brand.accent)
            fp.strokeWidth = ctx.dpInt(3)
            fp.elevation = ctx.dp(12f)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                fp.outlineSpotShadowColor = brand.primary
                fp.outlineAmbientShadowColor = brand.primary
            }
            fp.kenBurns(scaleTo = 1.06f, periodMs = 2600)
        }
        if (animate) b.entry.revealChildren(delayMs = 60, stepMs = 70)
    }

    private fun askBiometric() {
        BiometricGate.unlock(this, onSuccess = { done() }, onFail = { cancelled ->
            if (!cancelled) {
                b.line.setText(R.string.unlock_failed)
                b.line.setTextColor(requireContext().color(R.color.ef_status_stuck))
            }
        })
    }

    private fun checkPin(pin: String) {
        val c = requireContext().container
        b.pad.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            val ok = withContext(Dispatchers.Default) { LocalPin.matches(c.prefs.lockPinHash, pin) }
            b.pad.isEnabled = true
            if (ok) {
                c.prefs.lockPinFails = 0
                done()
                return@launch
            }
            val fails = c.prefs.lockPinFails + 1
            c.prefs.lockPinFails = fails
            if (fails >= LocalPin.MAX_FAILS) {
                b.line.setText(R.string.pin_locked_signin)
                // Too many wrong PINs: forget the lock too, so it is set up again after signing in.
                c.prefs.clearLock()
                signInAgain()
                return@launch
            }
            b.pad.showError()
            b.line.text = getString(R.string.wrong_pin_left, LocalPin.MAX_FAILS - fails)
            b.line.setTextColor(requireContext().color(R.color.ef_status_stuck))
        }
    }

    private fun done() {
        AppLock.markUnlocked()
        if (resume) findNavController().popBackStack() else AuthSession.go(findNavController(), R.id.adminHome)
    }

    private fun signInAgain() {
        val c = requireContext().container
        val nav = findNavController()
        viewLifecycleOwner.lifecycleScope.launch {
            c.signOut()
            AuthSession.go(nav, R.id.adminSignIn)
        }
    }

    companion object {
        const val ARG_RESUME = "resume"
    }
}
