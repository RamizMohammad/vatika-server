package `in`.loopax.ramiz.eventflow.feature.admin.people

import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.character
import `in`.loopax.ramiz.eventflow.feature.admin.Choice
import `in`.loopax.ramiz.eventflow.feature.admin.StaffInvite
import `in`.loopax.ramiz.eventflow.feature.admin.StaffInvited
import `in`.loopax.ramiz.eventflow.feature.admin.StaffOut
import `in`.loopax.ramiz.eventflow.feature.admin.StaffPatch
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.choiceCards
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.indianPhone
import `in`.loopax.ramiz.eventflow.feature.auth.roleWord
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.launch
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val MONEY_VIEW = "money.view"

private fun StaffOut.override(key: String): Boolean? = runCatching { overrides[key]?.jsonPrimitive?.booleanOrNull }.getOrNull()

/** A51 Add a manager or accountant, then 'Invite ready' with WhatsApp and Copy. */
class InviteStaffFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.invite_staff_title))
        b.state.showContent()
        val col = b.content
        lateinit var moneyBox: View
        val role = col.choiceCards(
            listOf(
                Choice("manager", R.string.role_manager, R.string.manager_line, R.drawable.ic_engineering),
                Choice("accountant", R.string.role_accountant, R.string.accountant_line, R.drawable.ic_account_balance),
            ),
            arguments?.getString(ARG_ROLE) ?: "manager",
        ) { moneyBox.isVisible = it == "manager" }
        val name = col.input(getString(R.string.field_full_name))
        val phone = col.input(getString(R.string.field_phone), null, InputType.TYPE_CLASS_PHONE)
        val email = col.input(getString(R.string.field_email_optional), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        var money = false
        val card = col.padCard(top = 16)
        card.switchRow(getString(R.string.can_see_money), false, top = 0) { money = it }
        card.text(getString(R.string.can_see_money_line), R.style.TextAppearance_EventFlow_Label_Secondary, top = 2)
        moneyBox = card.parent as View
        moneyBox.isVisible = role() == "manager"
        val error = col.text(null, R.style.TextAppearance_EventFlow_Label, top = 12, colorRes = R.color.ef_status_stuck)
        error.isVisible = false

        b.bottom.root.isVisible = true
        b.bottom.main.icon = null
        b.bottom.main.text = requireContext().bilingual(R.string.create_invite)
        b.bottom.main.setOnClickListener {
            error.isVisible = false
            if (name.value.length < 2) { name.error = getString(R.string.err_name_short); return@setOnClickListener }
            val p = indianPhone(phone.value) ?: run { phone.error = getString(R.string.err_invalid_phone); return@setOnClickListener }
            val mail = email.value.ifBlank { null }
            if (mail != null && !android.util.Patterns.EMAIL_ADDRESS.matcher(mail).matches()) { email.error = getString(R.string.err_email_bad); return@setOnClickListener }
            val body = StaffInvite(
                role = role(), name = name.value, phone = p, email = mail,
                overrides = if (role() == "manager" && money) mapOf(MONEY_VIEW to true) else emptyMap(),
            )
            val c = requireContext().container
            b.bottom.main.loading = true
            viewLifecycleOwner.lifecycleScope.launch {
                val r = apiCall { c.adminApi.inviteStaff(body) }
                b.bottom.main.loading = false
                when (r) {
                    is ApiResult.Ok -> ready(r.value)
                    is ApiResult.Err -> { error.text = ErrorText.of(requireContext(), r.error); error.isVisible = true }
                }
            }
        }
    }

    private fun ready(inv: StaffInvited) {
        val col = b.content
        col.removeAllViews()
        val first = inv.staff.name.split(" ").first()
        col.character(if (inv.staff.role == "accountant") R.drawable.char_accountant else R.drawable.char_manager, top = 16)
        col.text(getString(R.string.invite_ready, inv.staff.name), R.style.TextAppearance_EventFlow_Headline, top = 4).gravity = Gravity.CENTER
        col.text(getString(roleWord(inv.staff.role)), R.style.TextAppearance_EventFlow_Body_Secondary).gravity = Gravity.CENTER
        col.note(inv.invite.message, top = 24)
        col.text(getString(R.string.staff_signs_in, first), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8)
        col.button(getString(R.string.copy_message), BrandButton.Role.OUTLINE, R.drawable.ic_content_copy, top = 16) {
            copy(requireContext(), inv.invite.message); showSaved(getString(R.string.toast_copied))
        }
        col.button(getString(R.string.action_done), BrandButton.Role.TEXT, top = 8) { findNavController().navigateUp() }
        b.bottom.main.setIconResource(R.drawable.ic_chat)
        b.bottom.main.text = requireContext().bilingual(R.string.send_on_whatsapp)
        b.bottom.main.setOnClickListener { AdminUi.whatsapp(requireContext(), inv.invite.whatsappUrl, inv.staff.phone) }
    }

    companion object {
        const val ARG_ROLE = "role"
    }
}

/** One manager or accountant: role, 'Can see money', send the invite again, turn the account off. */
class StaffFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.manager_or_accountant))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.staff() }) {
                is ApiResult.Ok -> {
                    val s = r.value.firstOrNull { it.id == id }
                    if (s == null) b.state.showEmpty(R.string.err_not_found) else { show(s); b.state.showContent() }
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(s: StaffOut) {
        val ctx = requireContext()
        b.bar.setUp(this, s.name, getString(roleWord(s.role)))
        val col = b.content
        col.removeAllViews()
        val head = col.listCard()
        head.addRow(
            R.drawable.ic_person, s.name,
            listOfNotNull(s.phone, s.email).joinToString(" · "),
            endLine = getString(AdminUi.personStatus(s.status)),
            photo = AdminUi.apiUrl(ctx, "admin/staff/${s.id}/photo"),
        )
        Dates.parseInstant(s.lastLoginAt)?.let { col.text(getString(R.string.last_seen, Dates.ago(it)), R.style.TextAppearance_EventFlow_Label_Secondary, top = 8) }
        val actions = col.row(top = 12)
        actions.button(getString(R.string.call), BrandButton.Role.OUTLINE, R.drawable.ic_call) { AdminUi.call(ctx, s.phone) }
        actions.button(getString(R.string.whatsapp), BrandButton.Role.OUTLINE, R.drawable.ic_chat) { AdminUi.whatsapp(ctx, null, s.phone) }

        col.sectionTitle(getString(R.string.change_role))
        col.choiceCards(
            listOf(
                Choice("manager", R.string.role_manager, R.string.manager_line, R.drawable.ic_engineering),
                Choice("accountant", R.string.role_accountant, R.string.accountant_line, R.drawable.ic_account_balance),
            ),
            s.role,
        ) { patch(StaffPatch(role = it)) }

        if (s.role == "manager") {
            val card = col.padCard(top = 16)
            card.switchRow(getString(R.string.can_see_money), s.override(MONEY_VIEW) == true, top = 0) { on ->
                val next = s.overrides.keys.associateWith { k -> s.override(k) ?: false }.toMutableMap()
                if (on) next[MONEY_VIEW] = true else next.remove(MONEY_VIEW)
                patch(StaffPatch(overrides = next))
            }
            card.text(getString(R.string.can_see_money_line), R.style.TextAppearance_EventFlow_Label_Secondary, top = 2)
        }

        if (s.status == "invited") col.button(getString(R.string.send_code_again), BrandButton.Role.OUTLINE, R.drawable.ic_chat, top = 24) {
            viewLifecycleOwner.lifecycleScope.launch {
                when (val r = apiCall { ctx.container.adminApi.staffInvite(s.id) }) {
                    is ApiResult.Ok -> AdminUi.whatsapp(ctx, r.value.whatsappUrl, s.phone)
                    is ApiResult.Err -> b.root.showError(r.error)
                }
            }
        }
        if (s.status == "disabled") {
            col.note(getString(R.string.account_off), warn = true, top = 24)
            col.button(getString(R.string.turn_on_account), BrandButton.Role.OUTLINE, top = 8) { patch(StaffPatch(status = "active")) }
        } else {
            col.dangerButton(getString(R.string.turn_off_account), top = 24) {
                ctx.confirm(getString(R.string.turn_off_q, s.name), getString(R.string.turn_off_line), getString(R.string.turn_off_account)) {
                    patch(StaffPatch(status = "disabled"))
                }
            }
        }
    }

    private fun patch(body: StaffPatch) {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.editStaff(id, body) }) {
                is ApiResult.Ok -> { showSaved(); show(r.value) }
                is ApiResult.Err -> { b.root.showError(r.error); load() }
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
