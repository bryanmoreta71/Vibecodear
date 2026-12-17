package com.vibecodear.architecture

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vibecodear.blueprint.AutoLayout
import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.blueprint.Component
import com.vibecodear.blueprint.ComponentKind
import com.vibecodear.blueprint.Connection
import com.vibecodear.blueprint.DataEntity
import com.vibecodear.blueprint.ElementType
import com.vibecodear.blueprint.Feature
import com.vibecodear.blueprint.Progress
import com.vibecodear.blueprint.Screen
import com.vibecodear.blueprint.Starter
import com.vibecodear.blueprint.UiElement
import com.vibecodear.blueprint.newId
import com.vibecodear.projects.domain.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** [blueprint] is null when the project has no plan yet (the wizard creates it). */
data class ArchState(val blueprint: Blueprint?, val progress: Progress?, val defaults: Set<Feature>)

/** Edits the project's blueprint: components, connections, data, screens and their elements. */
@HiltViewModel
class ArchitectureViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: BlueprintRepository,
    projects: ProjectRepository,
) : ViewModel() {
    val projectId: String = checkNotNull(savedStateHandle["projectId"])
    val error = MutableStateFlow<String?>(null)

    /** Screen open in the designer; shared so the flow diagram can open a screen in the Pantallas tab. */
    val selectedScreen = MutableStateFlow<String?>(null)

    val state: StateFlow<ArchState?> = combine(
        repo.observe(projectId), repo.observeReport(projectId), projects.observeProject(projectId),
    ) { bp, report, project ->
        ArchState(bp, bp?.let { Progress(it, report?.report) }, project?.let { Starter.defaults(it.type) }.orEmpty())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun edit(transform: (Blueprint) -> Blueprint) {
        viewModelScope.launch {
            try {
                repo.update(projectId, transform)
            } catch (e: Exception) {
                error.value = "No se pudo guardar: ${e.message}"
            }
        }
    }

    fun create(features: Set<Feature>, onDone: () -> Unit) {
        viewModelScope.launch {
            try {
                repo.create(projectId, features)
                onDone()
            } catch (e: Exception) {
                error.value = "No se pudo crear el plano: ${e.message}"
            }
        }
    }

    // ---- Components ----

    /** Returns the new component's id so the UI can select it. */
    fun addComponent(kind: ComponentKind): String {
        val c = Component(newId("cmp"), kind.label, kind)
        edit { bp -> bp.copy(components = AutoLayout.append(bp.components, c)) }
        return c.id
    }

    fun updateComponent(c: Component) = edit { bp -> bp.copy(components = bp.components.map { if (it.id == c.id) c else it }) }

    fun moveComponent(id: String, x: Float, y: Float) =
        edit { bp -> bp.copy(components = bp.components.map { if (it.id == id) it.copy(x = x, y = y) else it }) }

    // normalized() in the repository drops the connections, screen links and task refs that pointed to it.
    fun deleteComponent(id: String) = edit { bp -> bp.copy(components = bp.components.filterNot { it.id == id }) }

    fun arrange() = edit { bp -> bp.copy(components = AutoLayout.layout(bp.components)) }

    fun connect(from: String, to: String, label: String) =
        edit { bp -> bp.copy(connections = bp.connections + Connection(newId("con"), from, to, label.trim().take(60))) }

    fun disconnect(id: String) = edit { bp -> bp.copy(connections = bp.connections.filterNot { it.id == id }) }

    // ---- Data ----

    fun addEntity(): String {
        val e = DataEntity(newId("ent"), "NuevaEntidad")
        edit { bp -> bp.copy(entities = bp.entities + e) }
        return e.id
    }

    fun updateEntity(e: DataEntity) = edit { bp -> bp.copy(entities = bp.entities.map { if (it.id == e.id) e else it }) }

    fun deleteEntity(id: String) = edit { bp -> bp.copy(entities = bp.entities.filterNot { it.id == id }) }

    // ---- Screens ----

    fun addScreen(): String {
        val s = Screen(newId("scr"), "Nueva pantalla", elements = listOf(UiElement(newId("el"), ElementType.TITLE, "Nueva pantalla")))
        edit { bp -> bp.copy(screens = bp.screens + s) }
        return s.id
    }

    fun updateScreen(id: String, name: String, description: String) =
        edit { bp -> bp.copy(screens = bp.screens.map { if (it.id == id) it.copy(name = name, description = description) else it }) }

    fun deleteScreen(id: String) = edit { bp -> bp.copy(screens = bp.screens.filterNot { it.id == id }) }

    private fun editElements(screenId: String, change: (List<UiElement>) -> List<UiElement>) =
        edit { bp -> bp.copy(screens = bp.screens.map { if (it.id == screenId) it.copy(elements = change(it.elements)) else it }) }

    fun addElement(screenId: String, type: ElementType): String {
        val el = UiElement(newId("el"), type, type.label)
        editElements(screenId) { it + el }
        return el.id
    }

    fun updateElement(screenId: String, el: UiElement) = editElements(screenId) { list -> list.map { if (it.id == el.id) el else it } }

    fun deleteElement(screenId: String, id: String) = editElements(screenId) { list -> list.filterNot { it.id == id } }

    fun moveElement(screenId: String, id: String, delta: Int) = editElements(screenId) { list ->
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) list else list.toMutableList().apply { add(j, removeAt(i)) }
    }
}
