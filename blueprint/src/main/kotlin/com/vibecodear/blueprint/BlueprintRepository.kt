package com.vibecodear.blueprint

import com.vibecodear.core.Clock
import com.vibecodear.database.AgentReportDao
import com.vibecodear.database.AgentReportEntity
import com.vibecodear.database.AuditDao
import com.vibecodear.database.AuditEventEntity
import com.vibecodear.database.BlueprintDao
import com.vibecodear.database.BlueprintEntity
import com.vibecodear.database.BlueprintVersionEntity
import com.vibecodear.projects.domain.ProjectRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

data class BlueprintVersion(val id: Long, val createdAt: Long, val label: String, val blueprint: Blueprint)
data class AuditEvent(val at: Long, val type: String, val message: String)
data class StoredReport(val repo: String, val report: AgentReport, val commits: List<CommitInfo>, val fetchedAt: Long)

object BlueprintJson {
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false; coerceInputValues = true }
    fun encode(bp: Blueprint) = json.encodeToString(Blueprint.serializer(), bp)
    fun decode(text: String) = json.decodeFromString(Blueprint.serializer(), text)
}

@Singleton
class BlueprintRepository @Inject constructor(
    private val dao: BlueprintDao,
    private val audit: AuditDao,
    private val reports: AgentReportDao,
    private val projects: ProjectRepository,
    private val clock: Clock,
) {
    // All writes go through one lock so quick successive edits (e.g. dragging nodes) never lose each other.
    private val lock = Mutex()

    fun observe(projectId: String): Flow<Blueprint?> = dao.observe(projectId).map { it?.let { e -> BlueprintJson.decode(e.json) } }

    fun observeAll(): Flow<Map<String, Blueprint>> = dao.observeAll().map { list -> list.associate { it.projectId to BlueprintJson.decode(it.json) } }

    suspend fun get(projectId: String): Blueprint? = dao.get(projectId)?.let { BlueprintJson.decode(it.json) }

    /** Applies [transform], then keeps the blueprint consistent: drops dangling references and re-syncs security. */
    suspend fun update(projectId: String, transform: (Blueprint) -> Blueprint): Blueprint = lock.withLock {
        val type = projects.getProject(projectId)?.type ?: throw NoSuchElementException("Proyecto $projectId no existe")
        val current = get(projectId) ?: Blueprint()
        val next = transform(current).normalized().let { it.copy(security = SecurityAdvisor.sync(type, it)) }
        if (next != current) dao.upsert(BlueprintEntity(projectId, BlueprintJson.encode(next), clock.now()))
        next
    }

    suspend fun create(projectId: String, features: Set<Feature>): Blueprint {
        val type = projects.getProject(projectId)?.type ?: throw NoSuchElementException("Proyecto $projectId no existe")
        val bp = Starter.build(type, features)
        lock.withLock { dao.upsert(BlueprintEntity(projectId, BlueprintJson.encode(bp), clock.now())) }
        log(projectId, "PLAN", "Plano creado: ${bp.components.size} componentes, ${bp.screens.size} pantallas, ${bp.security.size} controles de seguridad")
        return bp
    }

    // ---- History ----

    fun observeVersions(projectId: String): Flow<List<BlueprintVersion>> = dao.observeVersions(projectId).map { list ->
        list.map { BlueprintVersion(it.id, it.createdAt, it.label, BlueprintJson.decode(it.json)) }
    }

    suspend fun snapshot(projectId: String, label: String) {
        val bp = get(projectId) ?: return
        dao.insertVersion(BlueprintVersionEntity(projectId = projectId, createdAt = clock.now(), label = label, json = BlueprintJson.encode(bp)))
    }

    /** Restores an old version; the current one is saved first so the restore itself can be undone. */
    suspend fun restore(projectId: String, versionId: Long) {
        val v = dao.getVersion(versionId)?.takeIf { it.projectId == projectId } ?: throw NoSuchElementException("Versión no encontrada")
        snapshot(projectId, "Antes de restaurar «${v.label}»")
        update(projectId) { BlueprintJson.decode(v.json) }
        log(projectId, "RESTORE", "Plano restaurado a la versión «${v.label}»")
    }

    // ---- Audit ----

    suspend fun log(projectId: String, type: String, message: String) =
        audit.insert(AuditEventEntity(projectId = projectId, at = clock.now(), type = type, message = message))

    fun observeAudit(projectId: String): Flow<List<AuditEvent>> =
        audit.observe(projectId).map { list -> list.map { AuditEvent(it.at, it.type, it.message) } }

    // ---- Agent report ----

    private val commitList = ListSerializer(CommitInfo.serializer())

    suspend fun saveReport(projectId: String, repo: String, reportJson: String, commits: List<CommitInfo>) {
        reports.upsert(AgentReportEntity(projectId, repo, reportJson, BlueprintJson.json.encodeToString(commitList, commits), clock.now()))
    }

    fun observeReport(projectId: String): Flow<StoredReport?> = reports.observe(projectId).map { it?.toStored() }

    fun observeAllReports(): Flow<Map<String, StoredReport>> = reports.observeAll().map { list ->
        list.mapNotNull { e -> e.toStored()?.let { e.projectId to it } }.toMap()
    }

    private fun AgentReportEntity.toStored(): StoredReport? = runCatching {
        StoredReport(repo, AgentReport.parse(json), BlueprintJson.json.decodeFromString(commitList, commitsJson), fetchedAt)
    }.getOrNull()
}

/** Human-readable differences between two blueprint versions. */
object BlueprintDiff {
    fun describe(old: Blueprint, new: Blueprint): List<String> = buildList {
        fun <T> section(what: String, a: List<T>, b: List<T>, id: (T) -> String, name: (T) -> String) {
            val ai = a.associateBy(id); val bi = b.associateBy(id)
            bi.keys.subtract(ai.keys).forEach { add("+ $what: ${name(bi.getValue(it))}") }
            ai.keys.subtract(bi.keys).forEach { add("− $what: ${name(ai.getValue(it))}") }
            ai.keys.intersect(bi.keys).forEach { k -> if (ai[k] != bi[k]) add("~ $what: ${name(bi.getValue(k))}") }
        }
        val names = (old.components + new.components).associate { it.id to it.name }
        // Moving a node in the diagram isn't an architectural change.
        section("Componente", old.components.map { it.copy(x = 0f, y = 0f) }, new.components.map { it.copy(x = 0f, y = 0f) }, { it.id }, { it.name })
        section("Conexión", old.connections, new.connections, { it.id }) { "${names[it.from]} → ${names[it.to]}" + if (it.label.isNotBlank()) " (${it.label})" else "" }
        section("Entidad de datos", old.entities, new.entities, { it.id }, { it.name })
        section("Pantalla", old.screens, new.screens, { it.id }, { it.name })
        section("Requisito", old.requirements, new.requirements, { it.id }) { "${it.code} ${it.title}" }
        section("Tarea", old.tasks, new.tasks, { it.id }) { "${it.code} ${it.title}" }
        section("Control de seguridad", old.security, new.security, { it.id }) { "${it.id} ${it.title} (${it.status.label})" }
        section("Decisión", old.decisions, new.decisions, { it.id }) { "${it.code} ${it.title}" }
    }
}
