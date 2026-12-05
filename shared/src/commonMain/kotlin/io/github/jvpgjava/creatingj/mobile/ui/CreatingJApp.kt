package io.github.jvpgjava.creatingj.mobile.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import creatingj_mobile.shared.generated.resources.Res
import creatingj_mobile.shared.generated.resources.creatingj_mascot
import io.github.jvpgjava.creatingj.mobile.SecureStorage
import io.github.jvpgjava.creatingj.mobile.data.OfflineMetadataCache
import io.github.jvpgjava.creatingj.mobile.domain.AppTab
import io.github.jvpgjava.creatingj.mobile.domain.UiScreenState
import io.github.jvpgjava.creatingj.mobile.feature.auth.AccountScreen
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import io.github.jvpgjava.creatingj.mobile.feature.chat.ChatScreen
import io.github.jvpgjava.creatingj.mobile.feature.chat.MobileChatController
import io.github.jvpgjava.creatingj.mobile.feature.devices.DevicesController
import io.github.jvpgjava.creatingj.mobile.feature.devices.DevicesScreen
import io.github.jvpgjava.creatingj.mobile.feature.notifications.PendingApprovalNotifier
import io.github.jvpgjava.creatingj.mobile.feature.notifications.RedactedApprovalNotification
import io.github.jvpgjava.creatingj.mobile.feature.projects.ProjectsController
import io.github.jvpgjava.creatingj.mobile.feature.projects.ProjectsScreen
import io.github.jvpgjava.creatingj.mobile.feature.tasks.RemoteTasksController
import io.github.jvpgjava.creatingj.mobile.feature.tasks.TasksScreen
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource

const val CREATINGJ_TAGLINE = "Não existe limite para sua imaginação."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatingJApp(
    secureStorage: SecureStorage,
    onOpenExternalUrl: (String) -> Unit,
    onCopyText: (String) -> Unit = {},
    pendingDeepLinkUri: String? = null,
) {
    var darkTheme by remember { mutableStateOf(true) }
    var activeTab by remember { mutableStateOf(AppTab.ACCOUNT) }
    val tabBackStack = remember { mutableStateListOf<AppTab>() }
    var latestNotification by remember { mutableStateOf<RedactedApprovalNotification?>(null) }

    val navigateTo: (AppTab) -> Unit = { target ->
        if (target != activeTab) {
            tabBackStack.add(activeTab)
            if (tabBackStack.size > 10) {
                tabBackStack.removeAt(0)
            }
            activeTab = target
        }
    }

    val offlineCache = remember(secureStorage) { OfflineMetadataCache(secureStorage) }
    val approvalNotifier = remember(secureStorage) {
        PendingApprovalNotifier(secureStorage) { notification ->
            latestNotification = notification
        }
    }
    val authManager = remember(secureStorage) { MobileAuthManager(secureStorage) }
    val chatController = remember(authManager, offlineCache) { MobileChatController(authManager, offlineCache) }
    val projectsController = remember(authManager, offlineCache) { ProjectsController(authManager, offlineCache) }
    val devicesController = remember(authManager, offlineCache) { DevicesController(authManager, offlineCache) }
    val tasksController = remember(authManager, secureStorage, offlineCache, approvalNotifier) {
        RemoteTasksController(
            authManager = authManager,
            storage = secureStorage,
            offlineCache = offlineCache,
            notifier = approvalNotifier,
        )
    }

    val authState by authManager.state.collectAsState()
    val chatState by chatController.state.collectAsState()
    val projectsState by projectsController.state.collectAsState()
    val devicesState by devicesController.state.collectAsState()
    val tasksState by tasksController.state.collectAsState()
    val notificationsOptIn by approvalNotifier.optInEnabled.collectAsState()
    val scope = rememberCoroutineScope()

    val isOffline = authState.screenState == UiScreenState.OFFLINE ||
        chatState.offlineFallback ||
        projectsState.offlineFallback ||
        devicesState.offlineFallback ||
        tasksState.offlineFallback

    LaunchedEffect(authManager) {
        val restored = authManager.restoreSession()
        if (restored != null) {
            activeTab = AppTab.CHAT
            tabBackStack.clear()
            chatController.loadConversations()
            projectsController.loadProjects()
            devicesController.loadDevices()
            tasksController.loadTasks()
        }
    }

    LaunchedEffect(pendingDeepLinkUri) {
        if (!pendingDeepLinkUri.isNullOrBlank()) {
            val result = authManager.handleDeepLinkCallback(pendingDeepLinkUri)
            if (result.isSuccess) {
                activeTab = AppTab.CHAT
                tabBackStack.clear()
                chatController.loadConversations()
                projectsController.loadProjects()
                devicesController.loadDevices()
                tasksController.loadTasks()
            } else {
                activeTab = AppTab.ACCOUNT
            }
        }
    }

    CreatingJTheme(darkTheme = darkTheme) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        if (tabBackStack.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    activeTab = tabBackStack.removeAt(tabBackStack.lastIndex)
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Voltar para aba anterior",
                                )
                            }
                        }
                    },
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
                                    text = authState.user?.displayName ?: CREATINGJ_TAGLINE,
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
                                contentDescription = "Alternar tema claro ou escuro",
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
                            onClick = { navigateTo(tab) },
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
                Column(modifier = Modifier.fillMaxSize()) {
                    if (isOffline) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudOff,
                                    contentDescription = "Modo offline",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = "Modo offline — exibindo apenas metadados salvos (zero código sensível em cache).",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    latestNotification?.let { alert ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = alert.title,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                    Text(
                                        text = alert.body,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        latestNotification = null
                                        navigateTo(AppTab.TASKS)
                                    },
                                ) {
                                    Text("Revisar")
                                }
                            }
                        }
                    }

                    when (activeTab) {
                        AppTab.CHAT -> ChatScreen(
                            authenticated = authState.authenticated,
                            state = chatState,
                            onGoToAccount = { navigateTo(AppTab.ACCOUNT) },
                            onRefreshConversations = { scope.launch { chatController.loadConversations() } },
                            onNewConversation = { chatController.startNewConversation() },
                            onSelectConversation = { id -> scope.launch { chatController.selectConversation(id) } },
                            onSendMessage = { text -> chatController.sendMessageAsync(scope, text) },
                            onCancelStream = { scope.launch { chatController.cancelStream() } },
                            onCopyCode = onCopyText,
                        )

                        AppTab.PROJECTS -> ProjectsScreen(
                            authenticated = authState.authenticated,
                            state = projectsState,
                            onGoToAccount = { navigateTo(AppTab.ACCOUNT) },
                            onRefresh = { scope.launch { projectsController.loadProjects() } },
                            onSelectProject = { id -> projectsController.selectProject(id) },
                        )

                        AppTab.DEVICES -> DevicesScreen(
                            authenticated = authState.authenticated,
                            state = devicesState,
                            onGoToAccount = { navigateTo(AppTab.ACCOUNT) },
                            onRefresh = { scope.launch { devicesController.loadDevices() } },
                            onCreatePairing = { name, platform ->
                                scope.launch { devicesController.createPairingChallenge(name, platform) }
                            },
                            onDismissPairing = { devicesController.dismissPairingCode() },
                            onSelectDevice = { id -> devicesController.selectTargetDevice(id) },
                            onRevokeDevice = { id -> scope.launch { devicesController.revokeDevice(id) } },
                        )

                        AppTab.TASKS -> {
                            val selectedProject = projectsState.projects.firstOrNull {
                                it.id == projectsState.selectedProjectId
                            }
                            val selectedDevice = devicesState.devices.firstOrNull {
                                it.id == devicesState.selectedDeviceId
                            }
                            TasksScreen(
                                authenticated = authState.authenticated,
                                state = tasksState,
                                selectedProject = selectedProject,
                                selectedDevice = selectedDevice,
                                onGoToAccount = { navigateTo(AppTab.ACCOUNT) },
                                onGoToProjects = { navigateTo(AppTab.PROJECTS) },
                                onGoToDevices = { navigateTo(AppTab.DEVICES) },
                                onRefreshTasks = { scope.launch { tasksController.loadTasks() } },
                                onCreateTask = { title, instruction ->
                                    scope.launch {
                                        val res = tasksController.createTask(
                                            projectId = selectedProject?.id,
                                            deviceId = selectedDevice?.id,
                                            title = title,
                                            instruction = instruction,
                                        )
                                        res.getOrNull()?.let { created ->
                                            if (created.deviceOnline) {
                                                tasksController.startStreamingAsync(scope, created.task.id)
                                            }
                                        }
                                    }
                                },
                                onSelectTask = { id -> scope.launch { tasksController.selectTask(id) } },
                                onStartStream = { id -> tasksController.startStreamingAsync(scope, id) },
                                onStopStream = { tasksController.stopStreaming() },
                                onCancelTask = { scope.launch { tasksController.cancelSelectedTask() } },
                                onDecideApproval = { taskId, approvalId, fingerprint, action ->
                                    scope.launch {
                                        tasksController.decideApproval(taskId, approvalId, fingerprint, action)
                                    }
                                },
                            )
                        }

                        AppTab.ACCOUNT -> AccountScreen(
                            state = authState,
                            notificationsOptIn = notificationsOptIn,
                            onToggleNotificationsOptIn = { enabled -> approvalNotifier.setOptIn(enabled) },
                            onSaveServerConfig = { api, web -> authManager.updateServerConfig(api, web) },
                            onStartPkceLogin = { authManager.beginPkceLogin(onOpenExternalUrl) },
                            onRestoreSession = {
                                scope.launch {
                                    if (authManager.restoreSession() != null) {
                                        chatController.loadConversations()
                                        projectsController.loadProjects()
                                        devicesController.loadDevices()
                                        tasksController.loadTasks()
                                    }
                                }
                            },
                            onLogout = {
                                scope.launch {
                                    latestNotification = null
                                    tabBackStack.clear()
                                    chatController.resetOnLogout()
                                    projectsController.resetOnLogout()
                                    devicesController.resetOnLogout()
                                    tasksController.resetOnLogout()
                                    authManager.logout()
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
