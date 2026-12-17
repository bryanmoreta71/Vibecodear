package com.vibecodear.blueprint

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Progress states the coding agent reports for tasks and components. */
@Serializable
enum class WorkStatus(val label: String) {
    TODO("Sin empezar"), IN_PROGRESS("En curso"), DONE("Hecho"), BLOCKED("Bloqueado"), FAILED("Falla");
}

/** What the agent claims about a security control. Never PASSED: only the owner verifies. */
@Serializable
enum class ClaimStatus(val label: String) {
    NOT_IMPLEMENTED("No implementado"), PARTIAL("Parcial"), IMPLEMENTED("Implementado según la IA"), NOT_APPLICABLE("No aplica según la IA")
}

@Serializable
enum class IssueSeverity(val label: String) { LOW("Baja"), MEDIUM("Media"), HIGH("Alta"), CRITICAL("Crítica") }

/** `.vibecodear/status.json`, written by the coding agent in the repo and read back by the app. */
@Serializable
data class AgentReport(
    val format: String = FORMAT,
    val formatVersion: Int = 1,
    val updatedAt: String = "",
    val agent: String = "",
    val summary: String = "",
    val tasks: List<TaskReport> = emptyList(),
    val components: List<ComponentReport> = emptyList(),
    val security: List<SecurityReport> = emptyList(),
    val issues: List<IssueReport> = emptyList(),
    val env: List<EnvReport> = emptyList(),
    val tests: TestSummary? = null,
) {
    companion object {
        const val FORMAT = "vibecodear/status"
        const val MAX_BYTES = 512 * 1024
        private const val MAX_ITEMS = 500
        private const val MAX_TEXT = 2_000

        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; isLenient = false }

        /**
         * Parses an untrusted report from the repo: size-capped, unknown enum values fall back to defaults,
         * lists and texts truncated so a broken or hostile file can't freeze or bloat the app.
         */
        fun parse(text: String): AgentReport {
            require(text.length <= MAX_BYTES) { "status.json es demasiado grande" }
            val r = json.decodeFromString<AgentReport>(text)
            require(r.format == FORMAT) { "status.json no tiene el formato de Vibecodear" }
            fun String.cap() = take(MAX_TEXT)
            fun List<String>.capAll() = take(50).map { it.cap() }
            return r.copy(
                updatedAt = r.updatedAt.take(40), agent = r.agent.take(80), summary = r.summary.cap(),
                tasks = r.tasks.take(MAX_ITEMS).map { it.copy(id = it.id.take(40), notes = it.notes.cap(), files = it.files.capAll()) },
                components = r.components.take(MAX_ITEMS).map {
                    it.copy(id = it.id.take(80), name = it.name.take(120), kind = it.kind.take(40), notes = it.notes.cap(), files = it.files.capAll())
                },
                security = r.security.take(MAX_ITEMS).map { it.copy(id = it.id.take(40), evidence = it.evidence.cap()) },
                issues = r.issues.take(MAX_ITEMS).map { it.copy(title = it.title.take(200), details = it.details.cap()) },
                env = r.env.take(MAX_ITEMS).filter { ENV_NAME.matches(it.name) }.map { it.copy(purpose = it.purpose.take(200)) },
            )
        }

        private val ENV_NAME = Regex("^[A-Z][A-Z0-9_]{0,63}$")
    }
}

@Serializable
data class TaskReport(val id: String, val status: WorkStatus = WorkStatus.TODO, val notes: String = "", val files: List<String> = emptyList())

/** [id] is a blueprint component id; an unknown id with [name] is a component the agent added outside the plan. */
@Serializable
data class ComponentReport(
    val id: String,
    val status: WorkStatus = WorkStatus.TODO,
    val notes: String = "",
    val name: String = "",
    val kind: String = "",
    val files: List<String> = emptyList(),
)

@Serializable
data class SecurityReport(val id: String, val status: ClaimStatus = ClaimStatus.NOT_IMPLEMENTED, val evidence: String = "")

@Serializable
data class IssueReport(
    val title: String,
    val severity: IssueSeverity = IssueSeverity.MEDIUM,
    val componentId: String? = null,
    val taskId: String? = null,
    val details: String = "",
)

/** Environment variable the code needs. Names only, never values. */
@Serializable
data class EnvReport(val name: String, val purpose: String = "", val required: Boolean = true)

@Serializable
data class TestSummary(val command: String = "", val run: Int = 0, val passed: Int = 0, val failed: Int = 0)

/** Commit shown in "what the agent did". */
@Serializable
data class CommitInfo(val sha: String, val message: String, val author: String, val date: String, val url: String)

/** The plan and the agent's report combined: what the diagram and the dashboard show. */
class Progress(val blueprint: Blueprint, val report: AgentReport?) {
    private val taskReports = report?.tasks.orEmpty().associateBy { it.id }
    private val componentReports = report?.components.orEmpty().associateBy { it.id }
    private val securityClaims = report?.security.orEmpty().associateBy { it.id }

    fun task(t: Task): WorkStatus = taskReports[t.code]?.status ?: taskReports[t.id]?.status ?: WorkStatus.TODO
    fun taskReport(t: Task): TaskReport? = taskReports[t.code] ?: taskReports[t.id]
    fun claim(c: SecurityControl): SecurityReport? = securityClaims[c.id]
    fun issues(componentId: String) = report?.issues.orEmpty().filter { it.componentId == componentId }

    /** Reported status of a component, or derived from its tasks when the agent didn't report it directly. */
    fun component(id: String): WorkStatus? {
        componentReports[id]?.let { return it.status }
        val statuses = blueprint.tasks.filter { id in it.componentIds }.map { task(it) }
        if (report == null || statuses.isEmpty()) return null
        return when {
            WorkStatus.FAILED in statuses -> WorkStatus.FAILED
            WorkStatus.BLOCKED in statuses -> WorkStatus.BLOCKED
            statuses.all { it == WorkStatus.DONE } -> WorkStatus.DONE
            statuses.any { it == WorkStatus.DONE || it == WorkStatus.IN_PROGRESS } -> WorkStatus.IN_PROGRESS
            else -> WorkStatus.TODO
        }
    }

    /** Components the agent created that aren't in the plan: the owner decides whether to accept them. */
    val unplannedComponents: List<ComponentReport>
        get() = report?.components.orEmpty().filter { r -> r.name.isNotBlank() && blueprint.component(r.id) == null }

    val tasksDone get() = blueprint.tasks.count { task(it) == WorkStatus.DONE }
    val securityVerified get() = blueprint.security.count { it.status == SecurityStatus.PASSED || it.status == SecurityStatus.ACCEPTED_WITH_RISK }
    val openIssues get() = report?.issues.orEmpty().size
}
