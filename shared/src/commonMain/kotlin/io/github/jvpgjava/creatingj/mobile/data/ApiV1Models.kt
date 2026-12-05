package io.github.jvpgjava.creatingj.mobile.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class ProblemDetail(
    val type: String? = null,
    val title: String? = null,
    val status: Int? = null,
    val detail: String? = null,
    val errorCode: String? = null,
    val traceId: String? = null,
    val properties: JsonObject? = null,
)

@Serializable
data class SystemStatusResponse(
    val service: String,
    val apiVersion: String,
    val status: String,
    val timestamp: String,
)

@Serializable
data class CurrentUserResponse(
    val id: String,
    val email: String,
    val displayName: String,
    val status: String,
    val roles: List<String> = emptyList(),
    val sessionId: String? = null,
    val sessionExpiresAt: String? = null,
)

@Serializable
data class PkceTokenRequest(
    val code: String,
    val clientId: String,
    val redirectUri: String,
    val codeVerifier: String,
)

@Serializable
data class RefreshTokenRequest(
    val refreshToken: String,
)

@Serializable
data class TokenPairResponse(
    val accessToken: String,
    val tokenType: String,
    val accessTokenExpiresAt: String,
    val refreshToken: String,
    val refreshTokenExpiresAt: String,
    val userId: String,
    val email: String,
    val roles: List<String> = emptyList(),
)

@Serializable
data class CreateConversationRequest(
    val title: String,
    val modelId: String? = null,
)

@Serializable
data class ConversationSummaryResponse(
    val id: String,
    val title: String,
    val modelId: String? = null,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class ConversationsPageResponse(
    val items: List<ConversationSummaryResponse> = emptyList(),
    val page: Int = 0,
    val size: Int = 30,
    val totalElements: Long = 0,
)

@Serializable
data class SendMessageRequest(
    val content: String,
)

@Serializable
data class MessageResponse(
    val id: String,
    val role: String,
    val content: String,
    val sequenceNum: Int,
    val createdAt: String,
)

@Serializable
data class GenerationSummaryResponse(
    val id: String,
    val modelId: String? = null,
    val status: String,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val errorCode: String? = null,
    val createdAt: String,
    val completedAt: String? = null,
)

@Serializable
data class ConversationHistoryResponse(
    val conversation: ConversationSummaryResponse,
    val messages: List<MessageResponse> = emptyList(),
    val generations: List<GenerationSummaryResponse> = emptyList(),
)

@Serializable
data class SseGenerationEventPayload(
    val generationId: String = "",
    val status: String = "",
    val delta: String? = null,
    val assistantMessageId: String? = null,
    val promptTokens: Int? = null,
    val completionTokens: Int? = null,
    val totalTokens: Int? = null,
    val errorCode: String? = null,
)

@Serializable
data class ProjectResponse(
    val id: String,
    val name: String,
    val slug: String,
    val description: String? = null,
    val createdAt: String,
    val updatedAt: String,
)

@Serializable
data class ProjectsPageResponse(
    val items: List<ProjectResponse> = emptyList(),
    val page: Int = 0,
    val size: Int = 50,
    val totalElements: Long = 0,
)

@Serializable
data class CreatePairingChallengeRequest(
    val deviceName: String,
    val platform: String,
)

@Serializable
data class PairingChallengeResponse(
    val challengeId: String,
    val pairingCode: String,
    val deviceName: String,
    val platform: String,
    val expiresAt: String,
)

@Serializable
data class DeviceSummaryResponse(
    val id: String,
    val name: String,
    val platform: String,
    val status: String,
    val online: Boolean,
    val lastHeartbeatAt: String? = null,
    val createdAt: String,
    val revokedAt: String? = null,
)

@Serializable
data class DevicesResponse(
    val items: List<DeviceSummaryResponse> = emptyList(),
)

@Serializable
data class CreateRemoteTaskRequest(
    val deviceId: String,
    val projectId: String,
    val idempotencyKey: String? = null,
    val title: String,
    val instruction: String,
)

@Serializable
data class RemoteTaskSummaryResponse(
    val id: String,
    val projectId: String,
    val deviceId: String,
    val title: String,
    val instruction: String,
    val status: String,
    val leaseExpiresAt: String? = null,
    val resultSummary: String? = null,
    val errorCode: String? = null,
    val createdAt: String,
    val updatedAt: String,
    val completedAt: String? = null,
)

@Serializable
data class CreateRemoteTaskResponse(
    val task: RemoteTaskSummaryResponse,
    val deviceOnline: Boolean,
    val deduplicated: Boolean,
)

@Serializable
data class RemoteTasksResponse(
    val items: List<RemoteTaskSummaryResponse> = emptyList(),
)

@Serializable
data class TaskEventResponse(
    val id: String,
    val eventKey: String,
    val eventType: String,
    val message: String,
    val createdAt: String,
)

@Serializable
data class ToolApprovalResponse(
    val id: String,
    val taskId: String,
    val toolName: String,
    val targetPath: String? = null,
    val commandText: String? = null,
    val diffPreview: String? = null,
    val status: String,
    val expiresAt: String,
    val decidedAt: String? = null,
    val createdAt: String,
)

@Serializable
data class RemoteTaskDetailResponse(
    val task: RemoteTaskSummaryResponse,
    val events: List<TaskEventResponse> = emptyList(),
    val approvals: List<ToolApprovalResponse> = emptyList(),
)

@Serializable
data class ToolApprovalDecisionRequest(
    val action: String,
)

@Serializable
data class ToolApprovalDecisionResponse(
    val task: RemoteTaskSummaryResponse,
    val approval: ToolApprovalResponse,
)

@Serializable
data class UserQuotaResponse(
    val userId: String,
    val dailyTokenLimit: Long,
    val dailyRequestLimit: Int,
    val maxConcurrentGenerations: Int,
    val updatedAt: String,
)

@Serializable
data class UsageSummaryResponse(
    val windowStart: String,
    val windowEnd: String,
    val usedTokens: Long,
    val usedRequests: Int,
    val remainingTokens: Long,
    val remainingRequests: Int,
    val quota: UserQuotaResponse,
)
