package io.github.jvpgjava.creatingj.mobile

import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiClient
import io.github.jvpgjava.creatingj.mobile.data.OfflineMetadataCache
import io.github.jvpgjava.creatingj.mobile.data.ToolApprovalResponse
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import io.github.jvpgjava.creatingj.mobile.feature.auth.StoredMobileSession
import io.github.jvpgjava.creatingj.mobile.feature.notifications.PendingApprovalNotifier
import io.github.jvpgjava.creatingj.mobile.feature.notifications.RedactedApprovalNotification
import io.github.jvpgjava.creatingj.mobile.feature.projects.ProjectsController
import io.github.jvpgjava.creatingj.mobile.feature.tasks.ApprovalPolicyGuard
import io.github.jvpgjava.creatingj.mobile.feature.tasks.RemoteTasksController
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

class F6OfflineNotificationsTest {
    private fun seededStorage(): InMemorySecureStorage {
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
        return storage
    }

    @Test
    fun offlineMetadataCacheStoresOnlyMetadataNeverCodeAndSurvivesOfflineLaunch() = runTest {
        val storage = seededStorage()
        val cache = OfflineMetadataCache(storage)
        var networkOffline = false

        val engine = MockEngine { req ->
            if (networkOffline) {
                throw RuntimeException("No route to host")
            }
            when (req.url.encodedPath) {
                "/api/v1/projects" -> respond(
                    content = """
                        {
                          "items": [
                            {"id":"proj-1","name":"CreatingJ Core","slug":"creatingj-core","description":"SECRET_CODE_BODY","createdAt":"2026-12-05T00:00:00Z","updatedAt":"2026-12-05T00:00:00Z"}
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/tasks" -> respond(
                    content = """
                        {
                          "items": [
                            {
                              "id": "task-77",
                              "projectId": "proj-1",
                              "deviceId": "dev-1",
                              "title": "Build release Bearer mysecrettoken123456",
                              "instruction": "SENSITIVE_PRIVATE_SOURCE_CODE_SNIPPET",
                              "status": "RUNNING",
                              "createdAt": "2026-12-05T00:00:00Z",
                              "updatedAt": "2026-12-05T00:00:00Z"
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/tasks/task-77" -> respond(
                    content = """
                        {
                          "task": {
                            "id": "task-77",
                            "projectId": "proj-1",
                            "deviceId": "dev-1",
                            "title": "Build release",
                            "instruction": "SENSITIVE_PRIVATE_SOURCE_CODE_SNIPPET",
                            "status": "RUNNING",
                            "createdAt": "2026-12-05T00:00:00Z",
                            "updatedAt": "2026-12-05T00:00:00Z"
                          },
                          "events": [],
                          "approvals": []
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val auth = MobileAuthManager(storage, apiFactory = { url -> CreatingJApiClient(url, engine = engine) })
        val projects = ProjectsController(auth, offlineCache = cache)
        val tasks = RemoteTasksController(auth, storage, offlineCache = cache)

        projects.loadProjects()
        tasks.loadTasks()

        val rawCache = storage.get(OfflineMetadataCache.STORAGE_KEY).orEmpty()
        assertFalse(rawCache.contains("SENSITIVE_PRIVATE_SOURCE_CODE_SNIPPET"))
        assertFalse(rawCache.contains("SECRET_CODE_BODY"))
        assertFalse(rawCache.contains("mysecrettoken123456"))

        networkOffline = true
        val offlineProjects = ProjectsController(auth, offlineCache = cache)
        val offlineTasks = RemoteTasksController(auth, storage, offlineCache = cache)

        offlineProjects.loadProjects()
        offlineTasks.loadTasks()

        assertTrue(offlineProjects.state.value.offlineFallback)
        assertEquals(1, offlineProjects.state.value.projects.size)
        assertTrue(offlineTasks.state.value.offlineFallback)
        assertEquals(1, offlineTasks.state.value.tasks.size)
        assertEquals("", offlineTasks.state.value.tasks.single().instruction)

        offlineTasks.resetOnLogout()
        assertTrue(cache.load().tasks.isEmpty())
    }

    @Test
    fun notificationsAreOptInRedactedDeduplicatedAndNeverRequiredForApprovals() = runTest {
        val storage = seededStorage()
        val delivered = mutableListOf<RedactedApprovalNotification>()
        val notifier = PendingApprovalNotifier(storage) { delivered.add(it) }

        assertFalse(notifier.optInEnabled.value)

        val nowMs = ApprovalPolicyGuard.parseIsoUtcMillis("2026-12-05T12:00:00Z")!!
        val approval = ToolApprovalResponse(
            id = "apr-99",
            taskId = "task-99",
            toolName = "run_command",
            targetPath = ".env",
            commandText = "export API_KEY=super_secret_command_value && gradle build",
            diffPreview = "+SECRET_LINE=do_not_leak",
            status = "PENDING",
            expiresAt = "2026-12-05T12:15:00Z",
            createdAt = "2026-12-05T11:59:00Z",
        )
        val presentation = ApprovalPolicyGuard.present(approval, "dev-1", nowMs)

        // Opt-in disabled by default -> zero notifications emitted
        assertTrue(notifier.notifyIfPending("Deploy Bearer token1234567890", listOf(presentation)).isEmpty())
        assertEquals(0, delivered.size)

        // User opts in -> emits once with strict redaction (zero command/diff/secret)
        notifier.setOptIn(true)
        val emitted = notifier.notifyIfPending("Deploy Bearer token1234567890", listOf(presentation))
        assertEquals(1, emitted.size)
        assertEquals(1, delivered.size)
        val note = delivered.single()
        assertFalse(note.body.contains("super_secret_command_value"))
        assertFalse(note.body.contains("do_not_leak"))
        assertFalse(note.body.contains("token1234567890"))
        assertTrue(note.title.contains("Alto risco"))

        // Deduplicates on reconnect/refresh
        assertTrue(notifier.notifyIfPending("Deploy", listOf(presentation)).isEmpty())
        assertEquals(1, delivered.size)
    }
}
