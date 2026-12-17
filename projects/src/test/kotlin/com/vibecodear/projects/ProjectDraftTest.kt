package com.vibecodear.projects

import com.vibecodear.projects.domain.DraftError
import com.vibecodear.projects.domain.ProjectDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectDraftTest {
    @Test fun `blank name is rejected`() {
        assertEquals(listOf(DraftError.NameRequired), ProjectDraft(name = "   ").validate())
    }

    @Test fun `name longer than limit is rejected`() {
        assertEquals(listOf(DraftError.NameTooLong), ProjectDraft(name = "x".repeat(ProjectDraft.MAX_NAME + 1)).validate())
    }

    @Test fun `valid draft has no errors`() {
        assertTrue(ProjectDraft(name = "API").validate().isEmpty())
    }

    @Test fun `normalized trims and dedupes technologies case-insensitively`() {
        val d = ProjectDraft(name = "  App ", technologies = listOf(" Kotlin", "kotlin", "", "Room ")).normalized()
        assertEquals("App", d.name)
        assertEquals(listOf("Kotlin", "Room"), d.technologies)
    }

    @Test fun `technologies parse from commas and newlines`() {
        assertEquals(listOf("Kotlin", "Room", "Compose"), ProjectDraft.parseTechnologies("Kotlin, Room\n Compose ,,"))
    }
}
