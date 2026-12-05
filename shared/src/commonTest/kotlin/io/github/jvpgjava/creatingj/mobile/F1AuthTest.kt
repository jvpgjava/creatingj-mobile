package io.github.jvpgjava.creatingj.mobile

import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiClient
import io.github.jvpgjava.creatingj.mobile.domain.MobileSecurityException
import io.github.jvpgjava.creatingj.mobile.domain.UiScreenState
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import io.github.jvpgjava.creatingj.mobile.feature.auth.PkceAuthFlow
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class F1AuthTest {
    @Test
    fun completesPkceDeepLinkFlowAndPersistsSessionInSecureStorage() = runTest {
        val storage = InMemorySecureStorage()
        var refreshCount = 0
        var logoutCalled = false

        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/v1/auth/pkce/token" -> respond(
                    content = """
                        {
                          "accessToken":"acc_1",
                          "tokenType":"Bearer",
                          "accessTokenExpiresAt":"2030-01-01T00:00:00Z",
                          "refreshToken":"ref_1",
                          "refreshTokenExpiresAt":"2030-02-01T00:00:00Z",
                          "userId":"u1",
                          "email":"dev@creatingj.local",
                          "roles":["MEMBER"]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/auth/me" -> {
                    val authHeader = req.headers[HttpHeaders.Authorization]
                    if (authHeader == "Bearer acc_1" || authHeader == "Bearer acc_2") {
                        respond(
                            content = """{"id":"u1","email":"dev@creatingj.local","displayName":"João Dev","status":"ACTIVE","roles":["MEMBER"]}""",
                            status = HttpStatusCode.OK,
                            headers = headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    } else {
                        respond(
                            content = """{"status":401,"detail":"Expirado","errorCode":"AUTH_EXPIRED"}""",
                            status = HttpStatusCode.Unauthorized,
                            headers = headersOf(HttpHeaders.ContentType, "application/problem+json"),
                        )
                    }
                }

                "/api/v1/auth/token/refresh" -> {
                    refreshCount++
                    respond(
                        content = """
                            {
                              "accessToken":"acc_2",
                              "tokenType":"Bearer",
                              "accessTokenExpiresAt":"2030-01-02T00:00:00Z",
                              "refreshToken":"ref_2",
                              "refreshTokenExpiresAt":"2030-02-02T00:00:00Z",
                              "userId":"u1",
                              "email":"dev@creatingj.local",
                              "roles":["MEMBER"]
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }

                "/api/v1/auth/logout" -> {
                    logoutCalled = true
                    respond("", HttpStatusCode.NoContent)
                }

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val manager = MobileAuthManager(
            storage = storage,
            apiFactory = { url -> CreatingJApiClient(url, engine = engine) },
        )

        var openedUrl = ""
        val beginRes = manager.beginPkceLogin { openedUrl = it }
        assertTrue(beginRes.isSuccess)
        assertTrue(openedUrl.contains("code_challenge_method=S256"))
        assertTrue(openedUrl.contains("client_id=creatingj-mobile"))

        val state = openedUrl.substringAfter("state=").substringBefore("&")
        val callbackRes = manager.handleDeepLinkCallback("${PkceAuthFlow.REDIRECT_URI}?code=code_ok&state=$state")
        assertTrue(callbackRes.isSuccess)
        assertTrue(manager.state.value.authenticated)
        assertEquals("João Dev", manager.state.value.user?.displayName)
        assertNotNull(storage.get("creatingj_oauth_session"))

        // Verify token refresh rotation on 401 inside withValidToken
        var attempt = 0
        val retried = manager.withValidToken { token ->
            attempt++
            if (attempt == 1) {
                throw io.github.jvpgjava.creatingj.mobile.data.CreatingJApiException(401, "AUTH_EXPIRED", "Expirado")
            }
            "ok:$token"
        }
        assertEquals("ok:acc_2", retried)
        assertEquals(1, refreshCount)

        // Verify logout revokes and clears secure storage
        manager.logout()
        assertTrue(logoutCalled)
        assertFalse(manager.state.value.authenticated)
        assertNull(storage.get("creatingj_oauth_session"))
    }

    @Test
    fun rejectsSpoofedRedirectAndStateMismatchAndPreventsReplay() = runTest {
        val storage = InMemorySecureStorage()
        val manager = MobileAuthManager(
            storage = storage,
            apiFactory = { url -> CreatingJApiClient(url, engine = MockEngine { respond("", HttpStatusCode.OK) }) },
        )

        manager.beginPkceLogin {}
        val spoofed = manager.handleDeepLinkCallback("https://evil.example/callback?code=x&state=y")
        assertTrue(spoofed.isFailure)
        assertEquals("PKCE_INVALID_REDIRECT", (spoofed.exceptionOrNull() as? MobileSecurityException)?.code)

        // Replay must fail because pending challenge was consumed on first attempt
        val replay = manager.handleDeepLinkCallback("${PkceAuthFlow.REDIRECT_URI}?code=x&state=y")
        assertTrue(replay.isFailure)
        assertEquals("PKCE_NO_PENDING_FLOW", (replay.exceptionOrNull() as? MobileSecurityException)?.code)

        // Mismatched state must also fail
        manager.beginPkceLogin {}
        val badState = manager.handleDeepLinkCallback("${PkceAuthFlow.REDIRECT_URI}?code=x&state=wrong_state")
        assertTrue(badState.isFailure)
        assertEquals("PKCE_STATE_MISMATCH", (badState.exceptionOrNull() as? MobileSecurityException)?.code)
        assertNull(storage.get("creatingj_oauth_session"))
    }

    @Test
    fun blocksSuspendedAccountAndClearsSessionImmediately() = runTest {
        val storage = InMemorySecureStorage()
        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/v1/auth/pkce/token" -> respond(
                    content = """
                        {
                          "accessToken":"acc_susp",
                          "tokenType":"Bearer",
                          "accessTokenExpiresAt":"2030-01-01T00:00:00Z",
                          "refreshToken":"ref_susp",
                          "refreshTokenExpiresAt":"2030-02-01T00:00:00Z",
                          "userId":"u2",
                          "email":"susp@creatingj.local",
                          "roles":["MEMBER"]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/auth/me" -> respond(
                    content = """{"id":"u2","email":"susp@creatingj.local","displayName":"Bloqueado","status":"SUSPENDED","roles":["MEMBER"]}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val manager = MobileAuthManager(
            storage = storage,
            apiFactory = { url -> CreatingJApiClient(url, engine = engine) },
        )
        var url = ""
        manager.beginPkceLogin { url = it }
        val state = url.substringAfter("state=").substringBefore("&")
        val res = manager.handleDeepLinkCallback("${PkceAuthFlow.REDIRECT_URI}?code=c&state=$state")
        assertTrue(res.isFailure)
        assertFalse(manager.state.value.authenticated)
        assertEquals(UiScreenState.ERROR, manager.state.value.screenState)
        assertNull(storage.get("creatingj_oauth_session"))
    }
}
