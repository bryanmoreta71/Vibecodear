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
            setOf("AGENTS.md", "CLAUDE.md", ".vibecodear/project.json", ".claude/settings.json", ".claude/hooks/session-start.sh", ".gitignore"),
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
}
