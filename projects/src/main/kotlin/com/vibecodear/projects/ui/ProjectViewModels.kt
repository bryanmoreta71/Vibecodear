package com.vibecodear.projects.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vibecodear.projects.domain.DraftError
import com.vibecodear.projects.domain.InvalidDraftException
import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectDraft
import com.vibecodear.projects.domain.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Navigation argument name shared with the app's routes (type-safe routes store args by property name). */
const val PROJECT_ID_ARG = "projectId"

data class ProjectListState(val loading: Boolean = true, val projects: List<Project> = emptyList(), val showArchived: Boolean = false)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class ProjectListViewModel @Inject constructor(repository: ProjectRepository) : ViewModel() {
    private val showArchived = MutableStateFlow(false)

    val state: StateFlow<ProjectListState> = showArchived
        .flatMapLatest { archived -> repository.observeProjects(archived).map { ProjectListState(false, it, archived) } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProjectListState())

    fun setShowArchived(value: Boolean) = showArchived.update { value }
}

data class ProjectEditorState(
    val loading: Boolean = false,
    val isNew: Boolean = true,
    val draft: ProjectDraft = ProjectDraft(),
    val technologiesText: String = "",
    val errors: List<DraftError> = emptyList(),
    val saving: Boolean = false,
    val savedProjectId: String? = null,
    val failure: String? = null,
)

@HiltViewModel
class ProjectEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ProjectRepository,
) : ViewModel() {
    private val projectId: String? = savedStateHandle[PROJECT_ID_ARG]
    private val _state = MutableStateFlow(ProjectEditorState(loading = projectId != null, isNew = projectId == null))
    val state: StateFlow<ProjectEditorState> = _state.asStateFlow()

    init {
        if (projectId != null) viewModelScope.launch {
            val p = repository.getProject(projectId)
            _state.update {
                if (p == null) it.copy(loading = false, failure = "El proyecto ya no existe")
                else it.copy(loading = false, draft = ProjectDraft.from(p), technologiesText = p.technologies.joinToString(", "))
            }
        }
    }

    fun edit(transform: (ProjectDraft) -> ProjectDraft) = _state.update { it.copy(draft = transform(it.draft), errors = emptyList()) }

    fun setTechnologiesText(text: String) = _state.update {
        it.copy(technologiesText = text, draft = it.draft.copy(technologies = ProjectDraft.parseTechnologies(text)), errors = emptyList())
    }

    fun save() {
        val current = _state.value
        if (current.saving) return
        val errors = current.draft.validate()
        if (errors.isNotEmpty()) {
            _state.update { it.copy(errors = errors) }
            return
        }
        _state.update { it.copy(saving = true, failure = null) }
        viewModelScope.launch {
            try {
                val id = projectId?.also { repository.update(it, current.draft) } ?: repository.create(current.draft)
                _state.update { it.copy(saving = false, savedProjectId = id) }
            } catch (e: InvalidDraftException) {
                _state.update { it.copy(saving = false, errors = e.errors) }
            } catch (e: Exception) {
                _state.update { it.copy(saving = false, failure = "No se pudo guardar: ${e.message}") }
            }
        }
    }
}

sealed interface DetailEvent {
    data class Duplicated(val newId: String) : DetailEvent
    data object Deleted : DetailEvent
    data class Error(val message: String) : DetailEvent
}

data class ProjectDetailState(val loading: Boolean = true, val project: Project? = null)

@HiltViewModel
class ProjectDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: ProjectRepository,
) : ViewModel() {
    private val projectId: String = checkNotNull(savedStateHandle[PROJECT_ID_ARG])
    private val events = Channel<DetailEvent>(Channel.BUFFERED)
    val eventFlow = events.receiveAsFlow()

    val state: StateFlow<ProjectDetailState> = repository.observeProject(projectId)
        .map { ProjectDetailState(false, it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ProjectDetailState())

    fun setArchived(archived: Boolean) = run { repository.setArchived(projectId, archived) }
    fun duplicate() = run { events.send(DetailEvent.Duplicated(repository.duplicate(projectId))) }
    fun delete() = run {
        repository.delete(projectId)
        events.send(DetailEvent.Deleted)
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { events.send(DetailEvent.Error(e.message ?: "Error inesperado")) }
        }
    }
}

/** Summary used by the dashboard. */
data class ProjectStats(val active: Int, val archived: Int, val byStatus: Map<com.vibecodear.projects.domain.ProjectStatus, Int>, val recent: List<Project>)

data class DashboardState(val loading: Boolean = true, val stats: ProjectStats? = null)

@HiltViewModel
class DashboardViewModel @Inject constructor(repository: ProjectRepository) : ViewModel() {
    val state: StateFlow<DashboardState> = combine(repository.observeProjects(false), repository.observeProjects(true)) { active, all ->
        DashboardState(
            loading = false,
            stats = ProjectStats(
                active = active.size,
                archived = all.size - active.size,
                byStatus = active.groupingBy { it.status }.eachCount(),
                recent = active.take(5),
            ),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())
}
