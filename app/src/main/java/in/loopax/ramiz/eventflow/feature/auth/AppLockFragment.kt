package `in`.loopax.ramiz.eventflow.feature.auth

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.security.AppLock
import `in`.loopax.ramiz.eventflow.core.security.BiometricGate
import `in`.loopax.ramiz.eventflow.core.security.LocalPin
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentAppLockBinding
import `in`.loopax.ramiz.eventflow.databinding.ItemChoiceCardBinding
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A05 Keep it safe: fingerprint/face (recommended) or a 4-digit PIN to open the admin app. */
class AppLockFragment : Fragment(R.layout.fragment_app_lock) {

    private val b by viewBinding(FragmentAppLockBinding::bind)
    private var useBiometric = true
    private var firstPin: String? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val ctx = requireContext()
        val brand = VenueTheme.current
        b.step.text = getString(R.string.step_of, 2, 2)
        b.progress.setIndicatorColor(brand.primary)
        b.iconCircle.backgroundTintList = ColorStateList.valueOf(brand.primaryTint)
        b.lockIcon.imageTintList = ColorStateList.valueOf(brand.primary)

        val biometricReady = BiometricGate.status(ctx) == BiometricGate.Status.READY
        useBiometric = biometricReady
        option(b.optBiometric, R.drawable.ic_fingerprint, R.string.lock_biometric, R.string.recommended) { useBiometric = true; paint() }
        option(b.optPin, R.drawable.ic_key, R.string.lock_pin, 0) { useBiometric = false; paint() }
        b.optBiometric.desc.setTextColor(ctx.color(R.color.ef_accent))
        if (!biometricReady) {
            b.optBiometric.root.isEnabled = false
            b.optBiometric.root.alpha = 0.5f
            b.optBiometric.desc.setText(R.string.unlock_not_set)
            b.optBiometric.desc.setTextColor(ctx.color(R.color.ef_ink_2))
        }
        paint()

        b.turnOn.setOnClickListener { if (useBiometric) confirmBiometric() else showPin() }
        b.notNow.setOnClickListener {
            ctx.container.prefs.appLockAsked = true
            AuthSession.go(findNavController(), R.id.adminHome)
        }
        b.pinBack.setOnClickListener { showChoose() }
        b.pad.onComplete = { onPin(it) }
        b.goHome.setOnClickListener { AuthSession.go(findNavController(), R.id.adminHome) }
    }

    private fun option(card: ItemChoiceCardBinding, icon: Int, label: Int, desc: Int, onClick: () -> Unit) {
        card.icon.setImageResource(icon)
        card.label.setText(label)
        card.hindi.text = Language.hindi(requireContext(), label)
        card.hindi.isVisible = Language.showSecond()
        card.desc.isVisible = desc != 0
        if (desc != 0) card.desc.setText(desc)
        card.endIcon.setImageResource(R.drawable.ic_check_circle)
        card.root.setOnClickListener { onClick() }
    }

    private fun paint() {
        val ctx = requireContext()
        val brand = VenueTheme.current
        listOf(b.optBiometric to useBiometric, b.optPin to !useBiometric).forEach { (card, on) ->
            card.root.isChecked = on
            card.root.strokeColor = if (on) brand.primary else ctx.color(R.color.ef_hairline)
            card.root.strokeWidth = ctx.dpInt(if (on) 2 else 1)
            card.endIcon.isVisible = on
            card.endIcon.imageTintList = ColorStateList.valueOf(brand.primary)
            card.iconBox.backgroundTintList = ColorStateList.valueOf(brand.primaryTint)
            card.icon.imageTintList = ColorStateList.valueOf(brand.primary)
        }
    }

    private fun confirmBiometric() {
        BiometricGate.unlock(this, onSuccess = {
            val p = requireContext().container.prefs
            p.appLockMethod = "biometric"
            p.appLockAsked = true
            AppLock.markUnlocked()
            showDone()
        }, onFail = { cancelled ->
            if (!cancelled) b.error.showBanner(getString(R.string.unlock_failed))
        })
    }

    private fun showChoose() {
        firstPin = null
        b.pad.clear()
        b.choose.isVisible = true
        b.pinBox.isVisible = false
    }

    private fun showPin() {
        firstPin = null
        b.pad.clear()
        b.pinTitle.setText(R.string.make_pin)
        b.pinLine.setText(R.string.make_pin_line)
        b.pinLine.setTextColor(requireContext().color(R.color.ef_ink_2))
        b.choose.isVisible = false
        b.pinBox.isVisible = true
    }

    private fun onPin(pin: String) {
        val ctx = requireContext()
        val first = firstPin
        when {
            first == null && LocalPin.tooEasy(pin) -> {
                b.pad.showError()
                b.pinLine.setText(R.string.pin_too_easy)
                b.pinLine.setTextColor(ctx.color(R.color.ef_status_stuck))
            }
            first == null -> {
                firstPin = pin
                b.pad.clear()
                b.pinTitle.setText(R.string.enter_again)
                b.pinLine.setText(R.string.make_pin_line)
                b.pinLine.setTextColor(ctx.color(R.color.ef_ink_2))
            }
            first != pin -> {
                firstPin = null
                b.pad.showError()
                b.pinTitle.setText(R.string.make_pin)
                b.pinLine.setText(R.string.pin_mismatch)
                b.pinLine.setTextColor(ctx.color(R.color.ef_status_stuck))
            }
            else -> {
                b.pad.isEnabled = false
                viewLifecycleOwner.lifecycleScope.launch {
                    val hash = withContext(Dispatchers.Default) { LocalPin.hash(pin) }
                    val p = ctx.container.prefs
                    p.lockPinHash = hash
                    p.lockPinFails = 0
                    p.appLockMethod = "pin"
                    p.appLockAsked = true
                    AppLock.markUnlocked()
                    showDone()
                }
            }
        }
    }

    private fun showDone() {
        val name = requireContext().container.sessions.current()?.name?.trim()?.split(" ")?.firstOrNull().orEmpty()
        b.doneTitle.text = getString(R.string.all_set, name)
        b.choose.isVisible = false
        b.pinBox.isVisible = false
        b.done.isVisible = true
    }
}
