package com.vibecodear.blueprint

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.vibecodear.database.VibecodearDatabase
import com.vibecodear.projects.data.RoomProjectRepository
import com.vibecodear.projects.domain.ProjectDraft
import com.vibecodear.projects.domain.ProjectType
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BlueprintRepositoryTest {
    private lateinit var db: VibecodearDatabase
    private lateinit var projects: RoomProjectRepository
    private lateinit var repo: BlueprintRepository
    private var now = 1L

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), VibecodearDatabase::class.java)
            .allowMainThreadQueries().build()
        projects = RoomProjectRepository(db.projectDao(), db.blueprintDao()) { now }
        repo = BlueprintRepository(db.blueprintDao(), db.auditDao(), db.agentReportDao(), projects) { now }
    }

    @After fun tearDown() = db.close()

    @Test fun `create, edit and resync security`() = runTest {
        val id = projects.create(ProjectDraft(name = "Web", type = ProjectType.WEB))
        repo.create(id, emptySet())
        assertTrue(repo.get(id)!!.security.none { it.id == "AUTH-01" })
        repo.update(id) { it.copy(components = it.components + Component("auth", "Auth", ComponentKind.AUTH)) }
        assertTrue(repo.get(id)!!.security.any { it.id == "AUTH-01" && "auth" in it.componentIds })
        assertTrue(repo.observeAudit(id).first().any { it.type == "PLAN" })
    }

    @Test fun `concurrent edits are not lost`() = runTest {
        val id = projects.create(ProjectDraft(name = "A", type = ProjectType.ANDROID))
        repo.create(id, emptySet())
        val jobs = (1..20).map { i ->
            async { repo.update(id) { it.copy(decisions = it.decisions + Decision("d$i", "ADR-$i", "D$i")) } }
        }
        jobs.forEach { it.await() }
        assertEquals(21, repo.get(id)!!.decisions.size)
    }

    @Test fun `snapshot and restore`() = runTest {
        val id = projects.create(ProjectDraft(name = "A", type = ProjectType.ANDROID))
        repo.create(id, setOf(Feature.OFFLINE))
        repo.snapshot(id, "v1")
        val before = repo.get(id)!!
        repo.update(id) { it.copy(components = emptyList()) }
        val v1 = repo.observeVersions(id).first().single()
        repo.restore(id, v1.id)
        assertEquals(before.components, repo.get(id)!!.components)
        assertEquals(2, repo.observeVersions(id).first().size)
    }

    @Test fun `report round trip and cascade delete with project`() = runTest {
        val id = projects.create(ProjectDraft(name = "A", type = ProjectType.WEB))
        repo.create(id, emptySet())
        repo.saveReport(id, "me/app", """{"format":"vibecodear/status","summary":"ok"}""", listOf(CommitInfo("abc", "msg", "ai", "d", "u")))
        val stored = repo.observeReport(id).first()!!
        assertEquals("ok", stored.report.summary)
        assertEquals("abc", stored.commits.single().sha)

        val copyId = projects.duplicate(id)
        assertEquals(repo.get(id), repo.get(copyId))

        projects.delete(id)
        assertNull(repo.get(id))
        assertNull(repo.observeReport(id).first())
    }
}
