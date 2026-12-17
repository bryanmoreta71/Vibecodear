package com.vibecodear.blueprint

/** Turns the blueprint into implementation tasks for the coding agent, one per component and per screen. */
object TaskPlanner {

    /** Adds tasks for components and screens that no task covers yet. Existing tasks are never touched. */
    fun generate(bp: Blueprint): Blueprint {
        val tasks = bp.tasks.toMutableList()
        fun code() = bp.nextCode("T", tasks.map { it.code })

        bp.components.filter { c -> tasks.none { c.id in it.componentIds } }.forEach { c ->
            val reqs = bp.requirements.filter { c.id in it.componentIds }
            val controls = bp.security.filter { c.id in it.componentIds }
            tasks += Task(
                id = newId("task"), code = code(),
                title = "Implementar ${c.name}",
                description = buildString {
                    append(c.kind.help)
                    if (c.description.isNotBlank()) append(" ").append(c.description)
                    if (c.technology.isNotBlank()) append(" Tecnología: ${c.technology}.")
                    val links = bp.connections.filter { it.from == c.id || it.to == c.id }
                    if (links.isNotEmpty()) append(" Conexiones: ").append(links.joinToString("; ") {
                        "${bp.component(it.from)?.name} → ${bp.component(it.to)?.name}" + if (it.label.isNotBlank()) " (${it.label})" else ""
                    }).append(".")
                },
                componentIds = listOf(c.id),
                requirementIds = reqs.map { it.id },
                acceptance = reqs.flatMap { it.acceptance } +
                    controls.map { "Seguridad ${it.id}: ${it.title} (con evidencia)" } +
                    "Los tests del componente pasan",
            )
        }
        val client = bp.components.firstOrNull { it.kind == ComponentKind.CLIENT_APP }
        bp.screens.filter { s -> tasks.none { s.id in it.screenIds } }.forEach { s ->
            tasks += Task(
                id = newId("task"), code = code(),
                title = "Pantalla «${s.name}»",
                description = "Construir la pantalla según .vibecodear/screens.json: cada elemento con su acción, navegación y llamada al backend.",
                componentIds = listOfNotNull(client?.id) + s.elements.mapNotNull { it.calls }.distinct(),
                screenIds = listOf(s.id),
                acceptance = s.elements.filter { it.action.isNotBlank() }.map { "«${it.label}»: ${it.action}" } +
                    "La pantalla tiene estados de carga, vacío y error",
            )
        }
        return bp.copy(tasks = tasks)
    }
}
