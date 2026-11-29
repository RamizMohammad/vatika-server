package `in`.loopax.ramiz.eventflow.core.session

import android.content.Context
import android.os.Build
import `in`.loopax.ramiz.eventflow.core.net.DeviceIn
import java.util.UUID
import androidx.core.content.edit

/**
 * A stable id this app makes once per install. The API binds sessions to it: worker PIN login works
 * only on the phone that did the OTP, and refresh tokens only on the phone they were given to.
 */
class DeviceIdentity(context: Context) {
    private val prefs = context.getSharedPreferences("ef_device", Context.MODE_PRIVATE)

    val id: String = prefs.getString(KEY, null) ?: UUID.randomUUID().toString().also { prefs.edit { putString(KEY, it) } }

    val name: String = listOf(Build.MANUFACTURER, Build.MODEL)
        .filter { !it.isNullOrBlank() }
        .joinToString(" ") { it.replaceFirstChar(Char::titlecase) }
        .take(120)

    fun asDeviceIn() = DeviceIn(deviceId = id, platform = "android", name = name)

    private companion object {
        const val KEY = "device_id"
    }
}
