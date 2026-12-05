package io.github.jvpgjava.creatingj.mobile.domain

enum class UiScreenState {
    LOADING,
    READY,
    OFFLINE,
    EXPIRED_SESSION,
    ERROR,
}

enum class RemoteTaskStatus {
    QUEUED,
    RUNNING,
    WAITING_APPROVAL,
    COMPLETED,
    FAILED,
    CANCELLED,
    UNKNOWN;

    companion object {
        fun fromApi(raw: String): RemoteTaskStatus = when (raw.trim().uppercase()) {
            "QUEUED", "PENDING" -> QUEUED
            "RUNNING", "IN_PROGRESS" -> RUNNING
            "WAITING_APPROVAL", "AWAITING_APPROVAL" -> WAITING_APPROVAL
            "COMPLETED", "DONE", "SUCCEEDED" -> COMPLETED
            "FAILED", "ERROR", "EXPIRED" -> FAILED
            "CANCELLED", "CANCELED" -> CANCELLED
            else -> UNKNOWN
        }
    }
}

enum class AppTab(val label: String) {
    CHAT("Chat"),
    PROJECTS("Projetos"),
    DEVICES("Dispositivos"),
    TASKS("Tarefas"),
    ACCOUNT("Conta"),
}

class MobileSecurityException(
    val code: String,
    override val message: String,
) : RuntimeException(message)

object TransportUrlValidator {
    private val allowedLoopbackHosts = setOf("localhost", "127.0.0.1", "::1", "[::1]", "10.0.2.2")

    fun validateBaseUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.startsWith("https://", ignoreCase = true) && trimmed.length > "https://".length) {
            return trimmed
        }
        if (trimmed.startsWith("http://", ignoreCase = true)) {
            val rest = trimmed.substring("http://".length)
            val hostPort = rest.substringBefore('/')
            val host = if (hostPort.startsWith("[")) {
                hostPort.substringBefore(']') + "]"
            } else {
                hostPort.substringBefore(':')
            }.lowercase()
            if (host in allowedLoopbackHosts) {
                return trimmed
            }
        }
        throw MobileSecurityException(
            "INSECURE_TRANSPORT",
            "HTTP sem TLS é permitido apenas em loopback local/emulador; use HTTPS para servidores remotos.",
        )
    }
}
