package io.github.jvpgjava.creatingj.mobile

import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiClient
import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiException
import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.data.SseParser
import io.github.jvpgjava.creatingj.mobile.domain.MobileSecurityException
import io.github.jvpgjava.creatingj.mobile.domain.RemoteTaskStatus
import io.github.jvpgjava.creatingj.mobile.domain.TransportUrlValidator
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class F0FoundationTest {
    @Test
    fun enforcesHttpsForRemoteAndAllowsLoopbackOrEmulator() {
        assertEquals("https://api.creatingj.dev", TransportUrlValidator.validateBaseUrl("https://api.creatingj.dev/"))
        assertEquals("http://10.0.2.2:8080", TransportUrlValidator.validateBaseUrl("http://10.0.2.2:8080/"))
        assertEquals("http://127.0.0.1:8080", TransportUrlValidator.validateBaseUrl("http://127.0.0.1:8080"))
        assertFailsWith<MobileSecurityException> {
            TransportUrlValidator.validateBaseUrl("http://api.creatingj.dev")
        }
    }

    @Test
    fun redactsBearerAndProviderSecrets() {
        val raw = "Authorization: Bearer tok_1234567890abcdef api_key=sk-1234567890abcdef"
        val clean = SecretRedactor.redact(raw)
        assertFalse(clean.contains("tok_1234567890abcdef"))
        assertFalse(clean.contains("sk-1234567890abcdef"))
        assertTrue(clean.contains("[REDACTED]"))
        assertTrue(SecretRedactor.containsSecret(raw))
    }

    @Test
    fun parsesUtf8SseFramesAndMapsTaskStatus() {
        val lines = sequenceOf(
            "event: generation.delta",
            "id: 1",
            "data: {\"generationId\":\"g1\",\"status\":\"DELTA\",\"delta\":\"ação\"}",
            "",
        )
        val frames = mutableListOf<String>()
        SseParser.parseLines(lines) { frames.add(it.data) }
        assertEquals(listOf("""{"generationId":"g1","status":"DELTA","delta":"ação"}"""), frames)
        assertEquals(RemoteTaskStatus.WAITING_APPROVAL, RemoteTaskStatus.fromApi("AWAITING_APPROVAL"))
    }

    @Test
    fun mapsProblemDetails401AndStreamsSseOverKtorMockEngine() = runTest {
        val mockEngine = MockEngine { request ->
            when (request.url.encodedPath) {
                "/api/v1/auth/me" -> respond(
                    content = """{"status":401,"detail":"Sessão expirada","errorCode":"AUTH_EXPIRED"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, "application/problem+json"),
                )

                "/api/v1/conversations/c1/messages/stream" -> respond(
                    content = "event: generation.delta\ndata: {\"generationId\":\"g1\",\"status\":\"DELTA\",\"delta\":\"Olá \"}\n\n" +
                        "event: generation.done\ndata: {\"generationId\":\"g1\",\"status\":\"COMPLETED\",\"delta\":\"CreatingJ\",\"totalTokens\":24}\n\n",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/event-stream; charset=UTF-8"),
                )

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val client = CreatingJApiClient("https://api.creatingj.dev", engine = mockEngine)
        val err = assertFailsWith<CreatingJApiException> { client.me("expired") }
        assertEquals(401, err.status)
        assertEquals("AUTH_EXPIRED", err.errorCode)

        val chunks = mutableListOf<String>()
        var tokens: Int? = null
        client.streamMessage("valid", "c1", "oi") { ev ->
            ev.delta?.let(chunks::add)
            if (ev.totalTokens != null) tokens = ev.totalTokens
        }
        assertEquals("Olá CreatingJ", chunks.joinToString(""))
        assertEquals(24, tokens)
        client.close()
    }
}
