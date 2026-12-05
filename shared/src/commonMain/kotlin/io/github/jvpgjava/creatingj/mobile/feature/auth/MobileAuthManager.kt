package io.github.jvpgjava.creatingj.mobile.feature.auth

import io.github.jvpgjava.creatingj.mobile.SecureStorage
import io.github.jvpgjava.creatingj.mobile.currentEpochMillis
import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiClient
import io.github.jvpgjava.creatingj.mobile.data.CreatingJApiException
import io.github.jvpgjava.creatingj.mobile.data.CurrentUserResponse
import io.github.jvpgjava.creatingj.mobile.data.PkceTokenRequest
import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.data.TokenPairResponse
import io.github.jvpgjava.creatingj.mobile.data.UsageSummaryResponse
import io.github.jvpgjava.creatingj.mobile.domain.MobileSecurityException
import io.github.jvpgjava.creatingj.mobile.domain.TransportUrlValidator
import io.github.jvpgjava.creatingj.mobile.domain.UiScreenState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class StoredMobileSession(
    val accessToken: String,
    val refreshToken: String,
    val accessTokenExpiresAt: String,
    val refreshTokenExpiresAt: String,
    val userId: String,
    val email: String,
    val roles: List<String> = emptyList(),
) {
    companion object {
        fun fromTokenPair(pair: TokenPairResponse): StoredMobileSession = StoredMobileSession(
            accessToken = pair.accessToken,
            refreshToken = pair.refreshToken,
            accessTokenExpiresAt = pair.accessTokenExpiresAt,
            refreshTokenExpiresAt = pair.refreshTokenExpiresAt,
            userId = pair.userId,
            email = pair.email,
            roles = pair.roles,
        )
    }
}

@Serializable
data class ServerConfig(
    val apiBaseUrl: String = "http://10.0.2.2:8080",
    val webAppUrl: String = "http://10.0.2.2:4200",
)

data class MobileAuthUiState(
    val screenState: UiScreenState = UiScreenState.READY,
    val authenticated: Boolean = false,
    val user: CurrentUserResponse? = null,
    val usage: UsageSummaryResponse? = null,
    val serverConfig: ServerConfig = ServerConfig(),
    val statusMessage: String = "Desconectado. Entre via PKCE para usar o CreatingJ.",
    val errorMessage: String? = null,
    val busy: Boolean = false,
)

class MobileAuthManager(
    private val storage: SecureStorage,
    private val apiFactory: (String) -> CreatingJApiClient = { url -> CreatingJApiClient(url) },
    private val nowProvider: () -> Long = { currentEpochMillis() },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val tokenMutex = Mutex()

    private val _state = MutableStateFlow(
        MobileAuthUiState(serverConfig = loadServerConfig()),
    )
    val state: StateFlow<MobileAuthUiState> = _state.asStateFlow()

    fun currentApiClient(): CreatingJApiClient = apiFactory(_state.value.serverConfig.apiBaseUrl)

    fun updateServerConfig(rawApiUrl: String, rawWebUrl: String): Result<ServerConfig> {
        return runCatching {
            val cleanApi = TransportUrlValidator.validateBaseUrl(rawApiUrl)
            val cleanWeb = TransportUrlValidator.validateBaseUrl(rawWebUrl)
            val updated = ServerConfig(apiBaseUrl = cleanApi, webAppUrl = cleanWeb)
            storage.put(KEY_SERVER_CONFIG, json.encodeToString(updated))
            _state.update {
                it.copy(
                    serverConfig = updated,
                    errorMessage = null,
                    statusMessage = "Servidor atualizado com segurança.",
                )
            }
            updated
        }.onFailure { ex ->
            _state.update {
                it.copy(errorMessage = SecretRedactor.redact(ex.message ?: "URL inválida."))
            }
        }
    }

    fun beginPkceLogin(openBrowser: (String) -> Unit): Result<String> {
        return runCatching {
            val challenge = PkceAuthFlow.generateChallenge(nowProvider())
            val authorizeUrl = PkceAuthFlow.buildAuthorizeUrl(_state.value.serverConfig.webAppUrl, challenge)
            storage.put(KEY_PENDING_PKCE, json.encodeToString(challenge))
            _state.update {
                it.copy(
                    busy = true,
                    errorMessage = null,
                    statusMessage = "Aguardando confirmação no navegador...",
                )
            }
            openBrowser(authorizeUrl)
            authorizeUrl
        }.onFailure { ex ->
            storage.remove(KEY_PENDING_PKCE)
            _state.update {
                it.copy(
                    busy = false,
                    errorMessage = SecretRedactor.redact(ex.message ?: "Falha ao iniciar login PKCE."),
                )
            }
        }
    }

    suspend fun handleDeepLinkCallback(rawUri: String): Result<CurrentUserResponse> {
        val pendingRaw = storage.get(KEY_PENDING_PKCE)
        storage.remove(KEY_PENDING_PKCE)

        if (pendingRaw.isNullOrBlank()) {
            val err = MobileSecurityException("PKCE_NO_PENDING_FLOW", "Nenhuma solicitação de login PKCE pendente.")
            _state.update { it.copy(busy = false, errorMessage = err.message) }
            return Result.failure(err)
        }

        val pending = runCatching { json.decodeFromString<PkcePendingChallenge>(pendingRaw) }.getOrElse {
            val err = MobileSecurityException("PKCE_CORRUPTED_STATE", "Estado PKCE inválido.")
            _state.update { it.copy(busy = false, errorMessage = err.message) }
            return Result.failure(err)
        }

        val code = try {
            PkceAuthFlow.parseAndValidateCallback(rawUri, pending, nowProvider())
        } catch (ex: MobileSecurityException) {
            _state.update { it.copy(busy = false, errorMessage = ex.message) }
            return Result.failure(ex)
        }

        _state.update { it.copy(busy = true, errorMessage = null, statusMessage = "Concluindo autenticação...") }
        val api = currentApiClient()
        return try {
            val tokens = api.exchangePkceToken(
                PkceTokenRequest(
                    code = code,
                    clientId = PkceAuthFlow.CLIENT_ID,
                    redirectUri = PkceAuthFlow.REDIRECT_URI,
                    codeVerifier = pending.codeVerifier,
                ),
            )
            val session = StoredMobileSession.fromTokenPair(tokens)
            val user = api.me(session.accessToken)
            ensureUserActive(user)

            tokenMutex.withLock { saveSession(session) }
            val usage = runCatching { api.usageSummary(session.accessToken) }.getOrNull()
            _state.update {
                it.copy(
                    screenState = UiScreenState.READY,
                    authenticated = true,
                    user = user,
                    usage = usage,
                    busy = false,
                    errorMessage = null,
                    statusMessage = "Conectado como ${user.displayName}.",
                )
            }
            Result.success(user)
        } catch (ex: Exception) {
            clearStoredSession()
            val msg = SecretRedactor.redact(ex.message ?: "Falha ao concluir login.")
            _state.update {
                it.copy(
                    screenState = UiScreenState.ERROR,
                    authenticated = false,
                    user = null,
                    usage = null,
                    busy = false,
                    errorMessage = msg,
                    statusMessage = "Falha na autenticação.",
                )
            }
            Result.failure(ex)
        }
    }

    suspend fun restoreSession(): CurrentUserResponse? {
        val stored = tokenMutex.withLock { loadSession() } ?: run {
            _state.update { it.copy(authenticated = false, user = null, busy = false) }
            return null
        }

        _state.update { it.copy(busy = true, screenState = UiScreenState.LOADING, errorMessage = null) }
        val api = currentApiClient()
        return try {
            val user = withValidToken { token -> api.me(token) }
            ensureUserActive(user)
            val usage = runCatching { withValidToken { token -> api.usageSummary(token) } }.getOrNull()
            _state.update {
                it.copy(
                    screenState = UiScreenState.READY,
                    authenticated = true,
                    user = user,
                    usage = usage,
                    busy = false,
                    errorMessage = null,
                    statusMessage = "Sessão restaurada (${user.displayName}).",
                )
            }
            user
        } catch (ex: CreatingJApiException) {
            if (ex.status == 401 || ex.status == 403) {
                clearStoredSession()
                _state.update {
                    it.copy(
                        screenState = UiScreenState.EXPIRED_SESSION,
                        authenticated = false,
                        user = null,
                        usage = null,
                        busy = false,
                        errorMessage = ex.message,
                        statusMessage = "Sessão expirada ou bloqueada.",
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        screenState = UiScreenState.OFFLINE,
                        authenticated = true,
                        busy = false,
                        errorMessage = ex.message,
                        statusMessage = "Modo offline (sessão preservada para reconexão).",
                    )
                }
            }
            null
        } catch (ex: MobileSecurityException) {
            clearStoredSession()
            _state.update {
                it.copy(
                    screenState = UiScreenState.EXPIRED_SESSION,
                    authenticated = false,
                    user = null,
                    usage = null,
                    busy = false,
                    errorMessage = ex.message,
                    statusMessage = "Conta bloqueada ou suspensa.",
                )
            }
            null
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    screenState = UiScreenState.OFFLINE,
                    authenticated = stored.accessToken.isNotBlank(),
                    busy = false,
                    errorMessage = SecretRedactor.redact(ex.message ?: "Sem conexão com o servidor."),
                    statusMessage = "Servidor inacessível (offline).",
                )
            }
            null
        }
    }

    suspend fun <T> withValidToken(block: suspend (String) -> T): T {
        val current = tokenMutex.withLock { loadSession() }
            ?: throw CreatingJApiException(401, "NOT_AUTHENTICATED", "Faça login na CreatingJ para continuar.")

        return try {
            block(current.accessToken)
        } catch (ex: CreatingJApiException) {
            if (ex.status != 401) throw ex
            val refreshed = tokenMutex.withLock {
                val latest = loadSession() ?: throw ex
                if (latest.accessToken != current.accessToken) {
                    latest
                } else {
                    try {
                        val rotated = currentApiClient().refreshToken(latest.refreshToken)
                        val updated = StoredMobileSession.fromTokenPair(rotated)
                        saveSession(updated)
                        updated
                    } catch (refreshEx: Exception) {
                        clearStoredSession()
                        _state.update {
                            it.copy(
                                screenState = UiScreenState.EXPIRED_SESSION,
                                authenticated = false,
                                user = null,
                                usage = null,
                                errorMessage = "Sessão expirada. Faça login novamente.",
                            )
                        }
                        throw refreshEx
                    }
                }
            }
            block(refreshed.accessToken)
        }
    }

    suspend fun logout() {
        val stored = tokenMutex.withLock { loadSession() }
        if (stored != null) {
            runCatching { currentApiClient().logout(stored.accessToken) }
        }
        clearStoredSession()
        storage.remove(KEY_PENDING_PKCE)
        _state.update {
            it.copy(
                screenState = UiScreenState.READY,
                authenticated = false,
                user = null,
                usage = null,
                busy = false,
                errorMessage = null,
                statusMessage = "Sessão encerrada e tokens removidos do cofre seguro.",
            )
        }
    }

    private fun ensureUserActive(user: CurrentUserResponse) {
        if (!user.status.equals("ACTIVE", ignoreCase = true)) {
            throw MobileSecurityException(
                "ACCOUNT_BLOCKED",
                "Conta ${user.status.lowercase()}. Contate o administrador da plataforma CreatingJ.",
            )
        }
    }

    private fun loadServerConfig(): ServerConfig {
        val raw = storage.get(KEY_SERVER_CONFIG) ?: return ServerConfig()
        return runCatching { json.decodeFromString<ServerConfig>(raw) }.getOrDefault(ServerConfig())
    }

    private fun loadSession(): StoredMobileSession? {
        val raw = storage.get(KEY_SESSION) ?: return null
        return runCatching { json.decodeFromString<StoredMobileSession>(raw) }.getOrNull()
    }

    private fun saveSession(session: StoredMobileSession) {
        storage.put(KEY_SESSION, json.encodeToString(session))
    }

    private fun clearStoredSession() {
        storage.remove(KEY_SESSION)
    }

    companion object {
        private const val KEY_SESSION = "creatingj_oauth_session"
        private const val KEY_PENDING_PKCE = "creatingj_pending_pkce"
        private const val KEY_SERVER_CONFIG = "creatingj_server_config"
    }
}
