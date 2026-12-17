package com.vibecodear.agent

import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.Connection
import com.vibecodear.blueprint.DataEntity
import com.vibecodear.blueprint.Decision
import com.vibecodear.blueprint.Requirement
import com.vibecodear.blueprint.SecurityControl
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Environment variable known to the app. Only the name travels; values stay in the vault. */
data class EnvVar(val name: String, val provider: String, val environment: String)

/** JSON documents written to `.vibecodear/` for the coding agent. Deterministic and secret-free. */
internal object SpecFiles {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    @Serializable
    data class ComponentOut(
        val id: String, val name: String, val kind: String, val kindDescription: String,
        val layer: String, val description: String, val technology: String,
    )

    @Serializable
    data class ArchitectureFile(
        val format: String = "vibecodear/architecture", val formatVersion: Int = 1,
        val components: List<ComponentOut>, val connections: List<Connection>,
        val entities: List<DataEntity>, val decisions: List<Decision>,
    )

    @Serializable
    data class ElementOut(
        val id: String, val type: String, val label: String, val action: String,
        val navigateTo: String?, val navigateToName: String?, val calls: String?, val callsName: String?, val data: String,
    )

    @Serializable
    data class ScreenOut(val id: String, val name: String, val description: String, val elements: List<ElementOut>)

    @Serializable
    data class ScreensFile(val format: String = "vibecodear/screens", val formatVersion: Int = 1, val screens: List<ScreenOut>)

    @Serializable
    data class RequirementsFile(val format: String = "vibecodear/requirements", val formatVersion: Int = 1, val requirements: List<Requirement>)

    @Serializable
    data class TaskOut(
        val id: String, val code: String, val title: String, val description: String,
        val componentIds: List<String>, val requirementCodes: List<String>, val screenIds: List<String>,
        val allowedPaths: List<String>, val acceptance: List<String>, val approvedByOwner: Boolean,
    )

    @Serializable
    data class TasksFile(val format: String = "vibecodear/tasks", val formatVersion: Int = 1, val tasks: List<TaskOut>)

    @Serializable
    data class SecurityFile(
        val format: String = "vibecodear/security", val formatVersion: Int = 1,
        val rules: List<String>, val controls: List<SecurityControl>,
    )

    fun architecture(bp: Blueprint) = json.encodeToString(ArchitectureFile(
        components = bp.components.map { ComponentOut(it.id, it.name, it.kind.name, it.kind.help, it.kind.layer.name, it.description, it.technology) },
        connections = bp.connections, entities = bp.entities, decisions = bp.decisions,
    )) + "\n"

    fun screens(bp: Blueprint) = json.encodeToString(ScreensFile(screens = bp.screens.map { s ->
        ScreenOut(s.id, s.name, s.description, s.elements.map { e ->
            ElementOut(e.id, e.type.name, e.label, e.action, e.navigateTo, bp.screen(e.navigateTo)?.name, e.calls, bp.component(e.calls)?.name, e.data)
        })
    })) + "\n"

    fun requirements(bp: Blueprint) = json.encodeToString(RequirementsFile(requirements = bp.requirements)) + "\n"

    fun tasks(bp: Blueprint): String {
        val codes = bp.requirements.associate { it.id to it.code }
        return json.encodeToString(TasksFile(tasks = bp.tasks.map { t ->
            TaskOut(t.id, t.code, t.title, t.description, t.componentIds, t.requirementIds.mapNotNull { codes[it] }, t.screenIds, t.allowedPaths, t.acceptance, t.approved)
        })) + "\n"
    }

    fun security(bp: Blueprint) = json.encodeToString(SecurityFile(rules = SECURITY_FILE_RULES, controls = bp.security)) + "\n"

    val SECURITY_FILE_RULES = listOf(
        "Todos los controles son obligatorios salvo los marcados ACCEPTED_WITH_RISK por el dueño.",
        "El agente no cambia 'status' en este archivo: informa en .vibecodear/status.json (security[].status) con evidencia.",
        "Solo el dueño marca PASSED, después de revisar la evidencia.",
    )

    fun envExample(vars: List<EnvVar>): String = buildString {
        appendLine("# Generado por Vibecodear. Solo nombres: los valores reales nunca se suben al repositorio.")
        appendLine("# Copia este archivo a .env y rellena los valores en tu equipo.")
        vars.groupBy { it.environment }.toSortedMap().forEach { (env, list) ->
            appendLine()
            appendLine("# Entorno: $env")
            list.distinctBy { it.name }.sortedBy { it.name }.forEach { v ->
                if (v.provider.isNotBlank()) appendLine("# ${v.provider}")
                appendLine("${v.name}=")
            }
        }
    }

    /** Starting `.vibecodear/status.json`; only created if missing so the agent's real reports are never overwritten. */
    val STATUS_TEMPLATE = """{
  "format": "vibecodear/status",
  "formatVersion": 1,
  "updatedAt": "",
  "agent": "",
  "summary": "Aún no hay trabajo reportado.",
  "tasks": [],
  "components": [],
  "security": [],
  "issues": [],
  "env": [],
  "tests": null
}
"""

    val STATUS_SCHEMA = """{
  "${'$'}schema": "https://json-schema.org/draft/2020-12/schema",
  "${'$'}id": "vibecodear/status.schema.json",
  "title": "Informe de avance del agente para Vibecodear",
  "type": "object",
  "required": ["format", "formatVersion", "updatedAt", "summary", "tasks"],
  "properties": {
    "format": { "const": "vibecodear/status" },
    "formatVersion": { "const": 1 },
    "updatedAt": { "type": "string", "description": "Fecha ISO-8601 del informe" },
    "agent": { "type": "string", "description": "Quién escribe el informe, por ejemplo Claude Code" },
    "summary": { "type": "string", "maxLength": 2000 },
    "tasks": {
      "type": "array",
      "items": {
        "type": "object",
        "required": ["id", "status"],
        "properties": {
          "id": { "type": "string", "description": "Código de tarea de tasks.json, por ejemplo T-001" },
          "status": { "enum": ["TODO", "IN_PROGRESS", "DONE", "BLOCKED", "FAILED"] },
          "notes": { "type": "string" },
          "files": { "type": "array", "items": { "type": "string" } }
        }
      }
    },
    "components": {
      "type": "array",
      "description": "Estado por componente de architecture.json. Un id nuevo con name y kind es un componente fuera del plano que el dueño debe aprobar.",
      "items": {
        "type": "object",
        "required": ["id", "status"],
        "properties": {
          "id": { "type": "string" },
          "status": { "enum": ["TODO", "IN_PROGRESS", "DONE", "BLOCKED", "FAILED"] },
          "notes": { "type": "string" },
          "name": { "type": "string" },
          "kind": { "type": "string" },
          "files": { "type": "array", "items": { "type": "string" } }
        }
      }
    },
    "security": {
      "type": "array",
      "items": {
        "type": "object",
        "required": ["id", "status"],
        "properties": {
          "id": { "type": "string", "description": "Id del control en security.json, por ejemplo AUTH-01" },
          "status": { "enum": ["NOT_IMPLEMENTED", "PARTIAL", "IMPLEMENTED", "NOT_APPLICABLE"] },
          "evidence": { "type": "string", "description": "Test o archivo que lo demuestra. Obligatorio para IMPLEMENTED." }
        }
      }
    },
    "issues": {
      "type": "array",
      "items": {
        "type": "object",
        "required": ["title", "severity"],
        "properties": {
          "title": { "type": "string" },
          "severity": { "enum": ["LOW", "MEDIUM", "HIGH", "CRITICAL"] },
          "componentId": { "type": "string" },
          "taskId": { "type": "string" },
          "details": { "type": "string" }
        }
      }
    },
    "env": {
      "type": "array",
      "description": "Variables de entorno que el código necesita. Solo nombres, nunca valores.",
      "items": {
        "type": "object",
        "required": ["name"],
        "properties": {
          "name": { "type": "string", "pattern": "^[A-Z][A-Z0-9_]{0,63}${'$'}" },
          "purpose": { "type": "string" },
          "required": { "type": "boolean" }
        }
      }
    },
    "tests": {
      "type": ["object", "null"],
      "properties": {
        "command": { "type": "string" },
        "run": { "type": "integer", "minimum": 0 },
        "passed": { "type": "integer", "minimum": 0 },
        "failed": { "type": "integer", "minimum": 0 }
      }
    }
  }
}
"""
}
