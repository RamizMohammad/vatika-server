package `in`.loopax.ramiz.eventflow.feature.admin.more

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import com.google.android.material.card.MaterialCardView
import `in`.loopax.ramiz.eventflow.BuildConfig
import `in`.loopax.ramiz.eventflow.R
import `in`.loopax.ramiz.eventflow.container
import `in`.loopax.ramiz.eventflow.core.i18n.Language
import `in`.loopax.ramiz.eventflow.core.ui.viewBinding
import `in`.loopax.ramiz.eventflow.databinding.FragmentSimpleListBinding
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.admin.addRow
import `in`.loopax.ramiz.eventflow.feature.admin.setUp
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.roleWord
import `in`.loopax.ramiz.eventflow.core.net.ApiResult
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.ui.confirm
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.feature.admin.AdminUi
import `in`.loopax.ramiz.eventflow.feature.admin.sectionTitle
import `in`.loopax.ramiz.eventflow.feature.admin.text
import `in`.loopax.ramiz.eventflow.feature.admin.listCard
import `in`.loopax.ramiz.eventflow.feature.admin.row
import `in`.loopax.ramiz.eventflow.feature.admin.onChecked
import `in`.loopax.ramiz.eventflow.feature.admin.checkedKey
import `in`.loopax.ramiz.eventflow.feature.admin.chip
import `in`.loopax.ramiz.eventflow.feature.admin.cardGrid
import `in`.loopax.ramiz.eventflow.feature.admin.segmented
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.feature.admin.GridItem
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/** Calm placeholder for tabs that arrive in later phases (Events: Phase 7). */
open class ComingSoonFragment(private val title: Int) : Fragment(R.layout.fragment_simple_list) {
    protected val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.root.isVisible = false
        b.tabBar.root.isVisible = true
        b.tabBar.setUp(this, getString(title))
        b.state.showEmpty(R.string.coming_next, art = R.drawable.ill_tasks)
    }
}

/** A53 More: me, then Business, People, Bookings and money, App. Items show only with the right permission. */
class MoreFragment : Fragment(R.layout.fragment_simple_list) {
    private val b by viewBinding(FragmentSimpleListBinding::bind)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        b.bar.root.isVisible = false
        b.tabBar.root.isVisible = true
        b.tabBar.setUp(this, getString(R.string.tab_more))
        b.state.showContent()
        build()
        viewLifecycleOwner.lifecycleScope.launch {
            AdminSession.ensure(requireContext().container)
            if (view != null) {
                b.tabBar.setUp(this@MoreFragment, getString(R.string.tab_more))
                build()
            }
        }
    }

    private fun go(dest: Int) = AuthSession.push(findNavController(), dest)

    private fun build() {
        val ctx = requireContext()
        val col = b.content
        col.removeAllViews()
        val me = AdminSession.me
        val venue = VenueTheme.branding.value.name ?: me?.venue?.name
        col.listCard().addRow(
            R.drawable.ic_person,
            me?.let { it.displayName ?: it.name } ?: "",
            me?.let { getString(R.string.role_at_venue, getString(roleWord(it.role)), venue.orEmpty()) },
            photo = if (me?.hasPhoto == true) AdminUi.apiUrl(ctx, "admin/me/photo") else null,
        ) { go(R.id.me) }

        val settings = AdminSession.can("settings.manage")
        val people = AdminSession.can("workers.manage") || AdminSession.can("staff.manage")
        val prefs = ctx.container.prefs
        val cols = prefs.moreColumns

        // 1 · 2 · 3 cards in a row, remembered on this phone.
        val switch = col.row(top = 16)
        switch.addView(android.widget.TextView(ctx).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_Label_Secondary); text = getString(R.string.cards_per_row)
        }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        switch.segmented(listOf("1" to "1", "2" to "2", "3" to "3"), cols.toString(), width = ctx.dpInt(156)) { k ->
            prefs.moreColumns = k.toInt(); build()
        }

        fun section(title: Int, items: List<GridItem>) {
            if (items.isEmpty()) return
            col.sectionTitle(getString(title))
            col.cardGrid(items, cols)
        }

        section(R.string.more_business, listOf(
            GridItem(R.drawable.ic_storefront, getString(R.string.venue_profile)) { go(R.id.venueProfile) },
            GridItem(R.drawable.ic_meeting_room, getString(R.string.spaces)) { go(R.id.spaces) },
            GridItem(R.drawable.ic_category, getString(R.string.departments)) { go(R.id.departments) },
        ))
        section(R.string.more_events_tasks, listOf(
            GridItem(R.drawable.ic_groups, getString(R.string.who_is_busy)) { go(R.id.busy) },
            GridItem(R.drawable.ic_view_list, getString(R.string.task_lists)) { go(R.id.taskLists) },
            GridItem(R.drawable.ic_task_alt, getString(R.string.task_rules)) { go(R.id.taskRules) },
            GridItem(R.drawable.ic_engineering, getString(R.string.dg_title)) { go(R.id.dgLog) },
        ))
        section(R.string.more_people, listOfNotNull(
            if (people) GridItem(R.drawable.ic_groups, getString(R.string.people)) { go(R.id.people) } else null,
            GridItem(R.drawable.ic_verified, getString(R.string.who_can_do_what)) { go(R.id.permissions) },
        ))
        section(R.string.more_bookings_money, listOfNotNull(
            GridItem(R.drawable.ic_campaign, getString(R.string.enquiries)) { go(R.id.enquiries) },
            GridItem(R.drawable.ic_event_available, getString(R.string.booking_rules)) { go(R.id.bookingRules) },
            if (settings || AdminSession.canSeeMoney) GridItem(R.drawable.ic_receipt_long, getString(R.string.bill_and_invoice)) { go(R.id.billSettings) } else null,
        ))
        section(R.string.more_app, listOfNotNull(
            GridItem(R.drawable.ic_translate, getString(R.string.change_language), if (Language.isHindi()) "हिन्दी" else "English") {
                Language.set(if (Language.isHindi()) Language.ENGLISH else Language.HINDI)
            },
            GridItem(R.drawable.ic_lock, getString(R.string.app_lock), getString(if (prefs.appLockEnabled) R.string.st_active else R.string.st_off)) { go(R.id.me) },
            GridItem(R.drawable.ic_notifications, getString(R.string.updates)) { go(R.id.notifications) },
            GridItem(R.drawable.ic_help, getString(R.string.help_whatsapp)) { help() },
            if (BuildConfig.DEBUG) GridItem(R.drawable.ic_settings, "Design check (debug)") { go(R.id.gallery) } else null,
            GridItem(R.drawable.ic_logout, getString(R.string.sign_out), tone = R.color.ef_status_stuck) {
                ctx.confirm(getString(R.string.sign_out_q), getString(R.string.sign_out_line), getString(R.string.sign_out)) {
                    val c = ctx.container
                    val nav = findNavController()
                    viewLifecycleOwner.lifecycleScope.launch {
                        c.signOut()
                        AuthSession.go(nav, R.id.welcome)
                    }
                }
            },
        ))
        fun web(url: String) = AdminUi.open(ctx, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        section(R.string.more_eventflow, listOf(
            GridItem(R.drawable.ic_help, getString(R.string.link_support)) { web(`in`.loopax.ramiz.eventflow.core.Links.SUPPORT) },
            GridItem(R.drawable.ic_lock, getString(R.string.link_privacy)) { web(`in`.loopax.ramiz.eventflow.core.Links.PRIVACY) },
            GridItem(R.drawable.ic_description, getString(R.string.link_terms)) { web(`in`.loopax.ramiz.eventflow.core.Links.TERMS) },
            GridItem(R.drawable.ic_language, getString(R.string.link_website)) { web(`in`.loopax.ramiz.eventflow.core.Links.WEBSITE) },
        ))
        col.text(getString(R.string.made_by), R.style.TextAppearance_EventFlow_Label_Secondary, top = 24).gravity = android.view.Gravity.CENTER
    }

    private fun help() {
        val ctx = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val r = apiCall { ctx.container.adminApi.help() }
            val url = (r as? ApiResult.Ok)?.value?.whatsappUrl
            if (url != null) AdminUi.whatsapp(ctx, url) else b.root.showError(getString(R.string.help_not_set))
        }
    }
}
