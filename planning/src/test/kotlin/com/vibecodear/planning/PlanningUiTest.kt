package com.vibecodear.planning

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.blueprint.Feature
import com.vibecodear.blueprint.SecurityStatus
import com.vibecodear.database.VibecodearDatabase
import com.vibecodear.designsystem.ThemeMode
import com.vibecodear.designsystem.VibecodearTheme
import com.vibecodear.projects.data.RoomProjectRepository
import com.vibecodear.projects.domain.ProjectDraft
import com.vibecodear.projects.domain.ProjectType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w400dp-h860dp-xhdpi")
class PlanningUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: VibecodearDatabase
    private lateinit var repo: BlueprintRepository
    private lateinit var vm: PlanningViewModel
    private lateinit var id: String

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), VibecodearDatabase::class.java).build()
        val projects = RoomProjectRepository(db.projectDao(), db.blueprintDao()) { System.currentTimeMillis() }
        repo = BlueprintRepository(db.blueprintDao(), db.auditDao(), db.agentReportDao(), projects) { System.currentTimeMillis() }
        id = runBlocking {
            projects.create(ProjectDraft(name = "Tienda", type = ProjectType.WEB)).also { repo.create(it, setOf(Feature.LOGIN, Feature.BACKEND)) }
        }
        vm = PlanningViewModel(SavedStateHandle(mapOf("projectId" to id)), repo, projects)
    }

    @After fun tearDown() = db.close()

    private fun waitText(text: String) =
        compose.waitUntil(5_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }

    /** Polls [condition], running the main looper in between: ViewModel saves finish there after Room's executor. */
    private fun eventually(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 5_000
        while (!condition()) {
            check(System.currentTimeMillis() < end) { "Condition not met in 5 s" }
            Thread.sleep(20)
            compose.waitForIdle()
        }
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val bmp = compose.onRoot().captureToImage().asAndroidBitmap()
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `generate tasks from the plan`() {
        compose.setContent { VibecodearTheme(ThemeMode.DARK) { Surface { WorkTab(onOpenDiagram = {}, viewModel = vm) } } }
        waitText("Generar del plano")
        compose.onNode(hasText("Generar del plano", substring = true) and hasClickAction()).performClick()
        eventually { runBlocking { repo.get(id) }!!.tasks.isNotEmpty() }
        waitText("T-001")
        shot("6-tareas")
        val bp = runBlocking { repo.get(id) }!!
        assertEquals(bp.components.size + bp.screens.size, bp.tasks.size)
    }

    @Test fun `security tab and owner review need evidence`() {
        compose.setContent { VibecodearTheme(ThemeMode.DARK) { Surface { SecurityTab(onOpenDiagram = {}, viewModel = vm) } } }
        waitText("Verificados por ti")
        shot("7-seguridad")
        val control = runBlocking { repo.get(id) }!!.security.first()
        assertNotNull(vm.review(control, SecurityStatus.PASSED, "  "))
        assertNull(vm.review(control, SecurityStatus.PASSED, "test SecretsScanTest en CI"))
        eventually { runBlocking { repo.get(id) }!!.security.first { it.id == control.id }.status == SecurityStatus.PASSED }
        val saved = runBlocking { repo.get(id) }!!.security.first { it.id == control.id }
        assertEquals("test SecretsScanTest en CI", saved.evidence)
    }
}
