package com.vibecodear.github

import android.content.ContentResolver
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vibecodear.agent.AgentFile
import com.vibecodear.agent.AgentPackage
import com.vibecodear.agent.EnvVar
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.credentials.CredentialRepository
import com.vibecodear.projects.domain.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class GitHubState(
    val loading: Boolean = true,
    val login: String? = null,
    val connecting: Boolean = false,
    val repos: List<GitHubRepo> = emptyList(),
    val query: String = "",
    val selected: String? = null,
    val projectName: String = "",
    val files: List<AgentFile> = emptyList(),
    val pushing: Boolean = false,
    val result: PushResult? = null,
    val error: String? = null,
    val notice: String? = null,
) {
    val visibleRepos get() = if (query.isBlank()) repos else repos.filter { it.fullName.contains(query.trim(), ignoreCase = true) }
}

@HiltViewModel
class GitHubViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val projects: ProjectRepository,
    private val github: GitHubSync,
    private val blueprints: BlueprintRepository,
    private val credentials: CredentialRepository,
) : ViewModel() {
    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    private val _state = MutableStateFlow(GitHubState(selected = github.linkedRepo(projectId)))
    val state: StateFlow<GitHubState> = _state.asStateFlow()

    init { load() }

    fun load() = launchCatching {
        val project = projects.getProject(projectId) ?: throw GitHubException("El proyecto ya no existe")
        val files = AgentPackage.build(project, blueprints.get(projectId), credentials.names(projectId).map { EnvVar(it.name, it.provider, it.environment.label) })
        _state.update { it.copy(loading = true, projectName = project.name, files = files, error = null) }
        if (!github.isConnected()) {
            _state.update { it.copy(loading = false, login = null) }
            return@launchCatching
        }
        val login = github.login()
        val repos = github.repos()
        _state.update { it.copy(loading = false, login = login, repos = repos) }
    }

    fun connect(token: String) = launchCatching {
        _state.update { it.copy(connecting = true, error = null) }
        github.connect(token)
        _state.update { it.copy(connecting = false) }
        load()
    }

    fun disconnect() = launchCatching {
        github.disconnect()
        _state.update { it.copy(login = null, repos = emptyList(), result = null) }
    }

    fun setQuery(q: String) = _state.update { it.copy(query = q) }

    fun select(repo: String) = _state.update { it.copy(selected = repo, result = null, error = null) }

    fun push() {
        val s = _state.value
        val repo = s.selected ?: return
        if (s.pushing) return
        launchCatching {
            _state.update { it.copy(pushing = true, result = null, error = null) }
            // Built from the latest saved project and blueprint, not the preview taken when the screen opened.
            val result = github.push(projectId, repo)
            _state.update { it.copy(pushing = false, result = result) }
        }
    }

    /** Saves the package as a .zip at [uri] (picked with the system file dialog). */
    fun exportZip(resolver: ContentResolver, uri: Uri) = launchCatching {
        val files = _state.value.files
        withContext(Dispatchers.IO) {
            resolver.openOutputStream(uri)?.use { AgentPackage.zip(files, it) } ?: throw GitHubException("No se pudo escribir el archivo")
        }
        _state.update { it.copy(error = null, notice = "Paquete guardado (${files.size} archivos)") }
    }

    private fun launchCatching(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                val msg = when (e) {
                    is GitHubException, is IllegalArgumentException -> e.message
                    is java.io.IOException -> "Sin conexión con GitHub. Revisa tu internet."
                    else -> "Error inesperado: ${e.message}"
                }
                _state.update { it.copy(loading = false, connecting = false, pushing = false, error = msg) }
            }
        }
    }
}

@HiltViewModel
class GitHubAccountViewModel @Inject constructor(private val github: GitHubSync) : ViewModel() {
    val login = MutableStateFlow<String?>(null)
    val connected = MutableStateFlow(false)

    init {
        viewModelScope.launch {
            connected.value = github.isConnected()
            if (connected.value) login.value = runCatching { github.login() }.getOrNull()
        }
    }

    fun disconnect() {
        viewModelScope.launch {
            github.disconnect()
            connected.value = false
            login.value = null
        }
    }
}
