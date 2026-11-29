package `in`.loopax.ramiz.eventflow

import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.fragment.NavHostFragment
import `in`.loopax.ramiz.eventflow.core.net.ApiError
import `in`.loopax.ramiz.eventflow.core.security.AppLock
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.session.SessionEvent
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.padForSystemBars
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.databinding.ActivityMainBinding
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.UnlockFragment
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import kotlinx.coroutines.launch

/**
 * The one activity. Screens are fragments in res/navigation/nav_graph.xml, starting at the splash (E01).
 * Here: going back to sign-in when the API ends the session, and the admin app lock on return.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding

    private val nav: NavController
        get() = (supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment).navController

    /** Screens where a 'signed out' event needs no jump. */
    private val signedOutScreens = setOf(
        R.id.splash, R.id.language, R.id.welcome, R.id.adminSignIn, R.id.otp, R.id.adminPassword,
        R.id.workerSignIn, R.id.workerPin, R.id.clientSignIn,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)
        b.root.padForSystemBars()
        setUpTabs()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.sessionEvents.events.collect { event ->
                    when (event) {
                        is SessionEvent.SignedOut -> onSignedOut(event.code)
                        SessionEvent.VenuePaused -> {
                            container.signOut()
                            goToSignIn(AppMode.ADMIN, getString(R.string.err_venue_paused))
                        }
                    }
                }
            }
        }
    }

    /** Bottom tabs show only on the tab screens: five for the admin app, four for the worker app. Switching tabs starts that tab fresh. */
    private val tabScreens = setOf(R.id.adminHome, R.id.bookings, R.id.eventsTab, R.id.hisaabTab, R.id.more)
    private val workerTabScreens = setOf(R.id.workerHome, R.id.myWork, R.id.workerAlerts, R.id.workerMe)
    private val clientTabScreens = setOf(R.id.clientHome, R.id.clientProgress, R.id.clientPhotos, R.id.clientPayments, R.id.clientMe)
    private var tabMenu = R.menu.admin_tabs

    private fun useMenu(menu: Int) {
        if (tabMenu == menu) return
        tabMenu = menu
        b.tabs.menu.clear()
        b.tabs.inflateMenu(menu)
    }

    private fun setUpTabs() {
        b.tabs.setOnItemSelectedListener { item ->
            if (nav.currentDestination?.id != item.itemId) AuthSession.go(nav, item.itemId)
            true
        }
        b.tabs.setOnItemReselectedListener { }
        nav.addOnDestinationChangedListener { _, dest, _ ->
            val admin = dest.id in tabScreens
            val worker = dest.id in workerTabScreens
            if (admin) useMenu(R.menu.admin_tabs)
            val family = dest.id in clientTabScreens
            if (worker) useMenu(R.menu.worker_tabs)
            if (family) useMenu(R.menu.client_tabs)
            val show = admin || worker || family
            b.tabs.isVisible = show
            b.tabsLine.isVisible = show
            if (show && b.tabs.selectedItemId != dest.id) b.tabs.menu.findItem(dest.id)?.isChecked = true
        }
    }

    override fun onStart() {
        super.onStart()
        // Admin app lock (A06) after a while in the background.
        val c = container
        if (c.sessions.current()?.mode == AppMode.ADMIN && c.prefs.appLockEnabled && AppLock.needsUnlock(true)) {
            val current = runCatching { nav.currentDestination?.id }.getOrNull()
            if (current != null && current !in setOf(R.id.splash, R.id.unlock, R.id.appLock)) {
                nav.navigate(R.id.unlock, bundleOf(UnlockFragment.ARG_RESUME to true))
            }
        }
    }

    private fun onSignedOut(code: String) {
        val mode = container.prefs.lastMode ?: AppMode.ADMIN
        val message = ErrorText.of(this, ApiError(401, code, ""))
        VenueTheme.reset()
        if (code == "code_ended" && mode == AppMode.WORKER) container.prefs.clearWorker()
        goToSignIn(mode, message)
    }

    private fun goToSignIn(mode: AppMode, message: String) {
        val current = nav.currentDestination?.id
        if (current != null && current !in signedOutScreens) {
            val target = if (mode == AppMode.WORKER && container.prefs.workerCode != null && container.prefs.workerHasPin) R.id.workerPin
            else AuthSession.signInFor(mode)
            AuthSession.go(nav, target)
        }
        b.root.showError(message)
    }
}
