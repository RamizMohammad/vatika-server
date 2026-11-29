package `in`.loopax.ramiz.eventflow

import android.content.Context
import coil.ImageLoader
import `in`.loopax.ramiz.eventflow.core.net.ApiClient
import `in`.loopax.ramiz.eventflow.core.net.AuthApi
import `in`.loopax.ramiz.eventflow.core.net.NetworkMonitor
import `in`.loopax.ramiz.eventflow.core.net.PublicApi
import `in`.loopax.ramiz.eventflow.core.net.RefreshIn
import `in`.loopax.ramiz.eventflow.core.net.apiCall
import `in`.loopax.ramiz.eventflow.core.prefs.AppPrefs
import `in`.loopax.ramiz.eventflow.core.security.AppLock
import `in`.loopax.ramiz.eventflow.core.session.DeviceIdentity
import `in`.loopax.ramiz.eventflow.core.session.SecureBox
import `in`.loopax.ramiz.eventflow.core.session.SessionEvents
import `in`.loopax.ramiz.eventflow.core.session.SessionStore
import `in`.loopax.ramiz.eventflow.feature.admin.AdminApi
import `in`.loopax.ramiz.eventflow.feature.admin.AdminSession
import `in`.loopax.ramiz.eventflow.feature.auth.AuthFlowApi
import `in`.loopax.ramiz.eventflow.ui.theme.VenueTheme

/**
 * Everything the app shares, made once (no DI framework). Screens reach it with
 * `requireContext().container` or `(application as EventFlowApp).container`.
 */
class AppContainer(context: Context) {
    private val app = context.applicationContext

    val prefs = AppPrefs(app)
    val device = DeviceIdentity(app)
    val sessions = SessionStore(app, SecureBox())
    val sessionEvents = SessionEvents()
    val network = NetworkMonitor(app)
    val api = ApiClient(sessions, device, sessionEvents)

    val publicApi: PublicApi by lazy { api.create() }
    val authApi: AuthApi by lazy { api.create() }
    val authFlowApi: AuthFlowApi by lazy { api.create() }
    val adminApi: AdminApi by lazy { api.create() }
    val hisaabApi: `in`.loopax.ramiz.eventflow.feature.admin.hisaab.HisaabApi by lazy { api.create() }
    val taskApi: `in`.loopax.ramiz.eventflow.feature.admin.events.TaskApi by lazy { api.create() }
    val workerApi: `in`.loopax.ramiz.eventflow.feature.worker.WorkerApi by lazy { api.create() }
    val clientApi: `in`.loopax.ramiz.eventflow.feature.client.ClientApi by lazy { api.create() }
    val updatesApi: `in`.loopax.ramiz.eventflow.feature.admin.updates.UpdatesApi by lazy { api.create() }

    /** Coil loader on the signed-in client, so logos and photos that need the token load too. */
    val images: ImageLoader by lazy {
        ImageLoader.Builder(app)
            .okHttpClient { api.httpClient }
            .crossfade(200)
            .build()
    }

    /** Sign out here and on the server. Keeps the language choice. */
    suspend fun signOut() {
        val s = sessions.current()
        if (s?.refreshToken != null) apiCall { authApi.logout(RefreshIn(s.refreshToken, device.id)) }
        sessions.clear()
        prefs.clearVenue()
        prefs.lastMode = null
        AppLock.lock()
        AdminSession.clear()
        VenueTheme.reset()
    }
}

val Context.container: AppContainer get() = (applicationContext as EventFlowApp).container
