package com.vibecodear.export

import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectStatus
import com.vibecodear.projects.domain.ProjectType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectFormatsTest {
    private val project = Project(
        id = "11111111-1111-1111-1111-111111111111", name = "Mi App: Beta!", description = "Desc",
        type = ProjectType.ANDROID, status = ProjectStatus.PLANNING, objectives = "Obj", targetUsers = "",
        constraints = "Offline", technologies = listOf("Kotlin", "Room"), archived = false, createdAt = 1, updatedAt = 2,
    )

    @Test fun `json export is deterministic and round-trips`() {
        val a = ProjectFormats.toJson(project)
        assertEquals(a, ProjectFormats.toJson(project))
        val parsed = ProjectFormats.parse(a)
        assertEquals(ProjectFormats.FORMAT_VERSION, parsed.formatVersion)
        assertEquals(project.technologies, parsed.project.technologies)
        assertEquals("ANDROID", parsed.project.type)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unknown format is rejected`() {
        ProjectFormats.parse("""{"format":"other","formatVersion":1,"project":${ProjectFormats.toJson(project).substringAfter("\"project\": ").trimEnd().dropLast(1)}}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun `future version is rejected`() {
        ProjectFormats.parse(ProjectFormats.toJson(project).replace("\"formatVersion\": 1", "\"formatVersion\": 99"))
    }

    @Test fun `markdown contains fields and placeholders`() {
        val md = ProjectFormats.toMarkdown(project)
        assertTrue(md.startsWith("# Mi App: Beta!"))
        assertTrue(md.contains("- Kotlin\n- Room"))
        assertTrue(md.contains("## Usuarios objetivo\n\n_Sin definir_"))
    }

    @Test fun `file name is sanitized`() {
        assertEquals("mi-app-beta.json", ProjectFormats.fileName(project, "json"))
        assertEquals("proyecto.md", ProjectFormats.fileName(project.copy(name = "¿¿??"), "md"))
    }
}
