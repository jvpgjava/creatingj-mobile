package io.github.jvpgjava.creatingj.mobile.feature.notifications

import io.github.jvpgjava.creatingj.mobile.SecureStorage
import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.feature.tasks.ApprovalPresentation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RedactedApprovalNotification(
    val approvalId: String,
    val taskId: String,
    val title: String,
    val body: String,
)

fun interface NotificationSink {
    fun deliver(notification: RedactedApprovalNotification)
}

class PendingApprovalNotifier(
    private val storage: SecureStorage,
    private val sink: NotificationSink = NotificationSink {},
) {
    private val _optInEnabled = MutableStateFlow(storage.get(KEY_OPT_IN) == "true")
    val optInEnabled: StateFlow<Boolean> = _optInEnabled.asStateFlow()

    private val notifiedIds = mutableSetOf<String>()

    fun setOptIn(enabled: Boolean) {
        storage.put(KEY_OPT_IN, if (enabled) "true" else "false")
        _optInEnabled.value = enabled
        if (!enabled) {
            notifiedIds.clear()
        }
    }

    fun notifyIfPending(
        taskTitle: String,
        approvals: List<ApprovalPresentation>,
    ): List<RedactedApprovalNotification> {
        if (!_optInEnabled.value) {
            return emptyList()
        }
        val emitted = mutableListOf<RedactedApprovalNotification>()
        for (item in approvals) {
            if (!item.pending || item.expired) continue
            if (!notifiedIds.add(item.approval.id)) continue
            val notification = buildRedactedNotification(taskTitle, item)
            sink.deliver(notification)
            emitted.add(notification)
        }
        return emitted
    }

    fun buildRedactedNotification(
        taskTitle: String,
        presentation: ApprovalPresentation,
    ): RedactedApprovalNotification {
        val safeTaskTitle = SecretRedactor.redact(taskTitle.trim())
            .replace("\r", " ")
            .replace("\n", " ")
            .take(64)
            .ifBlank { "Tarefa remota" }
        val safeTool = presentation.approval.toolName
            .trim()
            .replace(Regex("[^a-zA-Z0-9_.-]"), "_")
            .take(32)
            .ifBlank { "ferramenta" }

        return RedactedApprovalNotification(
            approvalId = presentation.approval.id,
            taskId = presentation.approval.taskId,
            title = "Aprovação pendente (${presentation.riskLevel.label})",
            body = "Tarefa \"$safeTaskTitle\" aguarda decisão para $safeTool. Abra o CreatingJ para revisar com segurança.",
        )
    }

    fun resetOnLogout() {
        notifiedIds.clear()
    }

    companion object {
        const val KEY_OPT_IN = "creatingj.notifications.approval_opt_in"
    }
}
