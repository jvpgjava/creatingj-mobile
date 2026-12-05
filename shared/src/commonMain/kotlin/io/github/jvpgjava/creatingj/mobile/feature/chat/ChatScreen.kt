package io.github.jvpgjava.creatingj.mobile.feature.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
fun ChatScreen(
    authenticated: Boolean,
    state: MobileChatUiState,
    onGoToAccount: () -> Unit,
    onRefreshConversations: () -> Unit,
    onNewConversation: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onSendMessage: (String) -> Unit,
    onCancelStream: () -> Unit,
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
                text = "Chat IA CreatingJ",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Entre com sua conta CreatingJ na aba Conta para conversar com a IA diretamente do celular (sem precisar de PC ligado).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = onGoToAccount) {
                Text("Entrar via PKCE")
            }
        }
        return
    }

    var promptInput by remember { mutableStateOf("") }
    var menuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(modifier = Modifier.weight(1f)) {
                val activeTitle = state.conversations
                    .firstOrNull { it.id == state.activeConversationId }
                    ?.title ?: "Nova conversa"
                OutlinedButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = activeTitle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Rounded.ExpandMore, contentDescription = "Selecionar conversa")
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    state.conversations.forEach { conv ->
                        DropdownMenuItem(
                            text = { Text(conv.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            onClick = {
                                menuExpanded = false
                                onSelectConversation(conv.id)
                            },
                        )
                    }
                }
            }

            IconButton(onClick = onNewConversation) {
                Icon(Icons.Rounded.Add, contentDescription = "Nova conversa")
            }
            IconButton(onClick = onRefreshConversations) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Sincronizar histórico")
            }
        }

        if (!state.errorText.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    text = state.errorText,
                    modifier = Modifier.padding(10.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.messages.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Comece uma conversa ou continue uma sessão da Web/IDE.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            items(state.messages, key = { it.id }) { msg ->
                ChatMessageCard(msg)
            }
        }

        Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = promptInput,
                    onValueChange = { promptInput = it },
                    modifier = Modifier.weight(1f),
                    enabled = !state.streaming,
                    maxLines = 4,
                    placeholder = { Text("Pergunte à CreatingJ...") },
                )
                if (state.streaming) {
                    FilledIconButton(onClick = onCancelStream) {
                        Icon(Icons.Rounded.Stop, contentDescription = "Parar geração")
                    }
                } else {
                    FilledIconButton(
                        onClick = {
                            val text = promptInput.trim()
                            if (text.isNotEmpty()) {
                                promptInput = ""
                                onSendMessage(text)
                            }
                        },
                        enabled = promptInput.isNotBlank(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Enviar")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatMessageCard(msg: ChatUiMessage) {
    val isUser = msg.role.equals("USER", ignoreCase = true)
    val containerColor = if (isUser) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val clipboard = LocalClipboardManager.current

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val header = buildString {
                append(if (isUser) "Você" else "CreatingJ")
                if (msg.streaming) append(" · gerando...")
                if (msg.cancelled) append(" · interrompida")
                if (msg.totalTokens != null) append(" · ${msg.totalTokens} tokens")
            }
            Text(
                text = header,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
            )

            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val blocks = remember(msg.content) { SafeMarkdownParser.parse(msg.content) }
                    if (blocks.isEmpty() && msg.streaming) {
                        Text("...", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        blocks.forEach { block ->
                            when (block) {
                                is ChatMarkdownBlock.Heading -> Text(
                                    text = block.text,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )

                                is ChatMarkdownBlock.Paragraph -> Text(
                                    text = block.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                )

                                is ChatMarkdownBlock.BulletList -> Text(
                                    text = block.items.joinToString("\n") { "• $it" },
                                    style = MaterialTheme.typography.bodyMedium,
                                )

                                is ChatMarkdownBlock.CodeBlock -> Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Text(
                                                text = block.language.ifBlank { "código" },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                            IconButton(
                                                onClick = { clipboard.setText(AnnotatedString(block.code)) },
                                                modifier = Modifier.size(28.dp),
                                            ) {
                                                Icon(
                                                    Icons.Rounded.ContentCopy,
                                                    contentDescription = "Copiar código",
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        Text(
                                            text = block.code,
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
