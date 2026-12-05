package io.github.jvpgjava.creatingj.mobile

import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiClient
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import io.github.jvpgjava.creatingj.mobile.feature.auth.StoredMobileSession
import io.github.jvpgjava.creatingj.mobile.feature.tasks.RemoteTasksController
import io.github.jvpgjava.creatingj.mobile.feature.tasks.TaskTimelineReducer
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class F4RemoteTasksTest {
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
    fun createsRemoteTaskWithExplicitDestinationIdempotencyAndOfflineWarning() = runTest {
        val storage = seededStorage()
        var capturedCreateBody = ""

        val engine = MockEngine { req ->
            when {
                req.url.encodedPath == "/api/v1/tasks" && req.method == HttpMethod.Post -> {
                    capturedCreateBody = (req.body as? TextContent)?.text ?: ""
                    respond(
                        content = """
                            {
                              "task": {
                                "id": "task-1",
                                "projectId": "proj-1",
                                "deviceId": "dev-offline",
                                "title": "Refatorar Auth",
                                "instruction": "Extrair validação de token",
                                "status": "QUEUED",
                                "createdAt": "2026-12-05T00:00:00Z",
                                "updatedAt": "2026-12-05T00:00:00Z"
                              },
                              "deviceOnline": false,
                              "deduplicated": false
                            }
                        """.trimIndent(),
                        status = HttpStatusCode.Created,
                        headers = headersOf(HttpHeaders.ContentType, "application/json"),
                    )
                }

                req.url.encodedPath == "/api/v1/tasks/task-1" -> respond(
                    content = """
                        {
                          "task": {
                            "id": "task-1",
                            "projectId": "proj-1",
                            "deviceId": "dev-offline",
                            "title": "Refatorar Auth",
                            "instruction": "Extrair validação de token",
                            "status": "QUEUED",
                            "createdAt": "2026-12-05T00:00:00Z",
                            "updatedAt": "2026-12-05T00:00:00Z"
                          },
                          "events": [
                            {"id":"ev-1","eventKey":"k-1","eventType":"TASK_QUEUED","message":"Tarefa enfileirada","createdAt":"2026-12-05T00:00:01Z"}
                          ],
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
        val controller = RemoteTasksController(auth, storage)

        val missingDevice = controller.createTask("proj-1", null, "Teste", "Rodar")
        assertTrue(missingDevice.isFailure)

        val result = controller.createTask("proj-1", "dev-offline", "Refatorar Auth", "Extrair validação de token")
        assertTrue(result.isSuccess)
        assertTrue(capturedCreateBody.contains("\"projectId\":\"proj-1\""))
        assertTrue(capturedCreateBody.contains("\"deviceId\":\"dev-offline\""))
        assertTrue(capturedCreateBody.contains("\"idempotencyKey\":\"mob-"))
        assertTrue(controller.state.value.lastCreatedOfflineWarning)
        assertTrue(controller.state.value.statusText.orEmpty().contains("offline", ignoreCase = true))
        assertEquals("task-1", storage.get(RemoteTasksController.KEY_LAST_TASK_ID))
    }

    @Test
    fun recoversPersistedTaskOnRestartDeduplicatesSseEventsAndBoundsDiffs() = runTest {
        val storage = seededStorage()
        storage.put(RemoteTasksController.KEY_LAST_TASK_ID, "task-42")
        val bigDiff = (1..100).joinToString("\n") { "+linha $it" }
        var capturedLastEventId: String? = null

        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/v1/tasks" -> respond(
                    content = """
                        {
                          "items": [
                            {
                              "id": "task-42",
                              "projectId": "proj-1",
                              "deviceId": "dev-1",
                              "title": "Aplicar patch",
                              "instruction": "Atualizar README",
                              "status": "RUNNING",
                              "createdAt": "2026-12-05T00:00:00Z",
                              "updatedAt": "2026-12-05T00:00:10Z"
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/tasks/task-42" -> respond(
                    content = """
                        {
                          "task": {
                            "id": "task-42",
                            "projectId": "proj-1",
                            "deviceId": "dev-1",
                            "title": "Aplicar patch",
                            "instruction": "Atualizar README",
                            "status": "RUNNING",
                            "createdAt": "2026-12-05T00:00:00Z",
                            "updatedAt": "2026-12-05T00:00:10Z"
                          },
                          "events": [
                            {"id":"ev-1","eventKey":"k-1","eventType":"TASK_QUEUED","message":"Na fila","createdAt":"2026-12-05T00:00:01Z"},
                            {"id":"ev-2","eventKey":"k-2","eventType":"TASK_STARTED","message":"Iniciado com Bearer supersecret1234567890","createdAt":"2026-12-05T00:00:05Z"}
                          ],
                          "approvals": [
                            {
                              "id": "apr-1",
                              "taskId": "task-42",
                              "toolName": "write_file",
                              "targetPath": "README.md",
                              "diffPreview": ${Json.encodeToString(bigDiff)},
                              "status": "PENDING",
                              "expiresAt": "2026-12-05T00:10:00Z",
                              "createdAt": "2026-12-05T00:00:08Z"
                            }
                          ]
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/tasks/task-42/events/stream" -> {
                    capturedLastEventId = req.headers["Last-Event-ID"]
                    val sse = buildString {
                        append("id: k-1\n")
                        append("event: task_queued\n")
                        append("""data: {"id":"ev-1","eventKey":"k-1","eventType":"TASK_QUEUED","message":"Na fila","createdAt":"2026-12-05T00:00:01Z"}""")
                        append("\n\n")
                        append("id: k-2\n")
                        append("event: task_started\n")
                        append("""data: {"id":"ev-2","eventKey":"k-2","eventType":"TASK_STARTED","message":"Duplicado","createdAt":"2026-12-05T00:00:05Z"}""")
                        append("\n\n")
                        append("id: k-3\n")
                        append("event: progress\n")
                        append("""data: {"id":"ev-3","eventKey":"k-3","eventType":"PROGRESS","message":"Diff preparado","createdAt":"2026-12-05T00:00:09Z"}""")
                        append("\n\n")
                    }
                    respond(
                        content = sse,
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
                    )
                }

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val auth = MobileAuthManager(storage, apiFactory = { url -> CreatingJApiClient(url, engine = engine) })
        val restartedController = RemoteTasksController(auth, storage)

        restartedController.loadTasks()
        assertEquals("task-42", restartedController.state.value.selectedTaskId)
        assertEquals(2, restartedController.state.value.timelineEvents.size)
        assertFalse(restartedController.state.value.timelineEvents[1].message.contains("supersecret1234567890"))

        val diffSummary = restartedController.state.value.artifactDiffs.single()
        assertEquals("README.md", diffSummary.targetPath)
        assertEquals(TaskTimelineReducer.MAX_DIFF_LINES, diffSummary.previewLines.size)
        assertTrue(diffSummary.truncated)

        restartedController.streamTaskEvents("task-42")
        assertEquals("k-2", capturedLastEventId)
        assertEquals(3, restartedController.state.value.timelineEvents.size)
        assertEquals(listOf("k-1", "k-2", "k-3"), restartedController.state.value.timelineEvents.map { it.eventKey })
    }

    @Test
    fun cancelsSelectedTaskAndHandlesForbiddenIdorGracefully() = runTest {
        val storage = seededStorage()

        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/v1/tasks/task-9" -> respond(
                    content = """
                        {
                          "task": {
                            "id": "task-9",
                            "projectId": "proj-1",
                            "deviceId": "dev-1",
                            "title": "Rodar testes",
                            "instruction": "Executar gradle test",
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

                "/api/v1/tasks/task-9/cancel" -> respond(
                    content = """
                        {
                          "id": "task-9",
                          "projectId": "proj-1",
                          "deviceId": "dev-1",
                          "title": "Rodar testes",
                          "instruction": "Executar gradle test",
                          "status": "CANCELLED",
                          "createdAt": "2026-12-05T00:00:00Z",
                          "updatedAt": "2026-12-05T00:01:00Z"
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, "application/json"),
                )

                "/api/v1/tasks/task-other-user" -> respond(
                    content = """{"title":"Forbidden","status":403,"detail":"Acesso negado à tarefa de outra conta."}""",
                    status = HttpStatusCode.Forbidden,
                    headers = headersOf(HttpHeaders.ContentType, "application/problem+json"),
                )

                else -> respond("", HttpStatusCode.NotFound)
            }
        }

        val auth = MobileAuthManager(storage, apiFactory = { url -> CreatingJApiClient(url, engine = engine) })
        val controller = RemoteTasksController(auth, storage)

        controller.selectTask("task-9")
        assertEquals("RUNNING", controller.state.value.selectedDetail?.task?.status)

        controller.cancelSelectedTask()
        assertEquals("CANCELLED", controller.state.value.selectedDetail?.task?.status)

        controller.selectTask("task-other-user")
        assertNotNull(controller.state.value.errorText)
        assertTrue(controller.state.value.errorText.orEmpty().contains("Acesso negado", ignoreCase = true))
    }
}
