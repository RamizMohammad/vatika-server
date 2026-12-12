package `in`.loopax.ramiz.eventflow

import android.graphics.Rect
import android.os.Bundle
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewGroup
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
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.RecyclerView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavController
import androidx.navigation.NavOptions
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
import `in`.loopax.ramiz.eventflow.ui.widget.FloatingAction
import `in`.loopax.ramiz.eventflow.ui.widget.BrandChips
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
        // Chosen chips wear the venue colour (the theme can only hold one fixed colour).
        b.root.viewTreeObserver.addOnGlobalLayoutListener { BrandChips.paintAll(b.root, VenueTheme.current) }
        setUpTabs()
        keepTabScreensClearOfBar()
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
    private var tabMenu = 0

    private fun useMenu(menu: Int) {
        if (tabMenu == menu) return
        tabMenu = menu
        b.tabs.setMenu(menu)
    }

    private fun setUpTabs() {
        useMenu(R.menu.admin_tabs)
        b.tabs.onSelect = { id -> if (nav.currentDestination?.id != id) goToTab(id) }
        nav.addOnDestinationChangedListener { _, dest, _ ->
            val admin = dest.id in tabScreens
            val worker = dest.id in workerTabScreens
            if (admin) useMenu(R.menu.admin_tabs)
            val family = dest.id in clientTabScreens
            if (worker) useMenu(R.menu.worker_tabs)
            if (family) useMenu(R.menu.client_tabs)
            val show = admin || worker || family
            b.tabs.reveal(show)
            if (show) b.tabs.select(dest.id)
        }
    }

    // ---------------------------------------------------------------- tabs: swipe and slide

    /** Ids of the tabs in the bar, left to right. */
    private fun tabIds(): List<Int> = b.tabs.ids

    /**
     * Opens a tab, sliding the pages in the direction of travel (a tab to the right comes in from the
     * right). Like every tab change, it starts that tab fresh and forgets the screens before it.
     */
    private fun goToTab(id: Int) {
        val ids = tabIds()
        val from = ids.indexOf(nav.currentDestination?.id)
        val forward = from < 0 || ids.indexOf(id) >= from
        val opts = NavOptions.Builder()
            .setPopUpTo(R.id.nav_graph, true)
            .setEnterAnim(if (forward) R.anim.ef_tab_in_right else R.anim.ef_tab_in_left)
            .setExitAnim(if (forward) R.anim.ef_tab_out_left else R.anim.ef_tab_out_right)
            .setPopEnterAnim(R.anim.ef_pop_enter)
            .setPopExitAnim(R.anim.ef_pop_exit)
            .build()
        nav.navigate(id, null, opts)
    }

    /** Swipe left or right on a tab screen to go to the next or previous tab. */
    private val swipe by lazy {
        GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                val start = e1 ?: return false
                val dx = e2.rawX - start.rawX
                val dy = e2.rawY - start.rawY
                val density = resources.displayMetrics.density
                // A clear sideways flick only: long enough, fast enough, and much more across than down.
                if (kotlin.math.abs(dx) < 72 * density) return false
                if (kotlin.math.abs(dx) < kotlin.math.abs(dy) * 1.8f) return false
                if (kotlin.math.abs(velocityX) < 500 * density) return false
                val step = if (dx < 0) 1 else -1 // finger moving left = the next tab
                // Leave sideways swipes to anything under the finger that scrolls that way (carousels, tabs, the calendar).
                if (scrollsSideways(b.root, start.rawX.toInt(), start.rawY.toInt(), step)) return false
                val ids = tabIds()
                val here = ids.indexOf(nav.currentDestination?.id)
                val next = here + step
                if (here < 0 || next !in ids.indices) return false
                b.tabs.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                goToTab(ids[next])
                return true
            }
        })
    }

    private val hit = Rect()

    /** True when a visible view under (x, y) can still scroll its content in [direction] (1 = right). */
    private fun scrollsSideways(v: View, x: Int, y: Int, direction: Int): Boolean {
        if (!v.isShown || !v.getGlobalVisibleRect(hit) || !hit.contains(x, y)) return false
        if (v !== b.root && v.canScrollHorizontally(direction)) return true
        if (v is ViewGroup) for (i in v.childCount - 1 downTo 0) if (scrollsSideways(v.getChildAt(i), x, y, direction)) return true
        return false
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::b.isInitialized && b.tabs.isVisible) {
            val id = runCatching { nav.currentDestination?.id }.getOrNull()
            if (id in tabScreens || id in workerTabScreens || id in clientTabScreens) swipe.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    /**
     * Room at the bottom of every screen:
     * - A screen's main button (view_bottom_action, id 'bottom') floats over the bottom of the page, so the
     *   scrolling content keeps that much room at its end, following the button's height and visibility.
     * - On tab screens the tabs float over the page too: the button becomes a pill above them (FloatingAction)
     *   and the content keeps room for the bar, while the page still slides under it.
     */
    private fun keepTabScreensClearOfBar() {
        val host = supportFragmentManager.findFragmentById(R.id.nav_host) as NavHostFragment
        host.childFragmentManager.registerFragmentLifecycleCallbacks(object : FragmentManager.FragmentLifecycleCallbacks() {
            override fun onFragmentViewCreated(fm: FragmentManager, f: Fragment, v: View, savedInstanceState: Bundle?) {
                val dest = runCatching { nav.currentDestination?.id }.getOrNull()
                val tab = dest != null && (dest in tabScreens || dest in workerTabScreens || dest in clientTabScreens)
                val room = resources.getDimensionPixelSize(R.dimen.ef_float_nav_height) +
                    resources.getDimensionPixelSize(R.dimen.ef_float_nav_bottom) + dpInt(16)
                val action = v.findViewById<View>(R.id.bottom)?.takeIf { it.findViewById<View>(R.id.main) is BrandButton }
                val overlay = action != null && action.parent is android.widget.FrameLayout
                if (tab && action != null) {
                    if (overlay) FloatingAction.pill(action, action.findViewById(R.id.main))
                    action.updatePadding(bottom = action.paddingBottom + room)
                }
                val scrollers = scrollers(v)
                if (scrollers.isEmpty()) return
                val bases = scrollers.map { it.paddingBottom }
                fun fit() {
                    val extra = when {
                        overlay && action!!.isVisible -> action.height.takeIf { it > 0 } ?: (dpInt(88) + if (tab) room else 0)
                        tab -> room
                        else -> 0
                    }
                    scrollers.forEachIndexed { i, sc ->
                        if (sc.paddingBottom != bases[i] + extra) sc.updatePadding(bottom = bases[i] + extra)
                    }
                }
                scrollers.forEach { it.clipToPadding = false }
                fit()
                if (overlay) {
                    // The button may show, hide or change size after loading: follow it.
                    val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener { fit() }
                    v.viewTreeObserver.addOnGlobalLayoutListener(listener)
                    v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(view: View) = Unit
                        override fun onViewDetachedFromWindow(view: View) {
                            view.viewTreeObserver.removeOnGlobalLayoutListener(listener)
                            view.removeOnAttachStateChangeListener(this)
                        }
                    })
                }
            }
        }, false)
    }

    /** The vertical scrolling views of a screen, not counting ones nested inside another. */
    private fun scrollers(root: View): List<ViewGroup> {
        val found = mutableListOf<ViewGroup>()
        fun walk(v: View) {
            if (v is NestedScrollView || v is android.widget.ScrollView || v is RecyclerView) {
                if (v !is RecyclerView || v.layoutManager?.canScrollVertically() != false) found += v as ViewGroup
                return
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return found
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
        col.addView(ImageView(this).apply { setImageDrawable(`in`.loopax.ramiz.eventflow.ui.widget.EmptyFigureDrawable.of(context, R.drawable.ill_lock)) }, LinearLayout.LayoutParams(dpInt(156), dpInt(156)))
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
