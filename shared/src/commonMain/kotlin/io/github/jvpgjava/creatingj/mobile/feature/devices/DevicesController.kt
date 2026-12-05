package io.github.jvpgjava.creatingj.mobile.feature.devices

import io.github.jvpgjava.creatingj.mobile.data.CreatePairingChallengeRequest
import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiException
import io.github.jvpgjava.creatingj.mobile.data.DeviceSummaryResponse
import io.github.jvpgjava.creatingj.mobile.data.OfflineMetadataCache
import io.github.jvpgjava.creatingj.mobile.data.PairingChallengeResponse
import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class DevicesUiState(
    val devices: List<DeviceSummaryResponse> = emptyList(),
    val selectedDeviceId: String? = null,
    val activeChallenge: PairingChallengeResponse? = null,
    val loading: Boolean = false,
    val offlineFallback: Boolean = false,
    val statusText: String? = null,
    val errorText: String? = null,
)

class DevicesController(
    private val authManager: MobileAuthManager,
    private val offlineCache: OfflineMetadataCache? = null,
) {
    private val _state = MutableStateFlow(DevicesUiState())
    val state: StateFlow<DevicesUiState> = _state.asStateFlow()

    suspend fun loadDevices() {
        _state.update { it.copy(loading = true, errorText = null) }
        try {
            val res = authManager.withValidToken { token ->
                authManager.currentApiClient().listDevices(token)
            }
            offlineCache?.saveDevices(res.items)
            _state.update { st ->
                val validSelected = st.selectedDeviceId?.takeIf { id ->
                    res.items.any { it.id == id && !it.status.equals("REVOKED", ignoreCase = true) }
                }
                st.copy(
                    devices = res.items,
                    selectedDeviceId = validSelected,
                    loading = false,
                    offlineFallback = false,
                    statusText = "${res.items.size} dispositivo(s) vinculado(s).",
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            val cached = offlineCache?.load()?.devices.orEmpty()
            if (cached.isNotEmpty() && ex !is CreatingJApiException) {
                val restored = cached.map {
                    DeviceSummaryResponse(
                        id = it.id,
                        name = it.name,
                        platform = it.platform,
                        status = it.status,
                        online = false,
                        createdAt = "",
                    )
                }
                _state.update {
                    it.copy(
                        devices = restored,
                        loading = false,
                        offlineFallback = true,
                        statusText = "Offline: exibindo metadados locais de ${restored.size} dispositivo(s).",
                        errorText = null,
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        loading = false,
                        errorText = SecretRedactor.redact(ex.message ?: "Falha ao listar dispositivos."),
                    )
                }
            }
        }
    }

    fun selectTargetDevice(deviceId: String): Boolean {
        val target = _state.value.devices.firstOrNull { it.id == deviceId } ?: return false
        if (target.status.equals("REVOKED", ignoreCase = true)) {
            _state.update {
                it.copy(errorText = "Dispositivo revogado não pode receber novas tarefas.")
            }
            return false
        }
        _state.update {
            it.copy(
                selectedDeviceId = target.id,
                errorText = null,
                statusText = if (target.online) {
                    "Destino selecionado: ${target.name} (online)."
                } else {
                    "Destino selecionado: ${target.name} (offline — tarefas ficarão pendentes até o PC conectar)."
                },
            )
        }
        return true
    }

    suspend fun createPairingChallenge(deviceName: String, platform: String) {
        val cleanName = deviceName.trim()
        if (cleanName.isEmpty()) {
            _state.update { it.copy(errorText = "Informe o nome do computador para parear.") }
            return
        }
        _state.update { it.copy(loading = true, errorText = null) }
        try {
            val challenge = authManager.withValidToken { token ->
                authManager.currentApiClient().createPairingChallenge(
                    token,
                    CreatePairingChallengeRequest(
                        deviceName = cleanName,
                        platform = platform.trim().lowercase(),
                    ),
                )
            }
            _state.update {
                it.copy(
                    activeChallenge = challenge,
                    loading = false,
                    statusText = "Código de pareamento gerado. Confirme localmente no computador.",
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Falha ao gerar código de pareamento."),
                )
            }
        }
    }

    fun dismissPairingCode() {
        _state.update { it.copy(activeChallenge = null) }
    }

    suspend fun revokeDevice(deviceId: String) {
        _state.update { it.copy(loading = true, errorText = null) }
        try {
            val revoked = authManager.withValidToken { token ->
                authManager.currentApiClient().revokeDevice(token, deviceId)
            }
            _state.update { st ->
                st.copy(
                    devices = st.devices.map { if (it.id == deviceId) revoked else it },
                    selectedDeviceId = st.selectedDeviceId?.takeUnless { it == deviceId },
                    loading = false,
                    statusText = "Dispositivo '${revoked.name}' revogado com sucesso.",
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Falha ao revogar dispositivo."),
                )
            }
        }
    }

    fun resetOnLogout() {
        _state.value = DevicesUiState()
    }
}
