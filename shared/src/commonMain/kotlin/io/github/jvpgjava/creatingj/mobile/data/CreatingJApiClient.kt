package io.github.jvpgjava.creatingj.mobile.data

import io.github.jvpgjava.creatingj.mobile.domain.TransportUrlValidator
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonPrimitive

class CreatingJApiException(
    val status: Int,
    val errorCode: String,
    override val message: String,
    val traceId: String? = null,
) : RuntimeException(message)

class CreatingJApiClient(
    rawBaseUrl: String,
    engine: HttpClientEngine? = null,
) {
    val baseUrl: String = TransportUrlValidator.validateBaseUrl(rawBaseUrl)

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val http: HttpClient = if (engine != null) {
        HttpClient(engine) {
            expectSuccess = false
            install(ContentNegotiation) { json(json) }
        }
    } else {
        HttpClient {
            expectSuccess = false
            install(ContentNegotiation) { json(json) }
        }
    }

    suspend fun systemStatus(): SystemStatusResponse =
        decode(http.get("$baseUrl/api/v1/system/status"))

    suspend fun exchangePkceToken(request: PkceTokenRequest): TokenPairResponse =
        decode(
            http.post("$baseUrl/api/v1/auth/pkce/token") {
                contentType(ContentType.Application.Json)
                setBody(request)
            },
        )

    suspend fun refreshToken(refreshToken: String): TokenPairResponse =
        decode(
            http.post("$baseUrl/api/v1/auth/token/refresh") {
                contentType(ContentType.Application.Json)
                setBody(RefreshTokenRequest(refreshToken))
            },
        )

    suspend fun logout(accessToken: String) {
        val resp = http.post("$baseUrl/api/v1/auth/logout") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        ensureSuccess(resp)
    }

    suspend fun me(accessToken: String): CurrentUserResponse =
        decode(
            http.get("$baseUrl/api/v1/auth/me") {
                header(HttpHeaders.Authorization, "Bearer $accessToken")
            },
        )

    suspend fun listConversations(
        accessToken: String,
        page: Int = 0,
        size: Int = 30,
    ): ConversationsPageResponse = decode(
        http.get("$baseUrl/api/v1/conversations?page=$page&size=$size") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun createConversation(
        accessToken: String,
        title: String,
        modelId: String? = null,
    ): ConversationSummaryResponse = decode(
        http.post("$baseUrl/api/v1/conversations") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(CreateConversationRequest(title, modelId))
        },
    )

    suspend fun getConversation(
        accessToken: String,
        conversationId: String,
    ): ConversationHistoryResponse = decode(
        http.get("$baseUrl/api/v1/conversations/${conversationId.encodeURLPathPart()}") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun cancelGeneration(
        accessToken: String,
        conversationId: String,
        generationId: String,
    ): GenerationSummaryResponse = decode(
        http.post(
            "$baseUrl/api/v1/conversations/${conversationId.encodeURLPathPart()}/generations/${generationId.encodeURLPathPart()}/cancel",
        ) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun streamMessage(
        accessToken: String,
        conversationId: String,
        content: String,
        onEvent: (SseGenerationEventPayload) -> Unit,
    ) {
        val url = "$baseUrl/api/v1/conversations/${conversationId.encodeURLPathPart()}/messages/stream"
        http.preparePost(url) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header(HttpHeaders.Accept, "text/event-stream")
            contentType(ContentType.Application.Json)
            setBody(SendMessageRequest(content))
        }.execute { response ->
            if (response.status.value !in 200..299) {
                throw parseError(response.status.value, response.bodyAsText())
            }
            val channel = response.bodyAsChannel()
            val dataLines = mutableListOf<String>()
            while (!channel.isClosedForRead) {
                currentCoroutineContext().ensureActive()
                val rawLine = channel.readUTF8Line() ?: break
                val line = rawLine.trimEnd('\r')
                if (line.isEmpty()) {
                    if (dataLines.isNotEmpty()) {
                        val joined = dataLines.joinToString("\n")
                        dataLines.clear()
                        runCatching { json.decodeFromString<SseGenerationEventPayload>(joined) }
                            .onSuccess(onEvent)
                    }
                    continue
                }
                if (line.startsWith("data:")) {
                    val v = line.removePrefix("data:")
                    dataLines.add(if (v.startsWith(" ")) v.substring(1) else v)
                }
            }
            if (dataLines.isNotEmpty()) {
                val joined = dataLines.joinToString("\n")
                runCatching { json.decodeFromString<SseGenerationEventPayload>(joined) }
                    .onSuccess(onEvent)
            }
        }
    }

    suspend fun listProjects(accessToken: String): ProjectsPageResponse = decode(
        http.get("$baseUrl/api/v1/projects?page=0&size=50") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun listDevices(accessToken: String): DevicesResponse = decode(
        http.get("$baseUrl/api/v1/devices") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun createPairingChallenge(
        accessToken: String,
        request: CreatePairingChallengeRequest,
    ): PairingChallengeResponse = decode(
        http.post("$baseUrl/api/v1/devices/pairing-challenges") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(request)
        },
    )

    suspend fun revokeDevice(accessToken: String, deviceId: String): DeviceSummaryResponse = decode(
        http.post("$baseUrl/api/v1/devices/${deviceId.encodeURLPathPart()}/revoke") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun listTasks(accessToken: String, limit: Int = 30): RemoteTasksResponse = decode(
        http.get("$baseUrl/api/v1/tasks?limit=$limit") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun createTask(
        accessToken: String,
        request: CreateRemoteTaskRequest,
    ): CreateRemoteTaskResponse = decode(
        http.post("$baseUrl/api/v1/tasks") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(request)
        },
    )

    suspend fun getTaskDetail(accessToken: String, taskId: String): RemoteTaskDetailResponse = decode(
        http.get("$baseUrl/api/v1/tasks/${taskId.encodeURLPathPart()}") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun cancelTask(accessToken: String, taskId: String): RemoteTaskSummaryResponse = decode(
        http.post("$baseUrl/api/v1/tasks/${taskId.encodeURLPathPart()}/cancel") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    suspend fun streamTaskEvents(
        accessToken: String,
        taskId: String,
        lastEventId: String? = null,
        onEvent: (TaskEventResponse) -> Unit,
    ) {
        val url = "$baseUrl/api/v1/tasks/${taskId.encodeURLPathPart()}/events/stream"
        http.prepareGet(url) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header(HttpHeaders.Accept, "text/event-stream")
            if (!lastEventId.isNullOrBlank()) {
                header("Last-Event-ID", lastEventId)
            }
        }.execute { response ->
            if (response.status.value !in 200..299) {
                throw parseError(response.status.value, response.bodyAsText())
            }
            val channel = response.bodyAsChannel()
            val dataLines = mutableListOf<String>()
            while (!channel.isClosedForRead) {
                currentCoroutineContext().ensureActive()
                val rawLine = channel.readUTF8Line() ?: break
                val line = rawLine.trimEnd('\r')
                if (line.isEmpty()) {
                    if (dataLines.isNotEmpty()) {
                        val joined = dataLines.joinToString("\n")
                        dataLines.clear()
                        runCatching { json.decodeFromString<TaskEventResponse>(joined) }
                            .onSuccess(onEvent)
                    }
                    continue
                }
                if (line.startsWith("data:")) {
                    val v = line.removePrefix("data:")
                    dataLines.add(if (v.startsWith(" ")) v.substring(1) else v)
                }
            }
            if (dataLines.isNotEmpty()) {
                val joined = dataLines.joinToString("\n")
                runCatching { json.decodeFromString<TaskEventResponse>(joined) }
                    .onSuccess(onEvent)
            }
        }
    }

    suspend fun decideApproval(
        accessToken: String,
        taskId: String,
        approvalId: String,
        action: String,
    ): ToolApprovalDecisionResponse = decode(
        http.post(
            "$baseUrl/api/v1/tasks/${taskId.encodeURLPathPart()}/approvals/${approvalId.encodeURLPathPart()}/decision",
        ) {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            contentType(ContentType.Application.Json)
            setBody(ToolApprovalDecisionRequest(action))
        },
    )

    suspend fun usageSummary(accessToken: String): UsageSummaryResponse = decode(
        http.get("$baseUrl/api/v1/usage/me") {
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        },
    )

    fun close() {
        http.close()
    }

    private suspend inline fun <reified T> decode(response: HttpResponse): T {
        val text = response.bodyAsText()
        if (response.status.value !in 200..299) {
            throw parseError(response.status.value, text)
        }
        return json.decodeFromString(text)
    }

    private suspend fun ensureSuccess(response: HttpResponse) {
        if (response.status.value !in 200..299) {
            throw parseError(response.status.value, response.bodyAsText())
        }
    }

    private fun parseError(status: Int, body: String): CreatingJApiException {
        val problem = runCatching { json.decodeFromString<ProblemDetail>(body) }.getOrNull()
        val propCode = problem?.properties?.get("errorCode")?.jsonPrimitive?.content
        val propTrace = problem?.properties?.get("traceId")?.jsonPrimitive?.content
        val code = problem?.errorCode ?: propCode ?: "HTTP_$status"
        val trace = problem?.traceId ?: propTrace
        val rawDetail = problem?.detail ?: problem?.title ?: when (status) {
            401 -> "Sessão expirada ou não autenticado."
            403 -> "Acesso negado."
            429 -> "Limite de requisições atingido."
            else -> "Erro HTTP $status"
        }
        return CreatingJApiException(status, code, SecretRedactor.redact(rawDetail), trace)
    }
}
