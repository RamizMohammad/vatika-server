package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentAdminPasswordBinding
import kotlinx.coroutines.launch

/** A03 Sign in with password (after the profile is set up once). */
class AdminPasswordFragment : Fragment(R.layout.fragment_admin_password) {

    private val b by viewBinding(FragmentAdminPasswordBinding::bind)
    private val auth: AuthViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        auth.mode = AppMode.ADMIN
        if (auth.identifier.isNotEmpty()) b.identifier.setText(auth.identifier)
        b.back.setOnClickListener { findNavController().navigateUp() }
        b.useCode.setOnClickListener { findNavController().navigateUp() }
        b.forgot.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.forgot_password)
                .setMessage(R.string.forgot_password_help)
                .setPositiveButton(R.string.action_ok, null)
                .show()
        }
        b.password.setOnEditorActionListener { _, a, _ -> (a == EditorInfo.IME_ACTION_DONE).also { if (it) signIn() } }
        b.signIn.setOnClickListener { signIn() }
    }

    private fun signIn() {
        b.error.hideBanner()
        val raw = b.identifier.text?.toString()?.trim().orEmpty()
        val id = if (raw.contains("@")) raw else indianPhone(raw)
        if (id == null) {
            b.identifierLayout.error = getString(R.string.err_invalid_phone)
            return
        }
        b.identifierLayout.error = null
        val password = b.password.text?.toString().orEmpty()
        if (password.isEmpty()) {
            b.passwordLayout.error = getString(R.string.err_wrong_password)
            return
        }
        b.passwordLayout.error = null
        b.signIn.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = auth.adminPassword(id, password)
            b.signIn.loading = false
            when (r) {
                is ApiResult.Ok -> AuthSession.go(findNavController(), AuthSession.nextAfterLogin(requireContext().container, AppMode.ADMIN, r.value))
                is ApiResult.Err -> if (r.error.code == "choose_venue") {
                    val venues = AuthViewModel.venuesFrom(r.error)
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.which_venue)
                        .setItems(venues.map { it.name }.toTypedArray()) { _, i ->
                            auth.venueSlug = venues[i].slug
                            signIn()
                        }
                        .show()
                } else {
                    b.error.showBanner(r.error)
                }
            }
        }
    }
}
