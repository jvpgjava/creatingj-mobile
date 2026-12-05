package io.github.jvpgjava.creatingj.mobile.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import creatingj_mobile.shared.generated.resources.Res
import creatingj_mobile.shared.generated.resources.creatingj_mascot
import io.github.jvpgjava.creatingj.mobile.SecureStorage
import io.github.jvpgjava.creatingj.mobile.domain.AppTab
import io.github.jvpgjava.creatingj.mobile.domain.UiScreenState
import io.github.jvpgjava.creatingj.mobile.platformName
import org.jetbrains.compose.resources.painterResource

const val CREATINGJ_TAGLINE = "Não existe limite para sua imaginação."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatingJApp(
    secureStorage: SecureStorage,
    onOpenExternalUrl: (String) -> Unit,
    pendingDeepLinkUri: String? = null,
) {
    var darkTheme by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(AppTab.CHAT) }
    var screenState by remember { mutableStateOf(UiScreenState.READY) }

    CreatingJTheme(darkTheme = darkTheme) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Image(
                                painter = painterResource(Res.drawable.creatingj_mascot),
                                contentDescription = "Mascote CreatingJ",
                                modifier = Modifier.size(30.dp),
                            )
                            Column {
                                Text(
                                    text = "CreatingJ",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = CREATINGJ_TAGLINE,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = { darkTheme = !darkTheme }) {
                            Icon(
                                imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = "Alternar tema",
                            )
                        }
                    },
                )
            },
            bottomBar = {
                NavigationBar {
                    AppTab.entries.forEach { tab ->
                        val icon = when (tab) {
                            AppTab.CHAT -> Icons.Rounded.ChatBubbleOutline
                            AppTab.PROJECTS -> Icons.Rounded.FolderOpen
                            AppTab.DEVICES -> Icons.Rounded.Computer
                            AppTab.TASKS -> Icons.Rounded.PlayArrow
                            AppTab.ACCOUNT -> Icons.Rounded.PersonOutline
                        }
                        NavigationBarItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            icon = { Icon(icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                color = MaterialTheme.colorScheme.background,
            ) {
                FoundationPlaceholderScreen(
                    tab = activeTab,
                    state = screenState,
                    hasDeepLink = !pendingDeepLinkUri.isNullOrBlank(),
                    hasVault = secureStorage.get("session_probe") != null,
                    onRefreshState = {
                        screenState = UiScreenState.READY
                        onOpenExternalUrl
                    },
                )
            }
        }
    }
}

@Composable
private fun FoundationPlaceholderScreen(
    tab: AppTab,
    state: UiScreenState,
    hasDeepLink: Boolean,
    hasVault: Boolean,
    onRefreshState: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(Res.drawable.creatingj_mascot),
            contentDescription = "Mascote oficial CreatingJ",
            modifier = Modifier.size(116.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "CreatingJ Mobile — ${tab.label}",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = CREATINGJ_TAGLINE,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "Fundação KMP (F0) — ${platformName()}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "Estado: ${state.name} · Cofre seguro pronto (${if (hasVault) "ativo" else "vazio"}) · DeepLink: ${if (hasDeepLink) "recebido" else "aguardando"}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "Próximas fases: F1 (PKCE + KeyStore/Keychain), F2 (Chat SSE), F3 (Dispositivos/Pairing), F4 (Tarefas Remotas) e F5 (Aprovações Seguras).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
        if (state == UiScreenState.OFFLINE) {
            onRefreshState()
        }
    }
}
