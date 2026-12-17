package com.vibecodear.projects.domain

enum class ProjectType(val label: String) {
    WEB("Web"), ANDROID("Android"), BACKEND("Backend"), API("API"),
    SAAS("SaaS"), AUTOMATION("Automatización"), FULL_STACK("Full Stack"), OTHER("Otro"),
}

enum class ProjectStatus(val label: String) {
    IDEA("Idea"), PLANNING("Planificación"), IN_DEVELOPMENT("En desarrollo"),
    TESTING("Pruebas"), RELEASED("Publicado"), PAUSED("En pausa"),
}

data class Project(
    val id: String,
    val name: String,
    val description: String,
    val type: ProjectType,
    val status: ProjectStatus,
    val objectives: String,
    val targetUsers: String,
    val constraints: String,
    val technologies: List<String>,
    val archived: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

/** Editable fields of a project, as typed by the user. */
data class ProjectDraft(
    val name: String = "",
    val description: String = "",
    val type: ProjectType = ProjectType.ANDROID,
    val status: ProjectStatus = ProjectStatus.IDEA,
    val objectives: String = "",
    val targetUsers: String = "",
    val constraints: String = "",
    val technologies: List<String> = emptyList(),
) {
    /** Trimmed copy with blank/duplicate technologies removed (case-insensitive). */
    fun normalized(): ProjectDraft = copy(
        name = name.trim(),
        description = description.trim(),
        objectives = objectives.trim(),
        targetUsers = targetUsers.trim(),
        constraints = constraints.trim(),
        technologies = technologies.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() },
    )

    fun validate(): List<DraftError> = buildList {
        val n = name.trim()
        if (n.isEmpty()) add(DraftError.NameRequired)
        if (n.length > MAX_NAME) add(DraftError.NameTooLong)
        if (technologies.size > MAX_TECHNOLOGIES) add(DraftError.TooManyTechnologies)
    }

    companion object {
        const val MAX_NAME = 120
        const val MAX_TECHNOLOGIES = 50

        fun from(p: Project) = ProjectDraft(p.name, p.description, p.type, p.status, p.objectives, p.targetUsers, p.constraints, p.technologies)

        /** Parses a comma or newline separated technology list. */
        fun parseTechnologies(text: String): List<String> = text.split(',', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    }
}

enum class DraftError(val message: String) {
    NameRequired("El nombre es obligatorio"),
    NameTooLong("Máximo ${ProjectDraft.MAX_NAME} caracteres"),
    TooManyTechnologies("Máximo ${ProjectDraft.MAX_TECHNOLOGIES} tecnologías"),
}

class InvalidDraftException(val errors: List<DraftError>) : IllegalArgumentException(errors.joinToString { it.message })
