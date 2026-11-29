package `in`.loopax.ramiz.eventflow.core.security

import android.util.Base64
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The admin's 4-digit app lock PIN (A05/A06). Kept only as a salted PBKDF2 hash on this phone.
 * Slow on purpose: call [hash] and [matches] off the main thread (Dispatchers.Default).
 */
object LocalPin {
    const val MAX_FAILS = 5
    private const val ROUNDS = 60_000

    /** Common PINs (the server refuses the same ones for workers). */
    private val TOO_EASY = setOf("0000", "1111", "2222", "3333", "4444", "5555", "6666", "7777", "8888", "9999", "1234", "4321")

    fun tooEasy(pin: String): Boolean = pin in TOO_EASY

    /** "alg:salt:hash". SHA-256 where the phone has it (Android 8+), SHA-1 on Android 7. */
    fun hash(pin: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val alg = if (has(SHA256)) SHA256 else SHA1
        return listOf(alg, enc(salt), enc(derive(alg, pin, salt))).joinToString(":")
    }

    fun matches(stored: String?, pin: String): Boolean {
        val parts = stored?.split(":") ?: return false
        if (parts.size != 3) return false
        val (alg, s, h) = parts
        if (!has(alg)) return false
        return MessageDigest.isEqual(derive(alg, pin, Base64.decode(s, Base64.NO_WRAP)), Base64.decode(h, Base64.NO_WRAP))
    }

    private const val SHA256 = "PBKDF2WithHmacSHA256"
    private const val SHA1 = "PBKDF2WithHmacSHA1"

    private fun has(alg: String) = try {
        SecretKeyFactory.getInstance(alg)
        true
    } catch (_: NoSuchAlgorithmException) {
        false
    }

    private fun derive(alg: String, pin: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance(alg).generateSecret(PBEKeySpec(pin.toCharArray(), salt, ROUNDS, 256)).encoded

    private fun enc(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}
