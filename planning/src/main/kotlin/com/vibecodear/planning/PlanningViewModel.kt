package com.vibecodear.planning

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vibecodear.agent.AgentPackage
import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.blueprint.Decision
import com.vibecodear.blueprint.Progress
import com.vibecodear.blueprint.Requirement
import com.vibecodear.blueprint.RequirementCategory
import com.vibecodear.blueprint.SecurityControl
import com.vibecodear.blueprint.SecurityStatus
import com.vibecodear.blueprint.Severity
import com.vibecodear.blueprint.Task
import com.vibecodear.blueprint.TaskPlanner
import com.vibecodear.blueprint.newId
import com.vibecodear.blueprint.reviewed
import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlanState(val project: Project?, val blueprint: Blueprint?, val progress: Progress?)

/** Requirements, tasks, decisions and the security checklist of one project. */
@HiltViewModel
class PlanningViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: BlueprintRepository,
    projects: ProjectRepository,
) : ViewModel() {
    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    val message = MutableStateFlow<String?>(null)

    val state: StateFlow<PlanState?> = combine(
        projects.observeProject(projectId), repo.observe(projectId), repo.observeReport(projectId),
    ) { p, bp, r -> PlanState(p, bp, bp?.let { Progress(it, r?.report) }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun edit(log: String? = null, transform: (Blueprint) -> Blueprint) {
        viewModelScope.launch {
            try {
                repo.update(projectId, transform)
                if (log != null) repo.log(projectId, "PLAN", log)
            } catch (e: Exception) {
                message.value = "No se pudo guardar: ${e.message}"
            }
        }
    }

    fun generateTasks() {
        viewModelScope.launch {
            try {
                val before = repo.get(projectId)?.tasks?.size ?: 0
                val after = repo.update(projectId) { TaskPlanner.generate(it) }.tasks.size
                message.value = if (after > before) "${after - before} tareas nuevas" else "Todas las piezas y pantallas ya tienen tarea"
                if (after > before) repo.log(projectId, "PLAN", "Tareas generadas: ${after - before}")
            } catch (e: Exception) {
                message.value = "No se pudieron generar: ${e.message}"
            }
        }
    }

    fun taskPrompt(task: Task): String? {
        val s = state.value ?: return null
        return AgentPackage.taskPrompt(s.project ?: return null, s.blueprint ?: return null, task)
    }

    fun auditPrompt(): String? = state.value?.project?.let(AgentPackage::securityAuditPrompt)

    // ---- Requirements ----

    fun newRequirement(category: RequirementCategory, bp: Blueprint) =
        Requirement(newId("req"), bp.nextCode(category.prefix, bp.requirements.map { it.code }), "", category = category)

    fun saveRequirement(r: Requirement) = edit { bp ->
        val list = bp.requirements
        // A category change gets a code with the new prefix so codes stay meaningful.
        val fixed = if (r.code.startsWith("${r.category.prefix}-")) r
        else r.copy(code = bp.nextCode(r.category.prefix, list.filterNot { it.id == r.id }.map { it.code }))
        val i = list.indexOfFirst { it.id == r.id }
        bp.copy(requirements = if (i < 0) list + fixed else list.toMutableList().apply { set(i, fixed) })
    }

    fun deleteRequirement(id: String) = edit { bp -> bp.copy(requirements = bp.requirements.filterNot { it.id == id }) }

    // ---- Tasks ----

    fun newTask(bp: Blueprint) = Task(newId("task"), bp.nextCode("T", bp.tasks.map { it.code }), "")

    fun saveTask(t: Task) = edit { bp ->
        val i = bp.tasks.indexOfFirst { it.id == t.id }
        bp.copy(tasks = if (i < 0) bp.tasks + t else bp.tasks.toMutableList().apply { set(i, t) })
    }

    fun setApproved(t: Task, approved: Boolean) =
        edit(if (approved) "Tarea ${t.code} aprobada por ti" else "Aprobación de ${t.code} retirada") { bp ->
            bp.copy(tasks = bp.tasks.map { if (it.id == t.id) it.copy(approved = approved) else it })
        }

    fun deleteTask(id: String) = edit { bp -> bp.copy(tasks = bp.tasks.filterNot { it.id == id }) }

    // ---- Decisions ----

    fun newDecision(bp: Blueprint) = Decision(newId("adr"), bp.nextCode("ADR", bp.decisions.map { it.code }), "")

    fun saveDecision(d: Decision) = edit { bp ->
        val i = bp.decisions.indexOfFirst { it.id == d.id }
        bp.copy(decisions = if (i < 0) bp.decisions + d else bp.decisions.toMutableList().apply { set(i, d) })
    }

    fun deleteDecision(id: String) = edit { bp -> bp.copy(decisions = bp.decisions.filterNot { it.id == id }) }

    // ---- Security ----

    /** Returns an error to show, or null when saved. */
    fun review(control: SecurityControl, status: SecurityStatus, evidence: String): String? {
        val updated = try {
            control.reviewed(status, evidence)
        } catch (e: IllegalArgumentException) {
            return e.message
        }
        if (updated != control) {
            edit("Seguridad ${control.id}: ${control.status.label} → ${status.label}") { bp ->
                bp.copy(security = bp.security.map { if (it.id == control.id) it.copy(status = updated.status, evidence = updated.evidence) else it })
            }
        }
        return null
    }

    fun addControl(title: String, requirement: String, severity: Severity) = edit("Control de seguridad propio añadido: $title") { bp ->
        val id = bp.nextCode("CUS", bp.security.map { it.id })
        bp.copy(security = bp.security + SecurityControl(
            id, "Propio", title.trim().take(120), requirement.trim().take(1_000),
            rationale = "Añadido por el dueño del proyecto.", verification = "Revisión del dueño con evidencia.",
            severity = severity, status = SecurityStatus.PENDING, custom = true,
        ))
    }

    fun deleteControl(id: String) = edit("Control propio $id eliminado") { bp -> bp.copy(security = bp.security.filterNot { it.id == id && it.custom }) }
}
