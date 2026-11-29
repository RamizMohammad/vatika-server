package `in`.loopax.ramiz.eventflow.feature.admin.settings

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputLayout
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.showSaved
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.PermissionsOut
import `in`.loopax.ramiz.eventflow.feature.admin.RolePermissions
import `in`.loopax.ramiz.eventflow.feature.admin.StaffOut
import `in`.loopax.ramiz.eventflow.feature.admin.VenueProfilePatch
import `in`.loopax.ramiz.eventflow.feature.admin.VenueSettings
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.button
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.note
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.padCard
import `in`.loopax.ramiz.eventflow.feature.admin.pair
import `in`.loopax.ramiz.eventflow.feature.admin.people.InviteStaffFragment
import `in`.loopax.ramiz.eventflow.feature.admin.people.StaffFragment
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.stepper
import `in`.loopax.ramiz.eventflow.feature.admin.switchRow
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.math.BigDecimal

/** Loads the venue settings into [form]; saving sends the whole object back (PUT). */
abstract class VenueSettingsFragment(private val title: Int) : Fragment(R.layout.fragment_simple_list) {
    protected val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(title))
        load()
    }

    protected fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            when (val r = apiCall { c.adminApi.venueSettings() }) {
                is ApiResult.Ok -> {
                    b.content.removeAllViews()
                    form(r.value)
                    b.state.showContent()
                    val canEdit = AdminSession.can("settings.manage")
                    b.bottom.root.isVisible = canEdit
                    b.bottom.main.icon = null
                    b.bottom.main.text = requireContext().bilingual(R.string.action_save)
                    b.bottom.main.setOnClickListener { save(r.value) }
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    abstract fun form(s: VenueSettings)

    /** Return the settings to save, or null when something on the form is not right. */
    abstract fun collect(s: VenueSettings): VenueSettings?

    open suspend fun afterSave() = Unit

    private fun save(current: VenueSettings) {
        val next = collect(current) ?: return
        val c = requireContext().container
        b.bottom.main.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.setVenueSettings(next) }
            if (r is ApiResult.Ok) afterSave()
            b.bottom.main.loading = false
            when (r) {
                is ApiResult.Ok -> { showSaved(); findNavController().navigateUp() }
                is ApiResult.Err -> b.content.note(ErrorText.of(requireContext(), r.error), warn = true)
            }
        }
    }
}

/** A60 Booking rules: hold days, gap between events, family app days, hold reminder. */
class BookingRulesFragment : VenueSettingsFragment(R.string.booking_rules) {
    private lateinit var hold: () -> Int
    private lateinit var gap: () -> Int
    private lateinit var grace: () -> Int
    private lateinit var remind: () -> Int

    override fun form(s: VenueSettings) {
        val col = b.content
        val days = { n: Int -> getString(R.string.n_days_value, n) }
        hold = col.stepper(getString(R.string.hold_dates_for), getString(R.string.hold_dates_for_line), s.holdDays, 1, 60, format = days)
        gap = col.stepper(getString(R.string.gap_between), getString(R.string.gap_between_line), s.gapMinutes, 0, 720, step = 15, top = 12) { getString(R.string.n_min_value, it) }
        grace = col.stepper(getString(R.string.family_app_days), getString(R.string.family_app_days_line), s.clientGraceDays, 0, 365, top = 12, format = days)
        remind = col.stepper(getString(R.string.remind_hold), getString(R.string.remind_hold_line), s.holdReminderDays, 0, 30, top = 12, format = days)
    }

    override fun collect(s: VenueSettings) = s.copy(holdDays = hold(), gapMinutes = gap(), clientGraceDays = grace(), holdReminderDays = remind())
}

/** A61 Bill and invoice: GST on/off and rate, GSTIN, bank details, invoice terms, small preview. */
class BillSettingsFragment : VenueSettingsFragment(R.string.bill_and_invoice) {
    private var gst = false
    private lateinit var rate: com.google.android.material.chip.ChipGroup
    private lateinit var gstin: TextInputLayout
    private lateinit var bank: TextInputLayout
    private val terms = mutableListOf<TextInputLayout>()
    private var oldGstin: String? = null

    override fun form(s: VenueSettings) {
        val col = b.content
        gst = s.gstEnabled
        terms.clear()
        val card = col.padCard()
        lateinit var rateBox: LinearLayout
        card.switchRow(getString(R.string.charge_gst), gst, top = 0) { gst = it; rateBox.isVisible = it; preview() }
        rateBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL; isVisible = gst }
        card.addView(rateBox)
        rateBox.text(getString(R.string.gst_rate), R.style.TextAppearance_EventFlow_Label_Secondary, top = 12)
        rate = rateBox.chipGroup(single = true)
        val current = Money.parse(s.taxRate).stripTrailingZeros().toPlainString()
        listOf("5", "12", "18", "28").forEach { r -> rate.chip("$r%", r, checked = r == current || (current !in listOf("5", "12", "18", "28") && r == "18")) }
        rate.onChecked { preview() }
        gstin = rateBox.input(getString(R.string.field_gstin), null, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS, helper = getString(R.string.gstin_hint))
        viewLifecycleOwner.lifecycleScope.launch {
            (apiCall { requireContext().container.adminApi.venueProfile() } as? ApiResult.Ok)?.value?.gstin?.let { oldGstin = it; gstin.value = it }
        }

        col.sectionTitle(getString(R.string.bank_details))
        bank = col.input(getString(R.string.bank_details_hint), s.bankDetails, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, lines = 4, top = 0)

        col.sectionTitle(getString(R.string.invoice_terms))
        val termsBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(termsBox)
        fun addTerm(text: String?) {
            if (terms.size >= 12) return
            val f = termsBox.input(getString(R.string.term_hint), text, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, top = if (terms.isEmpty()) 0 else 8)
            f.endIconMode = TextInputLayout.END_ICON_CLEAR_TEXT
            terms += f
        }
        s.terms.orEmpty().forEach { addTerm(it) }
        if (terms.isEmpty()) addTerm(null)
        col.button(getString(R.string.add_line), BrandButton.Role.TEXT, R.drawable.ic_add, top = 4) { addTerm(null) }

        col.sectionTitle(getString(R.string.preview))
        previewBox = col.padCard(top = 0)
        preview()
    }

    private var previewBox: LinearLayout? = null

    /** Shows how GST changes a ₹1,00,000 line on the invoice. */
    private fun preview() {
        val box = previewBox ?: return
        box.removeAllViews()
        val base = BigDecimal(100000)
        box.pair(getString(R.string.preview_line), Money.inr(base), top = 0)
        if (gst) {
            val r = rate.checkedKey?.toBigDecimalOrNull() ?: BigDecimal(18)
            val tax = base.multiply(r).divide(BigDecimal(100))
            box.pair("${getString(R.string.gst)} ${r.toPlainString()}%", Money.inr(tax))
            box.pair(getString(R.string.total), Money.inr(base.add(tax)), strong = true, top = 8)
        } else {
            box.pair(getString(R.string.total), Money.inr(base), strong = true, top = 8)
        }
    }

    override fun collect(s: VenueSettings): VenueSettings? {
        val g = gstin.value.uppercase()
        if (g.isNotEmpty() && !Regex("^[0-9]{2}[A-Z0-9]{10}[0-9A-Z]{3}$").matches(g)) {
            gstin.error = getString(R.string.err_gstin); return null
        }
        return s.copy(
            gstEnabled = gst,
            taxRate = rate.checkedKey ?: s.taxRate,
            bankDetails = bank.value.ifBlank { null },
            terms = terms.map { it.value }.filter { it.isNotBlank() }.take(12),
        )
    }

    override suspend fun afterSave() {
        val g = gstin.value.uppercase()
        if (g != oldGstin.orEmpty()) apiCall { requireContext().container.adminApi.editVenueProfile(VenueProfilePatch(gstin = g)) }
    }
}

/** A63 Who can do what: switches per role (owner locked, workers explained), people in the role, Invite. */
class PermissionsFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var perms: PermissionsOut? = null
    private var staff: List<StaffOut> = emptyList()
    private val manager = mutableSetOf<String>()
    private val accountant = mutableSetOf<String>()
    private var role = "manager"
    private lateinit var box: LinearLayout

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.who_can_do_what))
        load()
    }

    private fun load() {
        b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            val st = if (AdminSession.can("staff.manage")) async { (apiCall { c.adminApi.staff() } as? ApiResult.Ok)?.value.orEmpty() } else null
            when (val r = apiCall { c.adminApi.permissions() }) {
                is ApiResult.Ok -> {
                    perms = r.value
                    manager.clear(); manager += r.value.roles.manager
                    accountant.clear(); accountant += r.value.roles.accountant
                    staff = st?.await().orEmpty()
                    build()
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }

    private fun build() {
        val col = b.content
        col.removeAllViews()
        val roles = col.chipGroup(single = true, top = 0)
        listOf("owner" to R.string.role_owner, "manager" to R.string.role_manager, "accountant" to R.string.role_accountant, "worker" to R.string.worker)
            .forEach { (k, l) -> roles.chip(getString(l), k, checked = k == role) }
        box = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(box)
        roles.onChecked { role = roles.checkedKey ?: "manager"; showRole() }
        showRole()

        val canEdit = AdminSession.can("permissions.manage")
        b.bottom.root.isVisible = canEdit
        b.bottom.main.icon = null
        b.bottom.main.text = requireContext().bilingual(R.string.action_save)
        b.bottom.main.setOnClickListener { save() }
    }

    private fun showRole() {
        box.removeAllViews()
        val canEdit = AdminSession.can("permissions.manage")
        when (role) {
            "worker" -> { box.note(getString(R.string.worker_perms), top = 16); return }
            "owner" -> box.note("🔒 " + getString(R.string.owner_locked), top = 16)
        }
        val set = when (role) {
            "manager" -> manager
            "accountant" -> accountant
            else -> null
        }
        val card = box.padCard(top = 16)
        ABILITIES.forEachIndexed { i, (key, label) ->
            val on = set?.contains(key) ?: true
            val sw: MaterialSwitch = card.switchRow(getString(label), on, top = if (i == 0) 0 else 8) { checked ->
                if (set != null) { if (checked) set += key else set -= key }
            }
            sw.isEnabled = set != null && canEdit
        }

        if (role == "manager" || role == "accountant") {
            box.sectionTitle(getString(R.string.people_in_role))
            val people = staff.filter { it.role == role }
            if (people.isEmpty()) box.text(getString(R.string.nobody_in_role), R.style.TextAppearance_EventFlow_Body_Secondary)
            else {
                val list = box.listCard()
                people.forEach { s ->
                    list.addRow(
                        R.drawable.ic_person, s.name, s.phone, endLine = getString(AdminUi.personStatus(s.status)),
                        photo = AdminUi.apiUrl(requireContext(), "admin/staff/${s.id}/photo"),
                    ) { AuthSession.push(findNavController(), R.id.staffDetail, bundleOf(StaffFragment.ARG_ID to s.id)) }
                }
            }
            if (AdminSession.can("staff.manage")) box.button(getString(R.string.invite), BrandButton.Role.TEXT, R.drawable.ic_person_add, top = 4) {
                AuthSession.push(findNavController(), R.id.inviteStaff, bundleOf(InviteStaffFragment.ARG_ROLE to role))
            }
        }
    }

    private fun save() {
        val c = requireContext().container
        // bookings.view always stays on, or the person could not open the app at all.
        val body = RolePermissions((manager + "bookings.view").sorted(), (accountant + "bookings.view").sorted())
        b.bottom.main.loading = true
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { c.adminApi.setPermissions(body) }
            b.bottom.main.loading = false
            when (r) {
                is ApiResult.Ok -> { showSaved(); findNavController().navigateUp() }
                is ApiResult.Err -> box.note(ErrorText.of(requireContext(), r.error), warn = true)
            }
        }
    }

    companion object {
        val ABILITIES = listOf(
            "bookings.create" to R.string.p_create_bookings,
            "bookings.cancel" to R.string.p_cancel_bookings,
            "money.view" to R.string.p_see_money,
            "money.edit" to R.string.p_money_edit,
            "money.pay" to R.string.p_money_pay,
            "reports.download" to R.string.p_reports,
            "tasks.manage" to R.string.p_tasks,
            "workers.manage" to R.string.p_workers,
            "settings.manage" to R.string.p_settings,
        )
    }
}
