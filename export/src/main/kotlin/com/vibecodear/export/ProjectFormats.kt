package com.vibecodear.export

import com.vibecodear.projects.domain.Project
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Deterministic project export formats: same project in, same bytes out
 * (no export timestamp, fixed key order). Credentials are never part of a project, so none can leak here.
 */
object ProjectFormats {
    const val FORMAT = "vibecodear/project"
    const val FORMAT_VERSION = 1

    private val json = Json { prettyPrint = true; encodeDefaults = true }

    @Serializable
    data class ProjectFile(val format: String, val formatVersion: Int, val project: ProjectJson)

    @Serializable
    data class ProjectJson(
        val id: String,
        val name: String,
        val description: String,
        val type: String,
        val status: String,
        val objectives: String,
        val targetUsers: String,
        val constraints: String,
        val technologies: List<String>,
        val archived: Boolean,
        val createdAt: Long,
        val updatedAt: Long,
    )

    fun toJson(p: Project): String = json.encodeToString(
        ProjectFile(
            FORMAT, FORMAT_VERSION,
            ProjectJson(p.id, p.name, p.description, p.type.name, p.status.name, p.objectives, p.targetUsers, p.constraints, p.technologies, p.archived, p.createdAt, p.updatedAt),
        ),
    ) + "\n"

    /** Parses and validates a project file. Throws [IllegalArgumentException] on unknown format or version. */
    fun parse(text: String): ProjectFile {
        val file = Json { ignoreUnknownKeys = true }.decodeFromString<ProjectFile>(text)
        require(file.format == FORMAT) { "Formato desconocido: ${file.format}" }
        require(file.formatVersion in 1..FORMAT_VERSION) { "Versión no soportada: ${file.formatVersion}" }
        return file
    }

    fun toMarkdown(p: Project): String = buildString {
        appendLine("# ${p.name}")
        appendLine()
        appendLine("| Campo | Valor |")
        appendLine("|---|---|")
        appendLine("| ID | `${p.id}` |")
        appendLine("| Tipo | ${p.type.label} |")
        appendLine("| Estado | ${p.status.label} |")
        if (p.archived) appendLine("| Archivado | Sí |")
        appendLine()
        section("Descripción", p.description)
        section("Objetivos", p.objectives)
        section("Usuarios objetivo", p.targetUsers)
        section("Restricciones técnicas", p.constraints)
        appendLine("## Tecnologías")
        appendLine()
        if (p.technologies.isEmpty()) appendLine("_Sin definir_") else p.technologies.forEach { appendLine("- $it") }
        appendLine()
        appendLine("---")
        appendLine("_Generado por Vibecodear · formato $FORMAT v${FORMAT_VERSION}_")
    }

    private fun StringBuilder.section(title: String, body: String) {
        appendLine("## $title")
        appendLine()
        appendLine(body.ifBlank { "_Sin definir_" })
        appendLine()
    }

    /** File-system safe base name for exports. */
    fun fileName(p: Project, extension: String): String {
        val base = p.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(60).ifEmpty { "proyecto" }
        return "$base.$extension"
    }
}
