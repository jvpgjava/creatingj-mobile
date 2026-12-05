package io.github.jvpgjava.creatingj.mobile.feature.auth

import io.github.jvpgjava.creatingj.mobile.currentEpochMillis
import io.github.jvpgjava.creatingj.mobile.domain.MobileSecurityException
import io.github.jvpgjava.creatingj.mobile.domain.TransportUrlValidator
import io.github.jvpgjava.creatingj.mobile.randomBase64Url
import io.github.jvpgjava.creatingj.mobile.sha256Base64Url
import kotlinx.serialization.Serializable

@Serializable
data class PkcePendingChallenge(
    val codeVerifier: String,
    val codeChallenge: String,
    val state: String,
    val createdAtMs: Long,
)

object PkceAuthFlow {
    const val CLIENT_ID = "creatingj-mobile"
    const val REDIRECT_URI = "creatingj://auth/callback"
    private const val CHALLENGE_TTL_MS = 10 * 60 * 1000L

    fun generateChallenge(nowMs: Long = currentEpochMillis()): PkcePendingChallenge {
        val verifier = randomBase64Url(48)
        val challenge = sha256Base64Url(verifier)
        val state = randomBase64Url(24)
        return PkcePendingChallenge(
            codeVerifier = verifier,
            codeChallenge = challenge,
            state = state,
            createdAtMs = nowMs,
        )
    }

    fun buildAuthorizeUrl(webAppUrl: String, challenge: PkcePendingChallenge): String {
        val base = TransportUrlValidator.validateBaseUrl(webAppUrl)
        val query = listOf(
            "client_id" to CLIENT_ID,
            "redirect_uri" to REDIRECT_URI,
            "code_challenge" to challenge.codeChallenge,
            "code_challenge_method" to "S256",
            "state" to challenge.state,
        ).joinToString("&") { (k, v) -> "${percentEncode(k)}=${percentEncode(v)}" }
        return "$base/auth/pkce?$query"
    }

    fun parseAndValidateCallback(
        rawUri: String,
        pending: PkcePendingChallenge,
        nowMs: Long = currentEpochMillis(),
    ): String {
        val trimmed = rawUri.trim()
        if (!trimmed.startsWith("$REDIRECT_URI?") && trimmed != REDIRECT_URI) {
            throw MobileSecurityException(
                "PKCE_INVALID_REDIRECT",
                "Callback de autenticação rejeitado: redirect URI não autorizado.",
            )
        }
        if (nowMs - pending.createdAtMs > CHALLENGE_TTL_MS) {
            throw MobileSecurityException(
                "PKCE_CHALLENGE_EXPIRED",
                "Solicitação de login expirada. Inicie o login novamente.",
            )
        }

        val params = parseQueryParams(trimmed.substringAfter('?', ""))
        val receivedState = params["state"].orEmpty()
        if (!constantTimeEquals(pending.state, receivedState)) {
            throw MobileSecurityException(
                "PKCE_STATE_MISMATCH",
                "Validação de estado PKCE falhou (possível interceptação).",
            )
        }

        val error = params["error"]
        if (!error.isNullOrBlank()) {
            throw MobileSecurityException("PKCE_AUTH_DENIED", "Autorização recusada: $error")
        }

        val code = params["code"].orEmpty()
        if (code.isBlank()) {
            throw MobileSecurityException("PKCE_CODE_MISSING", "Código de autorização ausente no callback.")
        }
        return code
    }

    internal fun constantTimeEquals(a: String, b: String): Boolean {
        val ba = a.encodeToByteArray()
        val bb = b.encodeToByteArray()
        if (ba.size != bb.size) return false
        var diff = 0
        for (i in ba.indices) {
            diff = diff or (ba[i].toInt() xor bb[i].toInt())
        }
        return diff == 0
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        return rawQuery.split('&')
            .mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) {
                    null
                } else {
                    percentDecode(pair.substring(0, idx)) to percentDecode(pair.substring(idx + 1))
                }
            }
            .toMap()
    }

    private fun percentEncode(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (b in raw.encodeToByteArray()) {
            val c = b.toInt() and 0xFF
            val ch = c.toChar()
            if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.' || ch == '~') {
                sb.append(ch)
            } else {
                val hex = c.toString(16).uppercase().padStart(2, '0')
                sb.append('%').append(hex)
            }
        }
        return sb.toString()
    }

    private fun percentDecode(raw: String): String {
        val bytes = mutableListOf<Byte>()
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '%' && i + 2 < raw.length) {
                val parsed = raw.substring(i + 1, i + 3).toIntOrNull(16)
                if (parsed != null) {
                    bytes.add(parsed.toByte())
                    i += 3
                    continue
                }
            }
            bytes.add(if (ch == '+') ' '.code.toByte() else ch.code.toByte())
            i++
        }
        return bytes.toByteArray().decodeToString()
    }
}
