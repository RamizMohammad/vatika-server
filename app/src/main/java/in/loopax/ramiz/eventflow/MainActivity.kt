package `in`.loopax.ramiz.eventflow

import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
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
import `in`.loopax.ramiz.eventflow.core.security.DeviceIntegrity
import `in`.loopax.ramiz.eventflow.core.ui.dpInt
import `in`.loopax.ramiz.eventflow.core.session.AppMode
import `in`.loopax.ramiz.eventflow.core.session.SessionEvent
import `in`.loopax.ramiz.eventflow.core.ui.ErrorText
import `in`.loopax.ramiz.eventflow.core.ui.padForSystemBars
import `in`.loopax.ramiz.eventflow.core.ui.showError
import `in`.loopax.ramiz.eventflow.databinding.ActivityMainBinding
import `in`.loopax.ramiz.eventflow.feature.auth.AuthSession
import `in`.loopax.ramiz.eventflow.feature.auth.UnlockFragment
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme
import `in`.loopax.ramiz.eventflow.ui.widget.BrandButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
        checkDevice()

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

    /**
     * Release builds never run on a rooted or hooked phone. The check runs off the main thread while the
     * splash shows; if anything is found the whole screen is replaced and the session is cleared.
     */
    private fun checkDevice() {
        lifecycleScope.launch {
            val found = withContext(Dispatchers.IO) { DeviceIntegrity.check(applicationContext) }
            if (found.isEmpty()) return@launch
            container.signOut()
            // Covers everything (and swallows touches) instead of swapping the content view, so the
            // navigation underneath never loses its container.
            addContentView(blockedView(), android.view.ViewGroup.LayoutParams(-1, -1))
        }
    }

    private fun blockedView(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(context, R.color.ef_background))
            val p = dpInt(32); setPadding(p, p, p, p)
            isClickable = true
            isFocusable = true
        }
        col.addView(ImageView(this).apply { setImageResource(R.drawable.ill_lock) }, LinearLayout.LayoutParams(dpInt(132), dpInt(112)))
        col.addView(TextView(this).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_Headline); gravity = Gravity.CENTER
            text = getString(R.string.device_blocked_title); setPadding(0, dpInt(20), 0, dpInt(8))
        })
        col.addView(TextView(this).apply {
            setTextAppearance(R.style.TextAppearance_EventFlow_Body_Secondary); gravity = Gravity.CENTER
            text = getString(R.string.device_blocked_line)
        })
        col.addView(BrandButton(this).apply {
            text = getString(R.string.device_blocked_close)
            setOnClickListener { finishAndRemoveTask() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpInt(56)).apply { topMargin = dpInt(28) })
        col.padForSystemBars()
        return col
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
