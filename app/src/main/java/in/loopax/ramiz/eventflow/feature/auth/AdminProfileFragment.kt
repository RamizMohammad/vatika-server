package `in`.loopax.ramiz.eventflow.feature.auth

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import coil.load
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.ui.ImageBytes
import `in`.loopax.ramiz.eventflow.core.ui.color
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentAdminProfileBinding
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/** A04 Set up your profile: first sign-in of an invited owner, manager or accountant. */
class AdminProfileFragment : Fragment(R.layout.fragment_admin_profile) {

    private val b by viewBinding(FragmentAdminProfileBinding::bind)

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let { upload(it) } }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val c = requireContext().container
        val session = c.sessions.current()
        val venue = VenueTheme.branding.value
        b.venueLogo.venueLogo(venue.logoUrl)
        b.venueName.text = venue.name.orEmpty()
        b.step.text = getString(R.string.step_of, 1, 2)
        b.progress.setIndicatorColor(VenueTheme.current.primary)
        b.roleLine.text = getString(R.string.you_are_role_of, getString(roleWord(session?.role)), venue.name.orEmpty())
        session?.name?.let { if (b.name.text.isNullOrEmpty()) b.name.setText(it) }

        b.password.doAfterTextChanged { showStrength(it?.toString().orEmpty()) }
        b.addPhoto.setOnClickListener { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        b.photo.setOnClickListener { b.addPhoto.performClick() }
        b.save.setOnClickListener { save() }

        // Fill in what the venue already knows.
        viewLifecycleOwner.lifecycleScope.launch {
            val me = apiCall { c.authFlowApi.adminMe() }
            if (me is ApiResult.Ok) {
                if (b.name.text.isNullOrEmpty()) b.name.setText(me.value.name)
                if (b.email.text.isNullOrEmpty()) me.value.email?.let { b.email.setText(it) }
                b.roleLine.text = getString(R.string.you_are_role_of, getString(roleWord(me.value.role)), me.value.venue.name)
            }
        }
    }

    private fun showStrength(p: String) {
        b.strengthRow.isVisible = p.isNotEmpty()
        val kinds = listOf(p.any { it.isLetter() }, p.any { it.isDigit() }, p.any { !it.isLetterOrDigit() }).count { it }
        val level = when {
            p.length < 8 -> 1
            p.length >= 12 && kinds >= 2 || kinds == 3 -> 3
            else -> 2
        }
        val (word, color) = when (level) {
            1 -> R.string.strength_weak to R.color.ef_status_stuck
            2 -> R.string.strength_okay to R.color.ef_status_waiting
            else -> R.string.strength_strong to R.color.ef_status_done
        }
        b.strength.setText(word)
        b.strength.setTextColor(requireContext().color(color))
        b.strengthBar.progress = level
        b.strengthBar.setIndicatorColor(requireContext().color(color))
    }

    private fun upload(uri: Uri) {
        val c = requireContext()
        b.photoProgress.isVisible = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.container.authFlowApi.adminPhoto(ImageBytes.part(ImageBytes.fromUri(c, uri))) }
            b.photoProgress.isVisible = false
            when (r) {
                is ApiResult.Ok -> {
                    b.photo.setPadding(0, 0, 0, 0)
                    b.photo.imageTintList = null
                    b.photo.scaleType = ImageView.ScaleType.CENTER_CROP
                    b.photo.load(uri)
                    b.addPhoto.setText(R.string.change_photo)
                }
                is ApiResult.Err -> view?.showError(getString(R.string.photo_upload_failed))
            }
        }
    }

    private fun save() {
        b.error.hideBanner()
        val name = b.name.text?.toString()?.trim().orEmpty()
        val call = b.callYou.text?.toString()?.trim().orEmpty()
        val email = b.email.text?.toString()?.trim().orEmpty()
        val password = b.password.text?.toString().orEmpty()
        var ok = true
        b.nameLayout.error = if (name.length < 2) getString(R.string.err_name_short).also { ok = false } else null
        b.emailLayout.error = if (email.isNotEmpty() && (!email.contains("@") || !email.contains("."))) getString(R.string.err_email_bad).also { ok = false } else null
        b.passwordLayout.error = if (password.length < 8) getString(R.string.err_password_short).also { ok = false } else null
        if (!ok) return

        val c = requireContext().container
        b.save.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall {
                c.authFlowApi.adminSetup(AdminSetupIn(name, call.ifEmpty { null }, email.ifEmpty { null }, password, c.device.asDeviceIn()))
            }
            b.save.loading = false
            when (r) {
                is ApiResult.Ok -> {
                    AuthSession.complete(c, AppMode.ADMIN, r.value)
                    AuthSession.go(findNavController(), AuthSession.nextAfterLogin(c, AppMode.ADMIN, r.value))
                }
                is ApiResult.Err -> b.error.showBanner(r.error)
            }
        }
    }
}
