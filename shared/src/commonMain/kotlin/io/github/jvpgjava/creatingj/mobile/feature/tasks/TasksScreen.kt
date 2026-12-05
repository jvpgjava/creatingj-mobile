package io.github.jvpgjava.creatingj.mobile.feature.tasks

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.jvpgjava.creatingj.mobile.data.DeviceSummaryResponse
import io.github.jvpgjava.creatingj.mobile.data.ProjectResponse
import io.github.jvpgjava.creatingj.mobile.data.RemoteTaskSummaryResponse
import io.github.jvpgjava.creatingj.mobile.data.TaskEventResponse
import io.github.jvpgjava.creatingj.mobile.domain.RemoteTaskStatus

@Composable
fun TasksScreen(
    authenticated: Boolean,
    state: RemoteTasksUiState,
    selectedProject: ProjectResponse?,
    selectedDevice: DeviceSummaryResponse?,
    onGoToAccount: () -> Unit,
    onGoToProjects: () -> Unit,
    onGoToDevices: () -> Unit,
    onRefreshTasks: () -> Unit,
    onCreateTask: (title: String, instruction: String) -> Unit,
    onSelectTask: (String) -> Unit,
    onStartStream: (String) -> Unit,
    onStopStream: () -> Unit,
    onCancelTask: () -> Unit,
    onDecideApproval: (taskId: String, approvalId: String, fingerprint: String, action: String) -> Unit,
) {
    if (!authenticated) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "Autentique-se na aba Conta para criar e acompanhar tarefas remotas.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onGoToAccount) {
                Text("Ir para Conta (PKCE)")
            }
        }
        return
    }

    var titleInput by remember { mutableStateOf("") }
    var instructionInput by remember { mutableStateOf("") }
    var awaitingConfirmation by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Tarefas Remotas",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onRefreshTasks, enabled = !state.loading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Atualizar tarefas")
                }
            }
        }

        if (state.lastCreatedOfflineWarning) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Warning,
                            contentDescription = "Aviso dispositivo offline",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Text(
                            text = "Computador destino está offline: a tarefa permanece na fila e pode expirar; ela ainda não foi executada.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        if (!state.statusText.isNullOrBlank()) {
            item {
                Text(
                    text = state.statusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }

        if (!state.errorText.isNullOrBlank()) {
            item {
                Text(
                    text = state.errorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }

        item {
            DestinationConfirmationCard(
                selectedProject = selectedProject,
                selectedDevice = selectedDevice,
                onGoToProjects = onGoToProjects,
                onGoToDevices = onGoToDevices,
            )
        }

        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Nova tarefa no runner",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = {
                            titleInput = it
                            awaitingConfirmation = false
                        },
                        label = { Text("Título curto") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = instructionInput,
                        onValueChange = {
                            instructionInput = it
                            awaitingConfirmation = false
                        },
                        label = { Text("Instrução para o agente") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    val destinationReady = selectedProject != null &&
                        selectedDevice != null &&
                        !selectedDevice.status.equals("REVOKED", ignoreCase = true)
                    val inputsReady = titleInput.isNotBlank() && instructionInput.isNotBlank()

                    if (awaitingConfirmation && destinationReady) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Confirme o destino exato antes do envio:",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Text(
                                    text = "Projeto: ${selectedProject!!.name} · Dispositivo: ${selectedDevice!!.name} (${if (selectedDevice.online) "online" else "offline"})",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            val t = titleInput.trim()
                                            val i = instructionInput.trim()
                                            awaitingConfirmation = false
                                            titleInput = ""
                                            instructionInput = ""
                                            onCreateTask(t, i)
                                        },
                                        enabled = !state.creating,
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Confirmar envio")
                                    }
                                    OutlinedButton(onClick = { awaitingConfirmation = false }) {
                                        Text("Voltar")
                                    }
                                }
                            }
                        }
                    } else {
                        Button(
                            onClick = { awaitingConfirmation = true },
                            enabled = destinationReady && inputsReady && !state.creating,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (state.creating) "Enviando..." else "Revisar destino e enviar")
                        }
                    }
                }
            }
        }

        if (state.tasks.isNotEmpty()) {
            item {
                Text(
                    text = "Execuções recentes (${state.tasks.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.tasks, key = { it.id }) { task ->
                        val isSelected = task.id == state.selectedTaskId
                        TaskSelectorChip(
                            task = task,
                            selected = isSelected,
                            onClick = { onSelectTask(task.id) },
                        )
                    }
                }
            }
        }

        val detail = state.selectedDetail
        if (detail != null) {
            val task = detail.task
            val terminal = TaskTimelineReducer.isTerminal(task.status)

            item {
                TaskDetailHeaderCard(
                    task = task,
                    streaming = state.streaming,
                    loading = state.loading,
                    terminal = terminal,
                    onRefresh = { onSelectTask(task.id) },
                    onStartStream = { onStartStream(task.id) },
                    onStopStream = onStopStream,
                    onCancelTask = onCancelTask,
                )
            }

            if (state.approvals.isNotEmpty()) {
                item {
                    Text(
                        text = "Aprovações de ferramentas (${state.approvals.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(state.approvals, key = { it.approval.id }) { presentation ->
                    ToolApprovalCard(
                        presentation = presentation,
                        busy = state.decidingApprovalId == presentation.approval.id,
                        onApprove = {
                            onDecideApproval(
                                task.id,
                                presentation.approval.id,
                                presentation.scopeFingerprint,
                                "APPROVE",
                            )
                        },
                        onReject = {
                            onDecideApproval(
                                task.id,
                                presentation.approval.id,
                                presentation.scopeFingerprint,
                                "REJECT",
                            )
                        },
                    )
                }
            }

            if (state.artifactDiffs.isNotEmpty()) {
                item {
                    Text(
                        text = "Resumo de diffs e artefatos (${state.artifactDiffs.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(state.artifactDiffs, key = { it.approvalId }) { diff ->
                    ArtifactDiffCard(diff = diff)
                }
            }

            item {
                Text(
                    text = "Timeline de eventos (${state.timelineEvents.size})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            if (state.timelineEvents.isEmpty()) {
                item {
                    Text(
                        text = "Nenhum evento recebido ainda para esta tarefa.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                items(state.timelineEvents, key = { it.eventKey.ifBlank { it.id } }) { event ->
                    TimelineEventRow(event = event)
                }
            }
        }
    }
}

@Composable
private fun DestinationConfirmationCard(
    selectedProject: ProjectResponse?,
    selectedDevice: DeviceSummaryResponse?,
    onGoToProjects: () -> Unit,
    onGoToDevices: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Destino explícito da tarefa",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        text = selectedProject?.name ?: "Nenhum projeto selecionado",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(onClick = onGoToProjects) {
                    Text("Escolher")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Computer, contentDescription = null, modifier = Modifier.size(18.dp))
                    val devLabel = when {
                        selectedDevice == null -> "Nenhum dispositivo selecionado"
                        selectedDevice.online -> "${selectedDevice.name} (online)"
                        else -> "${selectedDevice.name} (offline)"
                    }
                    Text(
                        text = devLabel,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                OutlinedButton(onClick = onGoToDevices) {
                    Text("Escolher")
                }
            }
        }
    }
}

@Composable
private fun TaskSelectorChip(
    task: RemoteTaskSummaryResponse,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = container),
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = statusLabel(task.status),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TaskDetailHeaderCard(
    task: RemoteTaskSummaryResponse,
    streaming: Boolean,
    loading: Boolean,
    terminal: Boolean,
    onRefresh: () -> Unit,
    onStartStream: () -> Unit,
    onStopStream: () -> Unit,
    onCancelTask: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                StatusBadge(task.status)
            }
            Text(
                text = task.instruction,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!task.resultSummary.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = task.resultSummary,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
            if (!task.errorCode.isNullOrBlank()) {
                Text(
                    text = "Código de erro: ${task.errorCode}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onRefresh, enabled = !loading) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Atualizar")
                }
                if (!terminal) {
                    if (streaming) {
                        OutlinedButton(onClick = onStopStream) {
                            Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pausar SSE")
                        }
                    } else {
                        Button(onClick = onStartStream) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Acompanhar")
                        }
                    }
                    OutlinedButton(
                        onClick = onCancelTask,
                        enabled = !loading,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                    ) {
                        Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Cancelar")
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolApprovalCard(
    presentation: ApprovalPresentation,
    busy: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
) {
    val approval = presentation.approval
    val riskColor = when (presentation.riskLevel) {
        ApprovalRiskLevel.HIGH -> MaterialTheme.colorScheme.error
        ApprovalRiskLevel.MEDIUM -> MaterialTheme.colorScheme.primary
        ApprovalRiskLevel.LOW -> MaterialTheme.colorScheme.secondary
    }
    val riskIcon = when (presentation.riskLevel) {
        ApprovalRiskLevel.HIGH -> Icons.Rounded.GppBad
        ApprovalRiskLevel.MEDIUM -> Icons.Rounded.Security
        ApprovalRiskLevel.LOW -> Icons.Rounded.VerifiedUser
    }
    val canDecide = presentation.pending && !presentation.expired && !busy

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (presentation.pending && !presentation.expired) riskColor else MaterialTheme.colorScheme.outline,
        ),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(riskIcon, contentDescription = null, tint = riskColor, modifier = Modifier.size(18.dp))
                    Text(
                        text = "${presentation.riskLevel.label} · ${approval.toolName}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = riskColor,
                    )
                }
                Text(
                    text = if (presentation.expired && presentation.pending) "EXPIRADA" else approval.status,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = presentation.riskReason,
                style = MaterialTheme.typography.bodySmall,
            )

            if (!approval.targetPath.isNullOrBlank()) {
                Text(
                    text = "Arquivo alvo: ${approval.targetPath}",
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                )
            }

            if (!presentation.redactedCommand.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Icon(Icons.Rounded.Terminal, contentDescription = null, modifier = Modifier.size(16.dp))
                        Text(
                            text = presentation.redactedCommand,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            }

            if (presentation.boundedDiffLines.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = presentation.boundedDiffLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }

            Text(
                text = "Escopo único: tarefa ${approval.taskId} · dispositivo ${presentation.deviceId} · expira em ${approval.expiresAt}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Hash do escopo (SHA-256): ${presentation.scopeFingerprint.take(16)}… · Não autoriza terminal inteiro nem acesso permanente.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (presentation.pending && presentation.expired) {
                Text(
                    text = "Esta solicitação expirou e não pode mais ser aprovada.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (presentation.pending) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = onApprove,
                        enabled = canDecide,
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (busy) "Enviando..." else "Aprovar ação")
                    }
                    OutlinedButton(
                        onClick = onReject,
                        enabled = canDecide,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("Recusar")
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtifactDiffCard(diff: BoundedDiffSummary) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    text = diff.targetPath,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "Ferramenta: ${diff.toolName} · Estado: ${diff.status}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (diff.previewLines.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = diff.previewLines.joinToString("\n"),
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
            if (diff.truncated) {
                Text(
                    text = "Diff truncado para proteger memória e banda do dispositivo.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TimelineEventRow(event: TaskEventResponse) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = event.eventType,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = event.createdAt,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                text = event.message,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun StatusBadge(rawStatus: String) {
    val parsed = RemoteTaskStatus.fromApi(rawStatus)
    val icon = when (parsed) {
        RemoteTaskStatus.COMPLETED -> Icons.Rounded.CheckCircle
        RemoteTaskStatus.FAILED, RemoteTaskStatus.CANCELLED -> Icons.Rounded.Warning
        else -> Icons.Rounded.Schedule
    }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Text(
            text = statusLabel(rawStatus),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun statusLabel(rawStatus: String): String = when (RemoteTaskStatus.fromApi(rawStatus)) {
    RemoteTaskStatus.QUEUED -> "Na fila"
    RemoteTaskStatus.RUNNING -> "Em execução"
    RemoteTaskStatus.WAITING_APPROVAL -> "Aguardando aprovação"
    RemoteTaskStatus.COMPLETED -> "Concluída"
    RemoteTaskStatus.FAILED -> "Falhou"
    RemoteTaskStatus.CANCELLED -> "Cancelada"
    RemoteTaskStatus.UNKNOWN -> rawStatus
}
