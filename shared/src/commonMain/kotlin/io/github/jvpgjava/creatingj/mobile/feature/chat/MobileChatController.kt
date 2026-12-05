package io.github.jvpgjava.creatingj.mobile.feature.chat

import io.github.jvpgjava.creatingj.mobile.data.ConversationSummaryResponse
import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiException
import io.github.jvpgjava.creatingj.mobile.data.OfflineMetadataCache
import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ChatUiMessage(
    val id: String,
    val role: String,
    val content: String,
    val streaming: Boolean = false,
    val cancelled: Boolean = false,
    val totalTokens: Int? = null,
)

data class MobileChatUiState(
    val conversations: List<ConversationSummaryResponse> = emptyList(),
    val activeConversationId: String? = null,
    val messages: List<ChatUiMessage> = emptyList(),
    val streaming: Boolean = false,
    val activeGenerationId: String? = null,
    val loadingHistory: Boolean = false,
    val offlineFallback: Boolean = false,
    val statusText: String? = null,
    val errorText: String? = null,
)

class MobileChatController(
    private val authManager: MobileAuthManager,
    private val offlineCache: OfflineMetadataCache? = null,
) {
    private val _state = MutableStateFlow(MobileChatUiState())
    val state: StateFlow<MobileChatUiState> = _state.asStateFlow()

    private var activeStreamJob: Job? = null
    private var localSeq = 0

    suspend fun loadConversations(page: Int = 0) {
        _state.update { it.copy(loadingHistory = true, errorText = null) }
        try {
            val res = authManager.withValidToken { token ->
                authManager.currentApiClient().listConversations(token, page = page, size = 30)
            }
            offlineCache?.saveConversations(res.items)
            _state.update {
                it.copy(
                    conversations = res.items,
                    loadingHistory = false,
                    offlineFallback = false,
                    statusText = "${res.items.size} conversa(s) sincronizada(s).",
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            val cached = offlineCache?.load()?.conversations.orEmpty()
            if (cached.isNotEmpty() && ex !is CreatingJApiException) {
                val restored = cached.map {
                    ConversationSummaryResponse(
                        id = it.id,
                        title = it.title,
                        createdAt = it.updatedAt,
                        updatedAt = it.updatedAt,
                    )
                }
                _state.update {
                    it.copy(
                        conversations = restored,
                        loadingHistory = false,
                        offlineFallback = true,
                        statusText = "Offline: exibindo títulos salvos (sem mensagens em cache).",
                        errorText = null,
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        loadingHistory = false,
                        errorText = SecretRedactor.redact(ex.message ?: "Falha ao carregar conversas."),
                    )
                }
            }
        }
    }

    suspend fun selectConversation(conversationId: String) {
        activeStreamJob?.cancel()
        activeStreamJob = null
        _state.update { it.copy(loadingHistory = true, streaming = false, errorText = null) }
        try {
            val history = authManager.withValidToken { token ->
                authManager.currentApiClient().getConversation(token, conversationId)
            }
            val ordered = history.messages.sortedBy { it.sequenceNum }.map { msg ->
                ChatUiMessage(
                    id = msg.id,
                    role = msg.role.uppercase(),
                    content = msg.content,
                    streaming = false,
                )
            }
            _state.update {
                it.copy(
                    activeConversationId = history.conversation.id,
                    messages = ordered,
                    loadingHistory = false,
                    activeGenerationId = null,
                    statusText = "Histórico carregado.",
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    loadingHistory = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Falha ao abrir conversa."),
                )
            }
        }
    }

    fun startNewConversation() {
        activeStreamJob?.cancel()
        activeStreamJob = null
        _state.update {
            it.copy(
                activeConversationId = null,
                messages = emptyList(),
                streaming = false,
                activeGenerationId = null,
                statusText = "Nova conversa pronta.",
                errorText = null,
            )
        }
    }

    fun sendMessageAsync(scope: CoroutineScope, rawPrompt: String): Job {
        val job = scope.launch { sendMessage(rawPrompt) }
        activeStreamJob = job
        return job
    }

    suspend fun sendMessage(rawPrompt: String) {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty() || _state.value.streaming) return

        val userId = "local-u-${++localSeq}"
        val assistantId = "local-a-${++localSeq}"

        _state.update {
            it.copy(
                messages = it.messages + listOf(
                    ChatUiMessage(id = userId, role = "USER", content = prompt),
                    ChatUiMessage(id = assistantId, role = "ASSISTANT", content = "", streaming = true),
                ),
                streaming = true,
                activeGenerationId = null,
                statusText = "Conectando ao CreatingJ...",
                errorText = null,
            )
        }

        val buffer = StringBuilder()
        var finalTokens: Int? = null
        var streamError: String? = null

        try {
            val convId = _state.value.activeConversationId ?: run {
                val title = prompt.lineSequence().firstOrNull()?.take(60)?.ifBlank { "Nova conversa" } ?: "Nova conversa"
                val created = authManager.withValidToken { token ->
                    authManager.currentApiClient().createConversation(token, title = title)
                }
                _state.update {
                    it.copy(
                        activeConversationId = created.id,
                        conversations = listOf(created) + it.conversations.filterNot { c -> c.id == created.id },
                    )
                }
                created.id
            }

            authManager.withValidToken { token ->
                authManager.currentApiClient().streamMessage(token, convId, prompt) { ev ->
                    if (ev.generationId.isNotBlank()) {
                        _state.update { it.copy(activeGenerationId = ev.generationId) }
                    }
                    if (!ev.delta.isNullOrEmpty()) {
                        if (buffer.length < MAX_STREAM_CHARS) {
                            buffer.append(ev.delta)
                            if (buffer.length >= MAX_STREAM_CHARS) {
                                buffer.append("\n[resposta truncada para proteção de memória]")
                            }
                            updateAssistant(assistantId, buffer.toString(), streaming = true, cancelled = false, tokens = null)
                        }
                    }
                    if (ev.totalTokens != null) {
                        finalTokens = ev.totalTokens
                    }
                    if (ev.status.equals("ERROR", ignoreCase = true) || !ev.errorCode.isNullOrBlank()) {
                        streamError = "Erro na geração (${ev.errorCode ?: "ERROR"})."
                    }
                }
            }

            updateAssistant(
                id = assistantId,
                content = buffer.toString(),
                streaming = false,
                cancelled = false,
                tokens = finalTokens,
            )
            _state.update {
                it.copy(
                    streaming = false,
                    activeGenerationId = null,
                    statusText = if (streamError == null) "Concluído." else null,
                    errorText = streamError,
                )
            }
        } catch (cancelEx: CancellationException) {
            val partial = buffer.toString().ifBlank { "[Geração cancelada pelo usuário]" }
            updateAssistant(assistantId, partial, streaming = false, cancelled = true, tokens = null)
            _state.update {
                it.copy(
                    streaming = false,
                    activeGenerationId = null,
                    statusText = "Geração interrompida.",
                )
            }
            throw cancelEx
        } catch (ex: Exception) {
            val msg = SecretRedactor.redact(ex.message ?: "Erro ao enviar mensagem.")
            updateAssistant(assistantId, buffer.toString(), streaming = false, cancelled = false, tokens = null)
            _state.update {
                it.copy(
                    streaming = false,
                    activeGenerationId = null,
                    statusText = null,
                    errorText = msg,
                )
            }
        }
    }

    suspend fun cancelStream() {
        val convId = _state.value.activeConversationId
        val genId = _state.value.activeGenerationId
        activeStreamJob?.cancel()
        activeStreamJob = null
        if (convId != null && genId != null) {
            runCatching {
                authManager.withValidToken { token ->
                    authManager.currentApiClient().cancelGeneration(token, convId, genId)
                }
            }
        }
        _state.update {
            it.copy(
                streaming = false,
                activeGenerationId = null,
                statusText = "Geração cancelada.",
            )
        }
    }

    fun resetOnLogout() {
        activeStreamJob?.cancel()
        activeStreamJob = null
        _state.value = MobileChatUiState()
    }

    private fun updateAssistant(
        id: String,
        content: String,
        streaming: Boolean,
        cancelled: Boolean,
        tokens: Int?,
    ) {
        _state.update { st ->
            st.copy(
                messages = st.messages.map { m ->
                    if (m.id == id) {
                        m.copy(
                            content = content,
                            streaming = streaming,
                            cancelled = cancelled,
                            totalTokens = tokens,
                        )
                    } else {
                        m
                    }
                },
            )
        }
    }

    companion object {
        private const val MAX_STREAM_CHARS = 120_000
    }
}
