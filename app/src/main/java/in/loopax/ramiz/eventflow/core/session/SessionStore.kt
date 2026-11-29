package `in`.loopax.ramiz.eventflow.core.session

import android.content.Context
import `in`.loopax.ramiz.eventflow.core.net.EfJson
import `in`.loopax.ramiz.eventflow.core.net.TokenOut
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import androidx.core.content.edit

/**
 * The signed-in session, kept in memory for the network threads and saved encrypted on disk.
 * Safe to call from any thread.
 */
class SessionStore(context: Context, private val box: SecureBox) {

    private val prefs = context.getSharedPreferences("ef_session", Context.MODE_PRIVATE)
    private val _session = MutableStateFlow(load())
    val session: StateFlow<Session?> = _session.asStateFlow()

    fun current(): Session? = _session.value

    @Synchronized
    fun save(session: Session) {
        prefs.edit { putString(KEY, box.encrypt(EfJson.encodeToString(Session.serializer(), session))) }
        _session.value = session
    }

    /** After /auth/refresh: new pair, same person. */
    @Synchronized
    fun updateTokens(tokens: TokenOut) {
        val s = _session.value ?: return
        save(
            s.copy(
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken ?: s.refreshToken,
                scope = tokens.scope,
                accessExpiresAt = System.currentTimeMillis() + tokens.expiresIn * 1000L,
            )
        )
    }

    @Synchronized
    fun clear() {
        prefs.edit { remove(KEY) }
        _session.value = null
    }

    private fun load(): Session? {
        val blob = prefs.getString(KEY, null) ?: return null
        val json = box.decrypt(blob) ?: run { prefs.edit { remove(KEY) }; return null }
        return runCatching { EfJson.decodeFromString(Session.serializer(), json) }.getOrNull()
    }

    companion object {
        private const val KEY = "session"

        fun fromLogin(mode: AppMode, tokens: TokenOut, venueSlug: String?, role: String?, name: String?) = Session(
            mode = mode,
            accessToken = tokens.accessToken,
            refreshToken = tokens.refreshToken,
            scope = tokens.scope,
            accessExpiresAt = System.currentTimeMillis() + tokens.expiresIn * 1000L,
            venueSlug = venueSlug,
            role = role,
            name = name,
        )
    }
}
