package io.github.jvpgjava.creatingj.mobile

import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiClient
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import io.github.jvpgjava.creatingj.mobile.feature.auth.StoredMobileSession
import io.github.jvpgjava.creatingj.mobile.feature.chat.ChatMarkdownBlock
import io.github.jvpgjava.creatingj.mobile.feature.chat.MobileChatController
import io.github.jvpgjava.creatingj.mobile.feature.chat.SafeMarkdownParser
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class F2ChatTest {
    @Test
    fun parsesMarkdownSafelyAndNeutralizesJavascriptLinks() {
        val md = """
            ## Exemplo
            Veja [link](javascript:alert(1)) com `codigo`.
            - Passo 1
            - Passo 2
            ```kotlin
            fun ok() = 42
            ```
        """.trimIndent()

        val blocks = SafeMarkdownParser.parse(md)
        assertEquals(4, blocks.size)
        assertEquals(ChatMarkdownBlock.Heading(2, "Exemplo"), blocks[0])
        val p = blocks[1] as ChatMarkdownBlock.Paragraph
        assertFalse(p.text.contains("javascript:", ignoreCase = true))
        assertEquals(ChatMarkdownBlock.BulletList(listOf("Passo 1", "Passo 2")), blocks[2])
        assertEquals(ChatMarkdownBlock.CodeBlock("kotlin", "fun ok() = 42"), blocks[3])
    }

    @Test
    fun streamsSseDeltasCreatesConversationAndSyncsHistoryFromOtherClient() = runTest {
        val storage = InMemorySecureStorage()
        storage.put(
            "creatingj_oauth_session",
            Json.encodeToString(
                StoredMobileSession(
                    accessToken = "tok_ok",
                    refreshToken = "ref_ok",
                    accessTokenExpiresAt = "2030-01-01T00:00:00Z",
                    refreshTokenExpiresAt = "2030-02-01T00:00:00Z",
                    userId = "u1",
                    email = "dev@creatingj.local",
                ),
            ),
        )

        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/v1/conversations" -> {
                    if (req.method.value == "POST") {
                        respond(
                            content = """{"id":"conv-1","title":"Explicar SSE","createdAt":"2026-12-05T00:00:00Z","updatedAt":"2026-12-05T00:00:00Z"}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    } else {
                        respond(
                            content = """{"items":[{"id":"conv-web","title":"Sessão da Web","createdAt":"2026-12-05T00:00:00Z","updatedAt":"2026-12-05T00:00:00Z"}]}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                }

                "/api/v1/conversations/conv-1/messages/stream" -> respond(
                    content = "event: generation.delta\ndata: {\"generationId\":\"g1\",\"status\":\"DELTA\",\"delta\":\"Resposta \"}\n\n" +
                        "event: generation.done\ndata: {\"generationId\":\"g1\",\"status\":\"COMPLETED\",\"delta\":\"SSE!\",\"totalTokens\":31}\n\n",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "text/event-stream; charset=UTF-8"),
                )

                "/api/v1/conversations/conv-web" -> respond(
                    content = """
                        {
                          "conversation":{"id":"conv-web","title":"Sessão da Web","createdAt":"2026-12-05T00:00:00Z","updatedAt":"2026-12-05T00:00:00Z"},
                          "messages":[
                            {"id":"m2","role":"ASSISTANT","content":"Oi do backend","sequenceNum":2,"createdAt":"2026-12-05T00:00:02Z"},
                            {"id":"m1","role":"USER","content":"Iniciado no web","sequenceNum":1,"createdAt":"2026-12-05T00:00:01Z"}
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val auth = MobileAuthManager(
            storage = storage,
            apiFactory = { url -> CreatingJApiClient(url, engine = engine) },
        )
        val chat = MobileChatController(auth)

        chat.sendMessage("Explicar SSE")
        assertEquals("conv-1", chat.state.value.activeConversationId)
        assertFalse(chat.state.value.streaming)
        assertEquals(2, chat.state.value.messages.size)
        assertEquals("Resposta SSE!", chat.state.value.messages[1].content)
        assertEquals(31, chat.state.value.messages[1].totalTokens)

        chat.loadConversations()
        assertEquals(1, chat.state.value.conversations.size)

        chat.selectConversation("conv-web")
        assertEquals("conv-web", chat.state.value.activeConversationId)
        assertEquals(listOf("Iniciado no web", "Oi do backend"), chat.state.value.messages.map { it.content })
        assertTrue(chat.state.value.errorText == null)
    }
}
