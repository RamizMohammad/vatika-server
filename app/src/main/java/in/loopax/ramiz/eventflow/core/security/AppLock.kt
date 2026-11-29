package `in`.loopax.ramiz.eventflow.core.security

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import android.os.SystemClock

/**
 * Remembers when the app went to the background, so A06 Unlock can ask again after a while away.
 * Call [install] once from Application.onCreate.
 */
object AppLock : DefaultLifecycleObserver {
    /** Ask for fingerprint again after this long in the background. */
    const val TIMEOUT_MS = 5 * 60 * 1000L

    private var backgroundAt: Long = 0L
    private var unlocked = false

    fun install() = ProcessLifecycleOwner.get().lifecycle.addObserver(this)

    override fun onStop(owner: LifecycleOwner) {
        backgroundAt = SystemClock.elapsedRealtime()
    }

    /** True when the lock screen should show now. */
    fun needsUnlock(lockEnabled: Boolean): Boolean {
        if (!lockEnabled) return false
        if (!unlocked) return true
        return backgroundAt != 0L && SystemClock.elapsedRealtime() - backgroundAt > TIMEOUT_MS
    }

    fun markUnlocked() {
        unlocked = true
        backgroundAt = 0L
    }

    fun lock() {
        unlocked = false
    }
}
