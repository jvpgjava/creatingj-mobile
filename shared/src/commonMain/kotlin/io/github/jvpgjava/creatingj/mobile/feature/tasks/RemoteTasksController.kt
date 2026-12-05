package io.github.jvpgjava.creatingj.mobile.feature.tasks

import io.github.jvpgjava.creatingj.mobile.SecureStorage
import io.github.jvpgjava.creatingj.mobile.data.CreateRemoteTaskRequest
import io.github.jvpgjava.creatingj.mobile.data.CreateRemoteTaskResponse
import io.github.jvpgjava.creatingj.mobile.data.RemoteTaskDetailResponse
import io.github.jvpgjava.creatingj.mobile.data.RemoteTaskSummaryResponse
import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.data.TaskEventResponse
import io.github.jvpgjava.creatingj.mobile.data.ToolApprovalResponse
import io.github.jvpgjava.creatingj.mobile.domain.RemoteTaskStatus
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import io.github.jvpgjava.creatingj.mobile.randomBase64Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class BoundedDiffSummary(
    val approvalId: String,
    val toolName: String,
    val targetPath: String,
    val status: String,
    val previewLines: List<String>,
    val truncated: Boolean,
)

data class RemoteTasksUiState(
    val tasks: List<RemoteTaskSummaryResponse> = emptyList(),
    val selectedTaskId: String? = null,
    val selectedDetail: RemoteTaskDetailResponse? = null,
    val timelineEvents: List<TaskEventResponse> = emptyList(),
    val artifactDiffs: List<BoundedDiffSummary> = emptyList(),
    val loading: Boolean = false,
    val creating: Boolean = false,
    val streaming: Boolean = false,
    val lastCreatedOfflineWarning: Boolean = false,
    val statusText: String? = null,
    val errorText: String? = null,
)

object TaskTimelineReducer {
    const val MAX_EVENTS = 500
    const val MAX_DIFF_LINES = 60
    const val MAX_DIFF_CHARS = 4_000

    fun mergeDeduplicated(
        existing: List<TaskEventResponse>,
        incoming: List<TaskEventResponse>,
    ): List<TaskEventResponse> {
        val byKey = LinkedHashMap<String, TaskEventResponse>()
        for (event in existing) {
            val key = dedupKey(event)
            byKey[key] = sanitizeEvent(event)
        }
        for (event in incoming) {
            val key = dedupKey(event)
            if (!byKey.containsKey(key)) {
                byKey[key] = sanitizeEvent(event)
            }
        }
        val list = byKey.values.toList()
        return if (list.size > MAX_EVENTS) list.takeLast(MAX_EVENTS) else list
    }

    fun extractArtifactDiffs(approvals: List<ToolApprovalResponse>): List<BoundedDiffSummary> {
        return approvals.mapNotNull { approval ->
            val path = approval.targetPath?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val rawDiff = approval.diffPreview ?: ""
            val redacted = SecretRedactor.redact(rawDiff)
            val charCapped = if (redacted.length > MAX_DIFF_CHARS) {
                redacted.substring(0, MAX_DIFF_CHARS)
            } else {
                redacted
            }
            val allLines = if (charCapped.isEmpty()) emptyList() else charCapped.lines()
            val truncated = redacted.length > MAX_DIFF_CHARS || allLines.size > MAX_DIFF_LINES
            BoundedDiffSummary(
                approvalId = approval.id,
                toolName = approval.toolName,
                targetPath = path,
                status = approval.status,
                previewLines = allLines.take(MAX_DIFF_LINES),
                truncated = truncated,
            )
        }
    }

    fun isTerminal(statusRaw: String): Boolean {
        return when (RemoteTaskStatus.fromApi(statusRaw)) {
            RemoteTaskStatus.COMPLETED,
            RemoteTaskStatus.FAILED,
            RemoteTaskStatus.CANCELLED,
            -> true
            else -> false
        }
    }

    private fun dedupKey(event: TaskEventResponse): String =
        event.eventKey.ifBlank { event.id }

    private fun sanitizeEvent(event: TaskEventResponse): TaskEventResponse =
        event.copy(message = SecretRedactor.redact(event.message))
}

class RemoteTasksController(
    private val authManager: MobileAuthManager,
    private val storage: SecureStorage,
) {
    private val _state = MutableStateFlow(RemoteTasksUiState())
    val state: StateFlow<RemoteTasksUiState> = _state.asStateFlow()

    private var activeStreamJob: Job? = null

    suspend fun loadTasks(limit: Int = 30) {
        _state.update { it.copy(loading = true, errorText = null) }
        try {
            val response = authManager.withValidToken { token ->
                authManager.currentApiClient().listTasks(token, limit)
            }
            val persistedId = storage.get(KEY_LAST_TASK_ID)
            val candidateId = _state.value.selectedTaskId
                ?: persistedId?.takeIf { id -> response.items.any { it.id == id } }
                ?: response.items.firstOrNull()?.id

            _state.update {
                it.copy(
                    tasks = response.items,
                    selectedTaskId = candidateId,
                    loading = false,
                    statusText = "${response.items.size} tarefa(s) remota(s).",
                    errorText = null,
                )
            }

            if (candidateId != null) {
                selectTask(candidateId)
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Falha ao listar tarefas remotas."),
                )
            }
        }
    }

    suspend fun createTask(
        projectId: String?,
        deviceId: String?,
        title: String,
        instruction: String,
        idempotencyKey: String? = null,
    ): Result<CreateRemoteTaskResponse> {
        val cleanProject = projectId?.trim().orEmpty()
        val cleanDevice = deviceId?.trim().orEmpty()
        val cleanTitle = title.trim()
        val cleanInstruction = instruction.trim()

        if (cleanProject.isEmpty()) {
            val msg = "Selecione explicitamente um projeto antes de enviar a tarefa."
            _state.update { it.copy(errorText = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        if (cleanDevice.isEmpty()) {
            val msg = "Selecione explicitamente um dispositivo pareado antes de enviar a tarefa."
            _state.update { it.copy(errorText = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        if (cleanTitle.isEmpty() || cleanInstruction.isEmpty()) {
            val msg = "Informe título e instrução para a tarefa remota."
            _state.update { it.copy(errorText = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }

        val idemKey = idempotencyKey?.takeIf { it.isNotBlank() } ?: "mob-${randomBase64Url(12)}"
        _state.update { it.copy(creating = true, errorText = null, lastCreatedOfflineWarning = false) }

        return try {
            val created = authManager.withValidToken { token ->
                authManager.currentApiClient().createTask(
                    token,
                    CreateRemoteTaskRequest(
                        deviceId = cleanDevice,
                        projectId = cleanProject,
                        idempotencyKey = idemKey,
                        title = cleanTitle,
                        instruction = cleanInstruction,
                    ),
                )
            }
            storage.put(KEY_LAST_TASK_ID, created.task.id)
            storage.remove(KEY_LAST_EVENT_KEY)

            val offlineWarn = !created.deviceOnline
            val statusMessage = when {
                offlineWarn ->
                    "Computador destino está offline: a tarefa foi enfileirada e pode expirar; ela ainda não executou."
                created.deduplicated ->
                    "Tarefa já registrada anteriormente (idempotência aplicada)."
                else ->
                    "Tarefa enviada ao dispositivo autorizado."
            }

            _state.update { st ->
                val updatedList = listOf(created.task) + st.tasks.filterNot { it.id == created.task.id }
                st.copy(
                    tasks = updatedList,
                    selectedTaskId = created.task.id,
                    creating = false,
                    lastCreatedOfflineWarning = offlineWarn,
                    statusText = statusMessage,
                    errorText = null,
                )
            }
            selectTask(created.task.id)
            Result.success(created)
        } catch (ex: Exception) {
            val safe = SecretRedactor.redact(ex.message ?: "Falha ao criar tarefa remota.")
            _state.update { it.copy(creating = false, errorText = safe) }
            Result.failure(ex)
        }
    }

    suspend fun selectTask(taskId: String) {
        val switchingTask = _state.value.selectedTaskId != taskId
        if (switchingTask) {
            stopStreaming()
        }
        _state.update { it.copy(loading = true, errorText = null) }
        try {
            val detail = authManager.withValidToken { token ->
                authManager.currentApiClient().getTaskDetail(token, taskId)
            }
            val safeDetail = detail.copy(
                task = detail.task.copy(
                    resultSummary = detail.task.resultSummary?.let(SecretRedactor::redact),
                ),
            )
            storage.put(KEY_LAST_TASK_ID, safeDetail.task.id)

            _state.update { st ->
                val baseEvents = if (switchingTask) emptyList() else st.timelineEvents
                val mergedEvents = TaskTimelineReducer.mergeDeduplicated(baseEvents, safeDetail.events)
                mergedEvents.lastOrNull()?.eventKey?.takeIf { it.isNotBlank() }?.let {
                    storage.put(KEY_LAST_EVENT_KEY, it)
                }
                val updatedList = if (st.tasks.any { it.id == safeDetail.task.id }) {
                    st.tasks.map { if (it.id == safeDetail.task.id) safeDetail.task else it }
                } else {
                    listOf(safeDetail.task) + st.tasks
                }
                st.copy(
                    tasks = updatedList,
                    selectedTaskId = safeDetail.task.id,
                    selectedDetail = safeDetail,
                    timelineEvents = mergedEvents,
                    artifactDiffs = TaskTimelineReducer.extractArtifactDiffs(safeDetail.approvals),
                    loading = false,
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Falha ao carregar detalhes da tarefa."),
                )
            }
        }
    }

    fun startStreamingAsync(scope: CoroutineScope, taskId: String) {
        stopStreaming()
        activeStreamJob = scope.launch {
            streamTaskEvents(taskId)
        }
    }

    suspend fun streamTaskEvents(taskId: String) {
        val lastKnownKey = if (_state.value.selectedTaskId == taskId) {
            _state.value.timelineEvents.lastOrNull()?.eventKey?.takeIf { it.isNotBlank() }
                ?: storage.get(KEY_LAST_EVENT_KEY)
        } else {
            null
        }
        _state.update { it.copy(streaming = true, errorText = null) }
        var shouldRefreshDetail = false
        try {
            authManager.withValidToken { token ->
                authManager.currentApiClient().streamTaskEvents(
                    accessToken = token,
                    taskId = taskId,
                    lastEventId = lastKnownKey,
                ) { event ->
                    _state.update { st ->
                        if (st.selectedTaskId != taskId && st.selectedTaskId != null) {
                            return@update st
                        }
                        val merged = TaskTimelineReducer.mergeDeduplicated(st.timelineEvents, listOf(event))
                        merged.lastOrNull()?.eventKey?.takeIf { it.isNotBlank() }?.let {
                            storage.put(KEY_LAST_EVENT_KEY, it)
                        }
                        val upper = event.eventType.uppercase()
                        if (upper.contains("COMPLETED") ||
                            upper.contains("FAILED") ||
                            upper.contains("CANCEL") ||
                            upper.contains("APPROVAL")
                        ) {
                            shouldRefreshDetail = true
                        }
                        st.copy(
                            selectedTaskId = taskId,
                            timelineEvents = merged,
                        )
                    }
                }
            }
            _state.update { it.copy(streaming = false) }
            if (shouldRefreshDetail || _state.value.selectedDetail == null) {
                selectTask(taskId)
            }
        } catch (_: CancellationException) {
            _state.update { it.copy(streaming = false) }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    streaming = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Conexão de progresso interrompida."),
                )
            }
        }
    }

    fun stopStreaming() {
        activeStreamJob?.cancel()
        activeStreamJob = null
        _state.update { it.copy(streaming = false) }
    }

    suspend fun cancelSelectedTask() {
        val taskId = _state.value.selectedTaskId ?: return
        stopStreaming()
        _state.update { it.copy(loading = true, errorText = null) }
        try {
            val cancelled = authManager.withValidToken { token ->
                authManager.currentApiClient().cancelTask(token, taskId)
            }
            _state.update { st ->
                val updatedList = st.tasks.map { if (it.id == taskId) cancelled else it }
                val updatedDetail = st.selectedDetail?.takeIf { it.task.id == taskId }?.copy(task = cancelled)
                st.copy(
                    tasks = updatedList,
                    selectedDetail = updatedDetail,
                    loading = false,
                    statusText = "Tarefa cancelada com sucesso.",
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Falha ao cancelar tarefa."),
                )
            }
        }
    }

    fun resetOnLogout() {
        stopStreaming()
        storage.remove(KEY_LAST_TASK_ID)
        storage.remove(KEY_LAST_EVENT_KEY)
        _state.value = RemoteTasksUiState()
    }

    companion object {
        const val KEY_LAST_TASK_ID = "creatingj.tasks.last_task_id"
        const val KEY_LAST_EVENT_KEY = "creatingj.tasks.last_event_key"
    }
}
