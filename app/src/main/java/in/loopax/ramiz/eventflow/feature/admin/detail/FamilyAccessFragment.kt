package `in`.loopax.ramiz.eventflow.feature.admin.detail

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.BookingPatchIn
import `in`.loopax.ramiz.eventflow.feature.admin.ClientAccessOut
import `in`.loopax.ramiz.eventflow.feature.admin.ContactIn
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.dangerButton
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.indianPhone
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** A26 Family app access: the code, the family numbers, what the family can see, and a new code. */
class FamilyAccessFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private val id: String get() = requireArguments().getString(ARG_ID)!!

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.family_app))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            val bk = async { apiCall { c.adminApi.booking(id) } }
            val r = apiCall { c.adminApi.clientAccess(id) }
            val booking = (bk.await() as? ApiResult.Ok)?.value
            when (r) {
                is ApiResult.Ok -> {
                    show(r.value, booking?.showPhotos ?: true, booking?.showPayments ?: true)
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun show(a: ClientAccessOut, photos: Boolean, payments: Boolean) {
        val canEdit = AdminSession.canCreate
        val col = b.content
        col.removeAllViews()

        val card = col.padCard()
        card.text(getString(R.string.family_code), R.style.TextAppearance_EventFlow_Label_Secondary).gravity = Gravity.CENTER
        card.text(a.clientCode, R.style.TextAppearance_EventFlow_MetricLarge, top = 4).apply {
            gravity = Gravity.CENTER
            letterSpacing = 0.1f
            fontFeatureSettings = "tnum"
        }
        Dates.parseInstant(a.validUntil)?.let { card.text(getString(R.string.works_until, Dates.date(it)), R.style.TextAppearance_EventFlow_Label_Secondary).gravity = Gravity.CENTER }
        val actions = card.row(top = 12)
        actions.button(getString(R.string.action_copy), BrandButton.Role.OUTLINE, R.drawable.ic_content_copy) {
            val cm = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("code", a.clientCode))
            showSaved()
        }
        actions.button(getString(R.string.whatsapp), icon = R.drawable.ic_chat) { AdminUi.whatsapp(requireContext(), a.invite.whatsappUrl) }

        col.sectionTitle(getString(R.string.family_numbers))
        val list = col.listCard()
        a.contacts.forEach { ct ->
            list.addRow(
                R.drawable.ic_person, ct.name, ct.phone,
                endLine = if (ct.isPrimary) getString(R.string.main_contact) else null,
                action = if (canEdit && !ct.isPrimary) getString(R.string.remove) else null,
                onAction = {
                    requireContext().confirm(getString(R.string.remove) + "?", "${ct.name} · ${ct.phone}", getString(R.string.remove)) {
                        call { requireContext().container.adminApi.removeContact(id, ct.id) }
                    }
                },
            )
        }
        if (canEdit) col.button(getString(R.string.add_number), BrandButton.Role.TEXT, R.drawable.ic_person_add, top = 4) { addNumber() }

        col.sectionTitle(getString(R.string.status))
        val sw = col.padCard()
        sw.switchRow(getString(R.string.show_photos_family), photos, top = 0) { on -> patch(BookingPatchIn(showPhotos = on)) }
        sw.switchRow(getString(R.string.show_payments_family), payments) { on -> patch(BookingPatchIn(showPayments = on)) }
        if (!canEdit) for (i in 0 until sw.childCount) sw.getChildAt(i).isEnabled = false

        if (canEdit) col.dangerButton(getString(R.string.make_new_code), top = 24) {
            requireContext().confirm(R.string.make_new_code_q, R.string.make_new_code_line, R.string.make_new_code) {
                call { requireContext().container.adminApi.newClientCode(id) }
            }
        }
    }

    private fun addNumber() {
        val ctx = requireContext()
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val p = ctx.dpInt(20); setPadding(p, 0, p, 0)
        }
        val name = box.input(getString(R.string.field_name))
        val phone = box.input(getString(R.string.field_phone), type = InputType.TYPE_CLASS_PHONE)
        val dialog = MaterialAlertDialogBuilder(ctx)
            .setTitle(R.string.add_number)
            .setView(box)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.add, null)
            .show()
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            val p = indianPhone(phone.value)
            when {
                name.value.isBlank() -> name.error = getString(R.string.err_customer_name)
                p == null -> phone.error = getString(R.string.err_invalid_phone)
                else -> {
                    dialog.dismiss()
                    call { ctx.container.adminApi.addContact(id, ContactIn(name.value, p)) }
                }
            }
        }
    }

    private fun call(block: suspend () -> ClientAccessOut) {
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { block() }) {
                is ApiResult.Ok -> {
                    showSaved(); load()
                }
                is ApiResult.Err -> b.root.showError(r.error)
            }
        }
    }

    private fun patch(body: BookingPatchIn) {
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.adminApi.editBooking(id, body) }) {
                is ApiResult.Ok -> showSaved()
                is ApiResult.Err -> {
                    b.root.showError(r.error); load()
                }
            }
        }
    }

    companion object {
        const val ARG_ID = "id"
    }
}
