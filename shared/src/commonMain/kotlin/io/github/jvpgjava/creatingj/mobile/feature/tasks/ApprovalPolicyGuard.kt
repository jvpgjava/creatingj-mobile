package io.github.jvpgjava.creatingj.mobile.feature.tasks

import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.data.ToolApprovalResponse
import io.github.jvpgjava.creatingj.mobile.domain.MobileSecurityException
import io.github.jvpgjava.creatingj.mobile.sha256Base64Url

enum class ApprovalRiskLevel(val label: String) {
    HIGH("Alto risco"),
    MEDIUM("Risco médio"),
    LOW("Baixo risco"),
}

data class ApprovalPresentation(
    val approval: ToolApprovalResponse,
    val deviceId: String,
    val riskLevel: ApprovalRiskLevel,
    val riskReason: String,
    val scopeFingerprint: String,
    val redactedCommand: String?,
    val boundedDiffLines: List<String>,
    val diffTruncated: Boolean,
    val expired: Boolean,
    val pending: Boolean,
)

object ApprovalPolicyGuard {
    private val highRiskToolMarkers = listOf("shell", "exec", "command", "terminal", "bash", "powershell", "cmd")
    private val sensitivePathMarkers = listOf(
        ".env",
        ".ssh",
        "id_rsa",
        "keystore",
        ".jks",
        "secret",
        "credential",
        "androidmanifest.xml",
        "build.gradle",
        "jenkinsfile",
        "dockerfile",
        "pom.xml",
        "cargo.toml",
        "package.json",
    )

    fun computeFingerprint(approval: ToolApprovalResponse, deviceId: String): String {
        val canonical = listOf(
            approval.taskId.trim(),
            approval.id.trim(),
            deviceId.trim(),
            approval.toolName.trim(),
            approval.targetPath?.trim().orEmpty(),
            approval.commandText.orEmpty(),
            approval.diffPreview.orEmpty(),
            approval.expiresAt.trim(),
        ).joinToString("\u001F")
        return sha256Base64Url(canonical)
    }

    fun classifyRisk(approval: ToolApprovalResponse): Pair<ApprovalRiskLevel, String> {
        val toolLower = approval.toolName.trim().lowercase()
        val pathLower = approval.targetPath?.trim()?.lowercase().orEmpty()
        if (!approval.commandText.isNullOrBlank() || highRiskToolMarkers.any { toolLower.contains(it) }) {
            return ApprovalRiskLevel.HIGH to "Execução de comando no dispositivo autorizado (ação única)."
        }
        if (pathLower.isNotEmpty() && sensitivePathMarkers.any { pathLower.contains(it) }) {
            return ApprovalRiskLevel.HIGH to "Alteração em arquivo sensível de configuração, build ou segurança."
        }
        if (pathLower.isNotEmpty() || !approval.diffPreview.isNullOrBlank()) {
            return ApprovalRiskLevel.MEDIUM to "Modificação de arquivo no workspace do projeto."
        }
        return ApprovalRiskLevel.LOW to "Operação restrita sem escrita direta em shell."
    }

    fun present(
        approval: ToolApprovalResponse,
        deviceId: String,
        nowEpochMillis: Long,
    ): ApprovalPresentation {
        val (riskLevel, riskReason) = classifyRisk(approval)
        val rawDiff = approval.diffPreview.orEmpty()
        val redactedDiff = SecretRedactor.redact(rawDiff)
        val charCapped = if (redactedDiff.length > TaskTimelineReducer.MAX_DIFF_CHARS) {
            redactedDiff.substring(0, TaskTimelineReducer.MAX_DIFF_CHARS)
        } else {
            redactedDiff
        }
        val lines = if (charCapped.isEmpty()) emptyList() else charCapped.lines()
        val truncated = redactedDiff.length > TaskTimelineReducer.MAX_DIFF_CHARS ||
            lines.size > TaskTimelineReducer.MAX_DIFF_LINES
        val expired = isExpired(approval.expiresAt, nowEpochMillis)
        val pending = approval.status.equals("PENDING", ignoreCase = true)

        return ApprovalPresentation(
            approval = approval,
            deviceId = deviceId,
            riskLevel = riskLevel,
            riskReason = riskReason,
            scopeFingerprint = computeFingerprint(approval, deviceId),
            redactedCommand = approval.commandText?.takeIf { it.isNotBlank() }?.let(SecretRedactor::redact),
            boundedDiffLines = lines.take(TaskTimelineReducer.MAX_DIFF_LINES),
            diffTruncated = truncated,
            expired = expired,
            pending = pending,
        )
    }

    fun validateDecision(
        current: ToolApprovalResponse,
        deviceId: String,
        reviewedFingerprint: String,
        action: String,
        alreadyDecidedIds: Set<String>,
        nowEpochMillis: Long,
    ): Result<String> {
        val normalizedAction = action.trim().uppercase()
        if (normalizedAction != "APPROVE" && normalizedAction != "REJECT") {
            return Result.failure(
                MobileSecurityException(
                    "INVALID_APPROVAL_ACTION",
                    "Ação de aprovação inválida. Use apenas APPROVE ou REJECT.",
                ),
            )
        }
        if (current.id in alreadyDecidedIds || !current.status.equals("PENDING", ignoreCase = true)) {
            return Result.failure(
                MobileSecurityException(
                    "APPROVAL_REPLAY_DENIED",
                    "Esta aprovação já foi decidida e não pode ser reutilizada.",
                ),
            )
        }
        if (isExpired(current.expiresAt, nowEpochMillis)) {
            return Result.failure(
                MobileSecurityException(
                    "APPROVAL_EXPIRED",
                    "Esta solicitação de aprovação expirou; solicite nova confirmação ao runner.",
                ),
            )
        }
        val currentFingerprint = computeFingerprint(current, deviceId)
        if (!constantTimeEquals(currentFingerprint, reviewedFingerprint.trim())) {
            return Result.failure(
                MobileSecurityException(
                    "APPROVAL_HASH_MISMATCH",
                    "O escopo, comando ou diff foi alterado após sua revisão; consentimento invalidado.",
                ),
            )
        }
        return Result.success(normalizedAction)
    }

    fun isExpired(expiresAtIso: String, nowEpochMillis: Long): Boolean {
        val expiresMs = parseIsoUtcMillis(expiresAtIso) ?: return true
        return nowEpochMillis >= expiresMs
    }

    internal fun parseIsoUtcMillis(iso: String): Long? {
        val match = ISO_UTC_REGEX.matchEntire(iso.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null
        val fracRaw = match.groupValues[7]
        val millis = if (fracRaw.isEmpty()) {
            0L
        } else {
            fracRaw.padEnd(3, '0').substring(0, 3).toLongOrNull() ?: return null
        }

        if (month !in 1..12 || day !in 1..31 || hour !in 0..23 || minute !in 0..59 || second !in 0..59) {
            return null
        }
        val days = daysFromCivil(year, month, day)
        return (((days * 24L + hour) * 60L + minute) * 60L + second) * 1000L + millis
    }

    private fun daysFromCivil(yearInput: Int, month: Int, day: Int): Long {
        val y = yearInput - if (month <= 2) 1 else 0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val doy = (153 * (month + if (month > 2) -3 else 9) + 2) / 5 + day - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        val max = maxOf(a.length, b.length)
        var diff = a.length xor b.length
        for (i in 0 until max) {
            val ca = if (i < a.length) a[i].code else 0
            val cb = if (i < b.length) b[i].code else 0
            diff = diff or (ca xor cb)
        }
        return diff == 0
    }

    private val ISO_UTC_REGEX =
        Regex("""^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(?:Z|\+00:00)$""")
}
