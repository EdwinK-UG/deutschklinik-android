package com.deutschklinik.core.account

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom

/** RFC 7636: the e-mail link carries only a one-time code; the matching secret never leaves this device. */
object Pkce {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"

    fun verifier(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(64).also(random::nextBytes)
        return String(CharArray(64) { ALPHABET[bytes[it].toInt() and 63] })
    }

    fun challenge(verifier: String): String = base64Url(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    private fun base64Url(b: ByteArray): String = buildString {
        var i = 0
        while (i < b.size) {
            val left = b.size - i
            val n = (b[i].toInt() and 255 shl 16) or (if (left > 1) b[i + 1].toInt() and 255 shl 8 else 0) or (if (left > 2) b[i + 2].toInt() and 255 else 0)
            append(ALPHABET[n shr 18 and 63]).append(ALPHABET[n shr 12 and 63])
            if (left > 1) append(ALPHABET[n shr 6 and 63])
            if (left > 2) append(ALPHABET[n and 63])
            i += 3
        }
    }
}

/** What `deutschklinik://auth-callback?…` may say. Any app can send such a link, so tokens in it are never used. */
sealed interface AuthLink {
    data class Code(val code: String) : AuthLink
    data class Failed(val expired: Boolean) : AuthLink

    companion object {
        private val CODE = Regex("[A-Za-z0-9_-]{8,512}")
        private val KNOWN = setOf("code", "error", "error_code", "error_description", "sb")

        fun parse(link: String): AuthLink? {
            val uri = try { URI(link) } catch (_: Exception) { return null }
            if (!uri.scheme.equals("deutschklinik", true) || !uri.host.equals("auth-callback", true) || uri.userInfo != null || uri.port != -1) return null
            if (!uri.rawPath.isNullOrEmpty() && uri.rawPath != "/" || !uri.rawFragment.isNullOrEmpty()) return null
            val params = HashMap<String, String>()
            for (part in uri.rawQuery.orEmpty().split('&').filter { it.isNotEmpty() }) {
                val key = decode(part.substringBefore('=')) ?: return null
                val value = decode(part.substringAfter('=', "")) ?: return null
                if (key !in KNOWN || params.put(key, value) != null) return null
            }
            if ("error" in params || "error_code" in params) return if ("code" in params) null else Failed(params["error_code"] == "otp_expired")
            return params["code"]?.takeIf(CODE::matches)?.let(::Code)
        }

        private fun decode(s: String): String? = try { URLDecoder.decode(s, "UTF-8") } catch (_: IllegalArgumentException) { null }
    }
}

object JoinCode {
    /** `join()` (`konto.js`): codes are lower-case hex; everything else people paste around them is dropped. */
    fun clean(raw: String): String = raw.trim().lowercase().filter { it in '0'..'9' || it in 'a'..'f' }
    /** A speaking code: `LIV-XXXX-XXXX`. */
    fun isSpeaking(raw: String): Boolean = Regex("""^\s*liv[\s-]?[a-z0-9]""", RegexOption.IGNORE_CASE).containsMatchIn(raw)
}
