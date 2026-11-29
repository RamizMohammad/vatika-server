package `in`.loopax.ramiz.eventflow.feature.auth

import android.os.Bundle
import android.view.View
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.format.Dates
import `in`.loopax.ramiz.eventflow.core.format.Money
import `in`.loopax.ramiz.eventflow.core.i18n.bilingual
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentOneTimeWelcomeBinding
import `in`.loopax.ramiz.eventflow.ui.theme.Look
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/** W05 Welcome for a one-time worker: which event, which team, until when, and the pay. */
class OneTimeWelcomeFragment : Fragment(R.layout.fragment_one_time_welcome) {

    private val b by viewBinding(FragmentOneTimeWelcomeBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        VenueTheme.setLook(Look.WORKER)
        b.seeWork.text = requireContext().bilingual(R.string.see_my_work)
        b.seeWork.setOnClickListener {
            val c = requireContext().container
            c.prefs.welcomedCode = c.prefs.workerCode
            AuthSession.go(findNavController(), R.id.workerHome)
        }
        load()
    }

    private fun load() {
        val c = requireContext().container
        b.state.showLoading()
        viewLifecycleOwner.lifecycleScope.launch {
            when (val r = apiCall { c.authFlowApi.workerMe() }) {
                is ApiResult.Ok -> {
                    val me = r.value
                    b.hello.text = getString(R.string.namaste_name, me.name.split(" ").first())
                    b.workingAt.text = getString(R.string.working_at_for, me.venue.name)
                    val start = Dates.parseDate(me.bookingStart)
                    val end = Dates.parseDate(me.bookingEnd)
                    val dates = when {
                        start == null -> null
                        end == null || end == start -> Dates.date(start)
                        else -> "${start.dayOfMonth}–${Dates.date(end)}"
                    }
                    b.event.text = listOfNotNull(me.bookingTitle, dates).joinToString(" · ").ifEmpty { me.venue.name }
                    b.department.isVisible = me.departmentName != null
                    b.department.text = me.departmentName
                    val till = Dates.parseInstant(me.validUntil)
                    b.validTill.isVisible = till != null
                    till?.let { b.validTill.text = getString(R.string.code_works_till, Dates.dateTime(it)) }
                    val amount = me.payAmount?.let { Money.inr(it) }
                    b.pay.isVisible = amount != null
                    if (amount != null) {
                        b.pay.text = getString(
                            when (me.payUnit) {
                                "per_day" -> R.string.pay_per_day
                                "per_event" -> R.string.pay_per_event
                                "per_month" -> R.string.pay_per_month
                                else -> R.string.pay_fixed
                            },
                            amount,
                        )
                    }
                    b.state.showContent()
                }
                is ApiResult.Err -> b.state.showError(r.error) { load() }
            }
        }
    }
}
