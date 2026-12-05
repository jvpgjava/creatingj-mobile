package io.github.jvpgjava.creatingj.mobile

import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiClient
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import io.github.jvpgjava.creatingj.mobile.feature.auth.StoredMobileSession
import io.github.jvpgjava.creatingj.mobile.feature.devices.DevicesController
import io.github.jvpgjava.creatingj.mobile.feature.projects.ProjectsController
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
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class F3ProjectsDevicesTest {
    @Test
    fun managesProjectsPairingChallengeOnlineOfflineStatusAndDeviceRevocation() = runTest {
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
                "/api/v1/projects" -> respond(
                    content = """
                        {
                          "items": [
                            {"id":"proj-1","name":"CreatingJ Core","slug":"creatingj-core","createdAt":"2026-12-05T00:00:00Z","updatedAt":"2026-12-05T00:00:00Z"}
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/devices" -> respond(
                    content = """
                        {
                          "items": [
                            {"id":"dev-1","name":"Workstation-Win","platform":"windows","status":"ACTIVE","online":true,"createdAt":"2026-12-05T00:00:00Z"},
                            {"id":"dev-2","name":"Notebook-Linux","platform":"linux","status":"ACTIVE","online":false,"createdAt":"2026-12-05T00:00:00Z"}
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/devices/pairing-challenges" -> respond(
                    content = """{"challengeId":"ch-1","pairingCode":"CRJ-9482","deviceName":"PC-Casa","platform":"windows","expiresAt":"2026-12-05T00:15:00Z"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/devices/dev-1/revoke" -> respond(
                    content = """{"id":"dev-1","name":"Workstation-Win","platform":"windows","status":"REVOKED","online":false,"createdAt":"2026-12-05T00:00:00Z","revokedAt":"2026-12-05T00:05:00Z"}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val auth = MobileAuthManager(storage, apiFactory = { url -> CreatingJApiClient(url, engine = engine) })
        val projects = ProjectsController(auth)
        val devices = DevicesController(auth)

        projects.loadProjects()
        assertEquals(1, projects.state.value.projects.size)
        projects.selectProject("proj-1")
        assertEquals("proj-1", projects.state.value.selectedProjectId)

        devices.loadDevices()
        assertEquals(2, devices.state.value.devices.size)
        assertTrue(devices.selectTargetDevice("dev-1"))
        assertEquals("dev-1", devices.state.value.selectedDeviceId)

        devices.createPairingChallenge("PC-Casa", "windows")
        assertEquals("CRJ-9482", devices.state.value.activeChallenge?.pairingCode)
        devices.dismissPairingCode()
        assertNull(devices.state.value.activeChallenge)

        // Revoking selected device must unselect it and block future selection
        devices.revokeDevice("dev-1")
        assertNull(devices.state.value.selectedDeviceId)
        assertFalse(devices.selectTargetDevice("dev-1"))
        assertNotNull(devices.state.value.errorText)

        // Offline active device can still be selected with clear offline status
        assertTrue(devices.selectTargetDevice("dev-2"))
        assertTrue(devices.state.value.statusText.orEmpty().contains("offline", ignoreCase = true))
    }
}
