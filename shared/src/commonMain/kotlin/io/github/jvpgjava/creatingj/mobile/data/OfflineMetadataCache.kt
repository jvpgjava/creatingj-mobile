package io.github.jvpgjava.creatingj.mobile.data

import io.github.jvpgjava.creatingj.mobile.SecureStorage
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class CachedConversationMeta(
    val id: String,
    val title: String,
    val updatedAt: String,
)

@Serializable
data class CachedProjectMeta(
    val id: String,
    val name: String,
    val slug: String,
)

@Serializable
data class CachedDeviceMeta(
    val id: String,
    val name: String,
    val platform: String,
    val status: String,
    val online: Boolean,
)

@Serializable
data class CachedTaskMeta(
    val id: String,
    val projectId: String,
    val deviceId: String,
    val title: String,
    val status: String,
    val updatedAt: String,
)

@Serializable
data class OfflineMetadataSnapshot(
    val conversations: List<CachedConversationMeta> = emptyList(),
    val projects: List<CachedProjectMeta> = emptyList(),
    val devices: List<CachedDeviceMeta> = emptyList(),
    val tasks: List<CachedTaskMeta> = emptyList(),
)

class OfflineMetadataCache(
    private val storage: SecureStorage,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(): OfflineMetadataSnapshot {
        val raw = storage.get(STORAGE_KEY) ?: return OfflineMetadataSnapshot()
        return runCatching { json.decodeFromString<OfflineMetadataSnapshot>(raw) }
            .getOrDefault(OfflineMetadataSnapshot())
    }

    fun saveConversations(items: List<ConversationSummaryResponse>) {
        val current = load()
        val sanitized = items.take(MAX_CONVERSATIONS).map {
            CachedConversationMeta(
                id = it.id,
                title = sanitizeLabel(it.title),
                updatedAt = it.updatedAt,
            )
        }
        persist(current.copy(conversations = sanitized))
    }

    fun saveProjects(items: List<ProjectResponse>) {
        val current = load()
        val sanitized = items.take(MAX_PROJECTS).map {
            CachedProjectMeta(
                id = it.id,
                name = sanitizeLabel(it.name),
                slug = sanitizeLabel(it.slug),
            )
        }
        persist(current.copy(projects = sanitized))
    }

    fun saveDevices(items: List<DeviceSummaryResponse>) {
        val current = load()
        val sanitized = items.take(MAX_DEVICES).map {
            CachedDeviceMeta(
                id = it.id,
                name = sanitizeLabel(it.name),
                platform = it.platform,
                status = it.status,
                online = it.online,
            )
        }
        persist(current.copy(devices = sanitized))
    }

    fun saveTasks(items: List<RemoteTaskSummaryResponse>) {
        val current = load()
        val sanitized = items.take(MAX_TASKS).map {
            CachedTaskMeta(
                id = it.id,
                projectId = it.projectId,
                deviceId = it.deviceId,
                title = sanitizeLabel(it.title),
                status = it.status,
                updatedAt = it.updatedAt,
            )
        }
        persist(current.copy(tasks = sanitized))
    }

    fun clear() {
        storage.remove(STORAGE_KEY)
    }

    private fun persist(snapshot: OfflineMetadataSnapshot) {
        storage.put(STORAGE_KEY, json.encodeToString(snapshot))
    }

    private fun sanitizeLabel(raw: String): String {
        val clean = SecretRedactor.redact(raw.trim().replace("\r", " ").replace("\n", " "))
        return if (clean.length > MAX_LABEL_CHARS) clean.substring(0, MAX_LABEL_CHARS) else clean
    }

    companion object {
        const val STORAGE_KEY = "creatingj.offline.metadata_cache"
        private const val MAX_CONVERSATIONS = 30
        private const val MAX_PROJECTS = 50
        private const val MAX_DEVICES = 30
        private const val MAX_TASKS = 30
        private const val MAX_LABEL_CHARS = 120
    }
}
