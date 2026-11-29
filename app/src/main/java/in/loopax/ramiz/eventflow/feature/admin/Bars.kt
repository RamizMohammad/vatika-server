package `in`.loopax.ramiz.eventflow.feature.admin

import androidx.annotation.DrawableRes
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import androidx.lifecycle.lifecycleScope
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import kotlinx.coroutines.launch
import `in`.loopax.ramiz.eventflow.databinding.ViewAdminTopBarBinding
import `in`.loopax.ramiz.eventflow.databinding.ViewTopBarBinding
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.venueLogo
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/** Inner screen bar: back, title, optional line and one action. */
fun ViewTopBarBinding.setUp(
    fragment: Fragment,
    title: CharSequence,
    subtitle: CharSequence? = null,
    @DrawableRes action: Int = 0,
    actionLabel: CharSequence? = null,
    onAction: (() -> Unit)? = null,
) {
    this.title.text = title
    this.subtitle.text = subtitle
    this.subtitle.isVisible = !subtitle.isNullOrBlank()
    back.setOnClickListener { fragment.findNavController().navigateUp() }
    this.barAction.isVisible = action != 0
    if (action != 0) {
        this.barAction.setImageResource(action)
        this.barAction.contentDescription = actionLabel
        this.barAction.setOnClickListener { onAction?.invoke() }
    }
}

/** Tab screen bar: venue logo, title, bell (A10 Updates), the person's initial (More). */
fun ViewAdminTopBarBinding.setUp(fragment: Fragment, title: CharSequence) {
    logo.venueLogo(VenueTheme.branding.value.logoUrl)
    this.title.text = title
    val name = AdminSession.me?.let { it.displayName ?: it.name }
    me.text = name?.trim()?.firstOrNull()?.uppercase() ?: ""
    bell.setOnClickListener { AuthSession.push(fragment.findNavController(), R.id.notifications) }
    paintBell(this)
    fragment.viewLifecycleOwner.lifecycleScope.launch {
        val r = apiCall { fragment.requireContext().container.updatesApi.unread() }
        if (r is ApiResult.Ok) { AdminSession.unread = r.value.unread; paintBell(this@setUp) }
    }
    me.setOnClickListener { AuthSession.go(fragment.findNavController(), R.id.more) }
}

/** The bell turns venue-coloured with a ringing icon while there are new updates. */
private fun paintBell(bar: ViewAdminTopBarBinding) {
    val on = AdminSession.unread > 0
    bar.bell.setImageResource(if (on) R.drawable.ic_notifications_active else R.drawable.ic_notifications)
    bar.bell.imageTintList = android.content.res.ColorStateList.valueOf(
        if (on) VenueTheme.current.primary else androidx.core.content.ContextCompat.getColor(bar.root.context, R.color.ef_ink_2),
    )
}
