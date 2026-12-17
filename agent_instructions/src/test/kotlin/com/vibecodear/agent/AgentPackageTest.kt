package com.vibecodear.agent

import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectStatus
import com.vibecodear.projects.domain.ProjectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentPackageTest {
    private val project = Project(
        id = "id-1", name = "Notas", description = "App de notas", type = ProjectType.ANDROID, status = ProjectStatus.PLANNING,
        objectives = "Offline", targetUsers = "", constraints = "Sin nube", technologies = listOf("Kotlin"),
        archived = false, createdAt = 1, updatedAt = 2,
    )

    private fun files(p: Project = project) = AgentPackage.build(p).associateBy { it.path }

    @Test fun `package has instructions, spec, claude config and setup hook`() {
        assertEquals(
            setOf(
                "AGENTS.md", "CLAUDE.md", ".vibecodear/project.json", ".vibecodear/architecture.json", ".vibecodear/screens.json",
                ".vibecodear/requirements.json", ".vibecodear/tasks.json", ".vibecodear/security.json",
                ".vibecodear/schemas/status.schema.json", ".vibecodear/status.json", "docs/ARCHITECTURE.md",
                ".claude/settings.json", ".claude/hooks/session-start.sh", ".gitignore",
            ),
            files().keys,
        )
        assertTrue(files().getValue(".claude/hooks/session-start.sh").executable)
        assertTrue(files().getValue("CLAUDE.md").content.contains("@AGENTS.md"))
    }

    @Test fun `gitignore never overwrites and always ignores env files`() {
        val g = files().getValue(".gitignore")
        assertFalse(g.overwrite)
        assertTrue(g.content.lines().contains(".env"))
    }

    @Test fun `android package installs the sdk only in cloud sessions`() {
        val script = files().getValue(".claude/hooks/session-start.sh").content
        assertTrue(script.startsWith("#!/bin/bash"))
        assertTrue(script.contains("CLAUDE_CODE_REMOTE"))
        assertTrue(script.contains("platforms;android-37.2"))
        assertTrue(files().getValue("AGENTS.md").content.contains("./gradlew testDebugUnitTest"))
    }

    @Test fun `settings json registers the hook and denies reading env`() {
        val s = files().getValue(".claude/settings.json").content
        assertTrue(s.contains("\"SessionStart\""))
        assertTrue(s.contains("\$CLAUDE_PROJECT_DIR/.claude/hooks/session-start.sh"))
        assertTrue(s.contains("\"Read(./.env)\""))
        assertTrue(s.contains("\"Bash(./gradlew:*)\""))
    }

    @Test fun `agents md carries project data and blank fields ask the owner`() {
        val md = files().getValue("AGENTS.md").content
        assertTrue(md.startsWith("# Notas"))
        assertTrue(md.contains("## Usuarios objetivo\n\n_Sin definir todavía"))
        assertTrue(md.contains("- Kotlin\n"))
    }

    @Test fun `every project type builds and output is deterministic`() {
        ProjectType.entries.forEach { t ->
            val p = project.copy(type = t)
            assertEquals(AgentPackage.build(p), AgentPackage.build(p))
        }
        assertTrue(files(project.copy(type = ProjectType.WEB)).getValue(".claude/hooks/session-start.sh").content.contains("npm install"))
    }

    private val bp = com.vibecodear.blueprint.TaskPlanner.generate(
        com.vibecodear.blueprint.Starter.build(ProjectType.WEB, setOf(com.vibecodear.blueprint.Feature.LOGIN, com.vibecodear.blueprint.Feature.FILES)),
    )

    @Test fun `every json file parses and the agent report template is create-only`() {
        val all = AgentPackage.build(project.copy(type = ProjectType.WEB), bp).associateBy { it.path }
        all.filterKeys { it.endsWith(".json") }.forEach { (path, f) ->
            assertTrue(path, runCatching { kotlinx.serialization.json.Json.parseToJsonElement(f.content) }.isSuccess)
        }
        assertFalse(all.getValue(".vibecodear/status.json").overwrite)
        com.vibecodear.blueprint.AgentReport.parse(all.getValue(".vibecodear/status.json").content)
    }

    @Test fun `plan reaches the agent instructions and json`() {
        val all = AgentPackage.build(project.copy(type = ProjectType.WEB), bp).associateBy { it.path }
        val md = all.getValue("AGENTS.md").content
        assertTrue(md.contains("## Plano del proyecto"))
        assertTrue(md.contains("Botón «Entrar»: Valida los datos e inicia sesión · abre «Inicio» · llama a «Autenticación»"))
        assertTrue(md.contains("AUTH-01"))
        assertTrue(md.contains("## Protocolo de informe para Vibecodear"))
        assertTrue(all.getValue(".vibecodear/screens.json").content.contains("\"callsName\": \"Autenticación\""))
        assertTrue(all.getValue(".vibecodear/tasks.json").content.contains("\"code\": \"T-001\""))
        val arch = all.getValue("docs/ARCHITECTURE.md").content
        assertTrue(arch.contains("```mermaid\nflowchart LR"))
        assertTrue(arch.contains("erDiagram"))
    }

    @Test fun `env example lists names only`() {
        val env = listOf(EnvVar("STRIPE_KEY", "Stripe", "production"), EnvVar("DB_URL", "", "development"))
        val f = AgentPackage.build(project, bp, env).single { it.path == ".env.example" }.content
        assertTrue(f.lines().contains("STRIPE_KEY="))
        assertTrue(f.lines().contains("DB_URL="))
        assertFalse(AgentPackage.build(project, bp).any { it.path == ".env.example" })
    }

    @Test fun `task prompt carries criteria and security`() {
        val task = bp.tasks.first { t -> bp.component(t.componentIds.firstOrNull())?.kind == com.vibecodear.blueprint.ComponentKind.AUTH }
        val prompt = AgentPackage.taskPrompt(project, bp, task)
        assertTrue(prompt.contains(task.code))
        assertTrue(prompt.contains("AUTH-01"))
        assertTrue(prompt.contains(".vibecodear/status.json"))
    }

    @Test fun `mermaid words are ascii identifiers`() {
        assertEquals("Direccion_de_envio", Mermaid.word("Dirección de envío"))
        assertEquals("_2fa", Mermaid.word("2fa"))
    }

    @Test fun `zip holds every file with its content`() {
        val files = AgentPackage.build(project, bp)
        val out = java.io.ByteArrayOutputStream()
        AgentPackage.zip(files, out)
        val read = mutableMapOf<String, String>()
        java.util.zip.ZipInputStream(out.toByteArray().inputStream()).use { z ->
            generateSequence { z.nextEntry }.forEach { e -> read[e.name] = z.readBytes().decodeToString() }
        }
        assertEquals(files.associate { it.path to it.content }, read)
    }
}
