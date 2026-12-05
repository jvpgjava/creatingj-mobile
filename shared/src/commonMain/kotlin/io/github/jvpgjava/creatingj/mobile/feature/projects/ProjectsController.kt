package io.github.jvpgjava.creatingj.mobile.feature.projects

import io.github.jvpgjava.creatingj.mobile.data.ProjectResponse
import io.github.jvpgjava.creatingj.mobile.data.SecretRedactor
import io.github.jvpgjava.creatingj.mobile.feature.auth.MobileAuthManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class ProjectsUiState(
    val projects: List<ProjectResponse> = emptyList(),
    val selectedProjectId: String? = null,
    val loading: Boolean = false,
    val errorText: String? = null,
)

class ProjectsController(
    private val authManager: MobileAuthManager,
) {
    private val _state = MutableStateFlow(ProjectsUiState())
    val state: StateFlow<ProjectsUiState> = _state.asStateFlow()

    suspend fun loadProjects() {
        _state.update { it.copy(loading = true, errorText = null) }
        try {
            val page = authManager.withValidToken { token ->
                authManager.currentApiClient().listProjects(token)
            }
            _state.update { st ->
                val keptSelection = st.selectedProjectId?.takeIf { id -> page.items.any { it.id == id } }
                st.copy(
                    projects = page.items,
                    selectedProjectId = keptSelection,
                    loading = false,
                    errorText = null,
                )
            }
        } catch (ex: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    errorText = SecretRedactor.redact(ex.message ?: "Falha ao listar projetos."),
                )
            }
        }
    }

    fun selectProject(projectId: String) {
        if (_state.value.projects.any { it.id == projectId }) {
            _state.update { it.copy(selectedProjectId = projectId, errorText = null) }
        }
    }

    fun resetOnLogout() {
        _state.value = ProjectsUiState()
    }
}
