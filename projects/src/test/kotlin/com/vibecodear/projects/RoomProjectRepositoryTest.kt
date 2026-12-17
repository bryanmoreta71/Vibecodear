package com.vibecodear.projects

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.vibecodear.database.VibecodearDatabase
import com.vibecodear.projects.data.RoomProjectRepository
import com.vibecodear.projects.domain.InvalidDraftException
import com.vibecodear.projects.domain.ProjectDraft
import com.vibecodear.projects.domain.ProjectStatus
import com.vibecodear.projects.domain.ProjectType
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class RoomProjectRepositoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private var time = 1_000L
    private lateinit var db: VibecodearDatabase
    private lateinit var repo: RoomProjectRepository

    private val draft = ProjectDraft(
        name = "Tienda", description = "E-commerce", type = ProjectType.WEB, status = ProjectStatus.PLANNING,
        objectives = "Vender", targetUsers = "Clientes", constraints = "Offline", technologies = listOf("Kotlin", "Room"),
    )

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, VibecodearDatabase::class.java).allowMainThreadQueries().build()
        repo = RoomProjectRepository(db.projectDao(), db.blueprintDao()) { time }
    }

    @After fun tearDown() = db.close()

    @Test fun `create then read returns every field`() = runTest {
        val id = repo.create(draft)
        val p = repo.getProject(id)!!
        assertEquals(ProjectDraft.from(p), draft)
        assertEquals(1_000L, p.createdAt)
        assertFalse(p.archived)
    }

    @Test(expected = InvalidDraftException::class)
    fun `invalid draft is not stored`() = runTest { repo.create(ProjectDraft(name = "")) }

    @Test fun `update keeps createdAt and bumps updatedAt`() = runTest {
        val id = repo.create(draft)
        time = 2_000L
        repo.update(id, draft.copy(name = "Tienda 2", status = ProjectStatus.IN_DEVELOPMENT))
        val p = repo.getProject(id)!!
        assertEquals("Tienda 2", p.name)
        assertEquals(ProjectStatus.IN_DEVELOPMENT, p.status)
        assertEquals(1_000L, p.createdAt)
        assertEquals(2_000L, p.updatedAt)
    }

    @Test fun `archived projects are hidden unless requested`() = runTest {
        val id = repo.create(draft)
        repo.setArchived(id, true)
        repo.observeProjects(includeArchived = false).test { assertTrue(awaitItem().isEmpty()); cancel() }
        repo.observeProjects(includeArchived = true).test { assertEquals(id, awaitItem().single().id); cancel() }
    }

    @Test fun `duplicate creates independent copy`() = runTest {
        val id = repo.create(draft)
        val copyId = repo.duplicate(id)
        val copy = repo.getProject(copyId)!!
        assertEquals("Tienda (copia)", copy.name)
        assertEquals(draft.technologies, copy.technologies)
        assertTrue(copyId != id)
    }

    @Test fun `delete removes project`() = runTest {
        val id = repo.create(draft)
        repo.delete(id)
        assertNull(repo.getProject(id))
    }

    @Test fun `observing reflects edits`() = runTest {
        val id = repo.create(draft)
        repo.observeProject(id).test {
            assertEquals("Tienda", awaitItem()!!.name)
            repo.update(id, draft.copy(name = "Nuevo"))
            assertEquals("Nuevo", awaitItem()!!.name)
            cancel()
        }
    }

    @Test fun `projects survive closing and reopening the database file`() = runTest {
        val name = "reopen-test.db"
        context.deleteDatabase(name)
        val first = VibecodearDatabase.build(context, name)
        val id = RoomProjectRepository(first.projectDao(), first.blueprintDao()) { time }.create(draft)
        first.close()

        val second = VibecodearDatabase.build(context, name)
        val reopened = RoomProjectRepository(second.projectDao(), second.blueprintDao()) { time }.getProject(id)
        second.close()
        context.deleteDatabase(name)
        assertEquals(draft, ProjectDraft.from(reopened!!))
    }
}
