package `in`.loopax.ramiz.eventflow.feature.admin.settings

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import coil.load
import coil.transform.CircleCropTransformation
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.DeviceOut
import `in`.loopax.ramiz.eventflow.feature.admin.MePatch
import `in`.loopax.ramiz.eventflow.feature.admin.PasswordIn
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.roleWord
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch

/** A64 My profile: name, phone, email, password, language, app lock, phones signed in, sign out. */
class MeFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.my_profile))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val me = AdminSession.refresh(c)
            if (me is ApiResult.Err) { b.state.showError(me.error) { load() }; return@launch }
            val devices = (apiCall { c.adminApi.myDevices() } as? ApiResult.Ok)?.value.orEmpty()
            show(devices)
            b.state.showContent()
        }
    }

    private fun show(devices: List<DeviceOut>) {
        val ctx = requireContext()
        val me = AdminSession.me ?: return
        val col = b.content
        col.removeAllViews()

        val head = col.padCard()
        val photo = ImageView(ctx)
        val size = ctx.dpInt(96)
        head.addView(photo, LinearLayout.LayoutParams(size, size).apply { gravity = Gravity.CENTER_HORIZONTAL })
        photo.setBackgroundResource(R.drawable.bg_tint_circle)
        photo.scaleType = ImageView.ScaleType.FIT_CENTER
        // No photo yet: the illustrated character for the person's role.
        photo.setImageResource(
            when (me.role) {
                "manager" -> R.drawable.char_manager
                "accountant" -> R.drawable.char_accountant
                else -> R.drawable.char_owner
            },
        )
        photo.contentDescription = me.name
        if (me.hasPhoto) photo.load(AdminUi.apiUrl(ctx, "admin/me/photo")) {
            transformations(CircleCropTransformation())
            listener(onSuccess = { _, _ -> photo.scaleType = ImageView.ScaleType.CENTER_CROP })
        }
        head.text(me.name, R.style.TextAppearance_EventFlow_Headline, top = 8).gravity = Gravity.CENTER
        head.text(getString(R.string.role_at_venue, getString(roleWord(me.role)), VenueTheme.branding.value.name ?: me.venue.name), R.style.TextAppearance_EventFlow_Body_Secondary).gravity = Gravity.CENTER

        val info = col.listCard(top = 16)
        info.addRow(R.drawable.ic_call, getString(R.string.field_phone), me.phone ?: "—", chevron = false)
        info.addRow(R.drawable.ic_contacts, getString(R.string.field_email), me.email ?: "—", chevron = false)
        info.addRow(R.drawable.ic_edit, getString(R.string.edit_profile)) { editProfile() }
        info.addRow(R.drawable.ic_key, getString(R.string.change_password)) { changePassword() }

        col.sectionTitle(getString(R.string.change_language))
        val lang = col.chipGroup(single = true, top = 0)
        lang.chip(getString(R.string.language_english), Language.ENGLISH, checked = !Language.isHindi())
        lang.chip(getString(R.string.language_hindi), Language.HINDI, checked = Language.isHindi())
        lang.onChecked { lang.checkedKey?.let { if (it != Language.currentTag()) Language.set(it) } }

        col.sectionTitle(getString(R.string.app_lock))
        val prefs = ctx.container.prefs
        val lock = col.padCard(top = 0)
        val method = when (prefs.appLockMethod) {
            "biometric" -> getString(R.string.lock_biometric)
            "pin" -> getString(R.string.lock_pin)
            else -> null
        }
        lock.switchRow(method ?: getString(R.string.app_lock), prefs.appLockEnabled, top = 0) { on ->
            if (on) {
                AuthSession.push(findNavController(), R.id.appLock)
            } else {
                ctx.confirm(getString(R.string.app_lock_off_q), getString(R.string.app_lock_off_line), getString(R.string.turn_off)) {
                    prefs.appLockMethod = null
                    prefs.lockPinHash = null
                    showSaved()
                    show(devices)
                }
                show(devices) // puts the switch back until they confirm
            }
        }

        col.sectionTitle("${getString(R.string.phones_signed_in)} · ${devices.size}")
        if (devices.isNotEmpty()) {
            val list = col.listCard()
            devices.forEach { d ->
                list.addRow(
                    R.drawable.ic_phone_in_talk,
                    d.name ?: getString(R.string.phone_unknown),
                    listOfNotNull(
                        if (d.thisPhone) getString(R.string.this_phone) else null,
                        Dates.parseInstant(d.lastSeenAt ?: d.createdAt)?.let { Dates.ago(it) },
                    ).joinToString(" · "),
                    tone = if (d.thisPhone) R.color.ef_status_done else null,
                    chevron = false,
                )
            }
        }
        if (devices.count { !it.thisPhone } > 0) col.button(getString(R.string.sign_out_other_phones), BrandButton.Role.OUTLINE, top = 8) {
            ctx.confirm(getString(R.string.sign_out_others_q), getString(R.string.sign_out_others_line), getString(R.string.sign_out_other_phones)) {
                viewLifecycleOwner.lifecycleScope.launch {
                    when (val r = apiCall { ctx.container.adminApi.signOutOthers() }) {
                        is ApiResult.Ok -> { showSaved(); load() }
                        is ApiResult.Err -> b.root.showError(r.error)
                    }
                }
            }
        }

        col.dangerButton(getString(R.string.sign_out), top = 24) {
            ctx.confirm(getString(R.string.sign_out_q), getString(R.string.sign_out_line), getString(R.string.sign_out)) {
                val nav = findNavController()
                viewLifecycleOwner.lifecycleScope.launch {
                    ctx.container.signOut()
                    AuthSession.go(nav, R.id.welcome)
                }
            }
        }
    }

    private fun dialogBox(): LinearLayout {
        val ctx = requireContext()
        return LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; val p = ctx.dpInt(20); setPadding(p, 0, p, 0) }
    }

    private fun editProfile() {
        val ctx = requireContext()
        val me = AdminSession.me ?: return
        val box = dialogBox()
        val name = box.input(getString(R.string.field_full_name), me.name)
        val call = box.input(getString(R.string.field_call_you), me.displayName, helper = getString(R.string.field_call_you_hint))
        val email = box.input(getString(R.string.field_email_optional), me.email, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.edit_profile)
            .setView(box)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (name.value.length < 2) { name.error = getString(R.string.err_name_short); return@setOnClickListener }
            val mail = email.value
            if (mail.isNotEmpty() && !android.util.Patterns.EMAIL_ADDRESS.matcher(mail).matches()) { email.error = getString(R.string.err_email_bad); return@setOnClickListener }
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { ctx.container.adminApi.editMe(MePatch(name.value, call.value, mail)) }) {
                    is ApiResult.Ok -> { AdminSession.set(r.value); dialog.dismiss(); showSaved(); load() }
                    is ApiResult.Err -> email.error = ErrorText.of(ctx, r.error)
                }
            }
        }
    }

    private fun changePassword() {
        val ctx = requireContext()
        val box = dialogBox()
        val pw = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val current = box.input(getString(R.string.current_password), null, pw)
        val next = box.input(getString(R.string.new_password), null, pw, helper = getString(R.string.password_rule))
        listOf(current, next).forEach { it.endIconMode = com.google.android.material.textfield.TextInputLayout.END_ICON_PASSWORD_TOGGLE }
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.change_password)
            .setView(box)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_save, null)
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (next.value.length < 8) { next.error = getString(R.string.err_password_short); return@setOnClickListener }
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { ctx.container.adminApi.changePassword(PasswordIn(current.value.ifBlank { null }, next.value)) }
                when {
                    r is ApiResult.Ok && r.value.isSuccessful -> { dialog.dismiss(); showSaved(getString(R.string.password_changed)) }
                    r is ApiResult.Ok -> current.error =
                        if (r.value.code() == 400) getString(R.string.err_wrong_password)
                        else ErrorText.of(ctx, ApiError.from(r.value.code(), r.value.errorBody()))
                    r is ApiResult.Err -> current.error = ErrorText.of(ctx, r.error)
                }
            }
        }
    }
}
