package `in`.loopax.ramiz.eventflow.feature.admin.people

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.emptyArt
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.StaffOut
import `in`.loopax.ramiz.eventflow.feature.admin.WorkerOut
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.chipGroup
import `in`.loopax.ramiz.eventflow.feature.admin.input
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.value
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.roleWord
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** A47 People: managers and accountants, then workers by department, with search and chips. */
class PeopleFragment : Fragment(R.layout.fragment_simple_list) {

    private val b by viewBinding(FragmentSimpleListBinding::bind)
    private var workers: List<WorkerOut> = emptyList()
    private var staff: List<StaffOut> = emptyList()
    private lateinit var listBox: LinearLayout

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.setUp(this, getString(R.string.people))
        b.bottom.main.text = requireContext().bilingual(R.string.add_person)
        b.bottom.main.setOnClickListener { addPerson() }
        load()
    }

    private fun load() {
        if (workers.isEmpty() && staff.isEmpty()) b.state.showLoading()
        val c = requireContext().container
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(c)
            val canStaff = AdminSession.can("staff.manage")
            val canWorkers = AdminSession.can("workers.manage")
            b.bottom.root.isVisible = canStaff || canWorkers
            val s = if (canStaff) async { apiCall { c.adminApi.staff() } } else null
            val w = if (canWorkers) apiCall { c.adminApi.workers(includeEnded = true) } else null
            val sr = s?.await()
            val err = (w as? ApiResult.Err)?.error ?: (sr as? ApiResult.Err)?.error
            if (err != null && workers.isEmpty() && staff.isEmpty()) {
                b.state.showError(err) { load() }
                return@launch
            }
            if (!canStaff && !canWorkers) {
                b.state.showNotAllowed(); return@launch
            }
            workers = (w as? ApiResult.Ok)?.value.orEmpty()
            staff = (sr as? ApiResult.Ok)?.value.orEmpty().filter { it.role != "owner" }
            build()
            b.state.showContent()
        }
    }

    private fun build() {
        val col = b.content
        col.removeAllViews()
        val q = col.input(getString(R.string.search_people), query, InputType.TYPE_CLASS_TEXT, top = 0)
        q.setStartIconDrawable(R.drawable.ic_search)
        val chips = col.chipGroup(single = true)
        val options = buildList {
            add("" to R.string.chip_all)
            if (staff.isNotEmpty()) {
                add("manager" to R.string.chip_managers); add("accountant" to R.string.chip_accountants)
            }
            add("full_time" to R.string.chip_full_time)
            add("one_time" to R.string.chip_one_time)
            add("vendor" to R.string.chip_vendors)
        }
        options.forEach { (k, label) -> chips.chip(getString(label), k, checked = k == filter) }
        listBox = LinearLayout(requireContext()).apply { orientation = LinearLayout.VERTICAL }
        col.addView(listBox)
        chips.onChecked { filter = chips.checkedKey.orEmpty(); showList() }
        q.editText?.doAfterTextChanged { query = q.value; showList() }
        showList()
    }

    private fun matches(name: String, phone: String?): Boolean {
        val s = query.trim().lowercase()
        return s.isEmpty() || name.lowercase().contains(s) || phone.orEmpty().filter { it.isDigit() }.contains(s.filter { it.isDigit() }.ifEmpty { "\u0000" })
    }

    private fun showList() {
        listBox.removeAllViews()
        val ctx = requireContext()
        val shownStaff = staff.filter { (filter.isEmpty() || filter == it.role) && matches(it.name, it.phone) }
        val shownWorkers = workers.filter { w ->
            val f = when (filter) {
                "" -> true
                "full_time" -> !w.oneTime
                "one_time" -> w.oneTime
                "vendor" -> w.isOutsideVendor
                else -> false
            }
            f && matches(w.name, w.phone)
        }
        if (shownStaff.isEmpty() && shownWorkers.isEmpty()) {
            listBox.emptyArt(R.drawable.ill_people, getString(R.string.no_people), getString(R.string.no_people_line))
            return
        }
        if (shownStaff.isNotEmpty()) {
            listBox.text(getString(R.string.managers_accountants), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16, bottom = 6)
            val list = listBox.listCard()
            shownStaff.forEach { s ->
                list.addRow(
                    R.drawable.ic_person, s.name,
                    listOfNotNull(getString(roleWord(s.role)), s.phone).joinToString(" · "),
                    endLine = getString(AdminUi.personStatus(s.status)),
                    photo = AdminUi.apiUrl(ctx, "admin/staff/${s.id}/photo"),
                ) { AuthSession.push(findNavController(), R.id.staffDetail, bundleOf(StaffFragment.ARG_ID to s.id)) }
            }
        }
        shownWorkers.groupBy { it.departmentName }.toSortedMap(nullsLast(naturalOrder<String>())).forEach { (dept, ws) ->
            listBox.text(dept ?: getString(R.string.no_department), R.style.TextAppearance_EventFlow_Label_Secondary, top = 16, bottom = 6)
            val list = listBox.listCard()
            ws.forEach { w ->
                val tags = listOfNotNull(
                    w.jobTitle,
                    if (w.oneTime) Dates.parseInstant(w.validUntil)?.let { getString(R.string.one_time_till, Dates.date(it)) } ?: getString(R.string.one_time) else null,
                    if (w.isOutsideVendor) (w.vendorName ?: getString(R.string.outside_vendor)) else null,
                ).joinToString(" · ")
                list.addRow(
                    R.drawable.ic_person, w.name, tags.ifBlank { w.phone },
                    endLine = getString(AdminUi.personStatus(w.status, w.isExpired)),
                    photo = if (w.hasPhoto) AdminUi.apiUrl(ctx, "admin/workers/${w.id}/photo") else null,
                ) { AuthSession.push(findNavController(), R.id.workerProfile, bundleOf(WorkerProfileFragment.ARG_ID to w.id)) }
            }
        }
    }

    private fun addPerson() {
        val canStaff = AdminSession.can("staff.manage")
        val canWorkers = AdminSession.can("workers.manage")
        when {
            canStaff && canWorkers -> MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.add_person_q)
                .setItems(arrayOf(getString(R.string.worker), getString(R.string.manager_or_accountant))) { _, which ->
                    AuthSession.push(findNavController(), if (which == 0) R.id.addWorker else R.id.inviteStaff)
                }
                .show()
            canWorkers -> AuthSession.push(findNavController(), R.id.addWorker)
            canStaff -> AuthSession.push(findNavController(), R.id.inviteStaff)
        }
    }

    companion object {
        private var filter = ""
        private var query = ""
    }
}
