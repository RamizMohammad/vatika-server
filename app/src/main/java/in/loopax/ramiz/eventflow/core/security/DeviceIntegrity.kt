package `in`.loopax.ramiz.eventflow.core.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Debug
import `in`.loopax.ramiz.eventflow.BuildConfig
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Release builds refuse to run on a rooted or tampered phone (signed-in tokens, worker photos and
 * money data must not be readable by other apps with root). Debug builds skip every check so the
 * emulator and USB debugging keep working.
 *
 * These are local checks: a determined attacker can hide root from them. The server never trusts the
 * phone for permissions (every call is checked there), so this is defence in depth. For a stronger,
 * server-verified check add the Play Integrity API later.
 */
object DeviceIntegrity {

    enum class Finding { SU_BINARY, ROOT_APP, TEST_KEYS, SYSTEM_PROPS, HOOK_FRAMEWORK, DEBUGGER }

    private val SU_PATHS = listOf(
        "/system/bin/su", "/system/xbin/su", "/sbin/su", "/system/su", "/system/bin/.ext/su", "/system/sd/xbin/su",
        "/system/usr/we-need-root/su", "/data/local/su", "/data/local/bin/su", "/data/local/xbin/su", "/su/bin/su",
        "/system/app/Superuser.apk", "/system/xbin/daemonsu", "/system/etc/init.d/99SuperSUDaemon",
        "/data/adb/magisk", "/data/adb/modules", "/sbin/.magisk", "/cache/.disable_magisk", "/dev/.magisk.unblock",
        "/system/bin/magisk", "/data/adb/ksu", "/data/adb/ksud", "/data/adb/ap", "/data/adb/apd",
    )

    // Also listed under <queries> in the manifest, so Android 11+ lets us see them.
    val ROOT_PACKAGES = listOf(
        "com.topjohnwu.magisk", "io.github.vvb2060.magisk", "io.github.huskydg.magisk", "me.weishu.kernelsu",
        "me.bmax.apatch", "eu.chainfire.supersu", "com.noshufou.android.su", "com.koushikdutta.superuser",
        "com.thirdparty.superuser", "com.yellowes.su", "com.kingroot.kinguser", "com.kingo.root",
        "com.zhiqupk.root.global", "com.smedialink.oneclickroot", "com.devadvance.rootcloak", "com.devadvance.rootcloakplus",
        "de.robv.android.xposed.installer", "org.lsposed.manager", "com.saurik.substrate", "com.amphoras.hidemyroot",
        "com.formyhm.hideroot", "com.zachspong.temprootremovejb", "com.ramdroid.appquarantine",
    )

    private val HOOK_LIBS = listOf("frida", "xposed", "lsposed", "edxposed", "libsubstrate", "zygisk", "libriru")

    /** Empty when the phone looks clean (always empty in debug builds). Call it off the main thread. */
    fun check(context: Context): List<Finding> {
        if (BuildConfig.DEBUG) return emptyList()
        val found = mutableListOf<Finding>()
        if (SU_PATHS.any { runCatching { File(it).exists() }.getOrDefault(false) } || suOnPath()) found += Finding.SU_BINARY
        if (ROOT_PACKAGES.any { installed(context, it) }) found += Finding.ROOT_APP
        if (Build.TAGS?.contains("test-keys") == true) found += Finding.TEST_KEYS
        if (prop("ro.debuggable") == "1" || prop("ro.secure") == "0") found += Finding.SYSTEM_PROPS
        if (hooked()) found += Finding.HOOK_FRAMEWORK
        if (Debug.isDebuggerConnected() || Debug.waitingForDebugger()) found += Finding.DEBUGGER
        return found
    }

    private fun suOnPath(): Boolean = System.getenv("PATH").orEmpty().split(':').any { dir ->
        dir.isNotBlank() && runCatching { File(dir, "su").exists() }.getOrDefault(false)
    }

    private fun installed(context: Context, pkg: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= 33) context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        else @Suppress("DEPRECATION") context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    private fun prop(name: String): String? = runCatching {
        val p = ProcessBuilder("getprop", name).redirectErrorStream(true).start()
        p.inputStream.bufferedReader().use { it.readLine()?.trim() }.also { p.destroy() }
    }.getOrNull()

    /** Frida / Xposed style hooking: their libraries in our own memory map, or Frida's default port open. */
    private fun hooked(): Boolean {
        val maps = runCatching { File("/proc/self/maps").readText().lowercase() }.getOrDefault("")
        if (HOOK_LIBS.any { maps.contains(it) }) return true
        if (runCatching { Class.forName("de.robv.android.xposed.XposedBridge") }.isSuccess) return true
        return runCatching {
            Socket().use { s -> s.connect(InetSocketAddress("127.0.0.1", 27042), 150); true }
        }.getOrDefault(false)
    }
}
