package `in`.loopax.ramiz.eventflow.core.security

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import `in`.loopax.ramiz.eventflow.R

/**
 * Fingerprint / face / phone PIN unlock (A05 Keep it safe, A06 Unlock).
 * Phone PIN is always allowed as a fallback, so people without a fingerprint are not locked out.
 */
object BiometricGate {

    enum class Status { READY, NOT_SET_UP, NOT_AVAILABLE }

    private val allowed: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    fun status(context: Context): Status = when (BiometricManager.from(context).canAuthenticate(allowed)) {
        BiometricManager.BIOMETRIC_SUCCESS -> Status.READY
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> Status.NOT_SET_UP
        else -> Status.NOT_AVAILABLE
    }

    fun unlock(fragment: Fragment, onSuccess: () -> Unit, onFail: (cancelled: Boolean) -> Unit) =
        prompt(fragment.requireActivity(), BiometricPrompt(fragment, ContextCompat.getMainExecutor(fragment.requireContext()), callback(onSuccess, onFail)))

    fun unlock(activity: FragmentActivity, onSuccess: () -> Unit, onFail: (cancelled: Boolean) -> Unit) =
        prompt(activity, BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback(onSuccess, onFail)))

    private fun prompt(context: Context, prompt: BiometricPrompt) {
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(context.getString(R.string.unlock_title))
            .setSubtitle(context.getString(R.string.unlock_subtitle))
            .setAllowedAuthenticators(allowed)
            .setConfirmationRequired(false)
            .build()
        prompt.authenticate(info)
    }

    private fun callback(onSuccess: () -> Unit, onFail: (Boolean) -> Unit) = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            val cancelled = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                errorCode == BiometricPrompt.ERROR_CANCELED
            onFail(cancelled)
        }
        // onAuthenticationFailed = one wrong finger; the system prompt stays open and lets them retry.
    }
}
