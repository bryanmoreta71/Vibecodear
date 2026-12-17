package com.vibecodear.architecture

import android.content.Context
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.blueprint.ComponentKind
import com.vibecodear.blueprint.Feature
import com.vibecodear.database.VibecodearDatabase
import com.vibecodear.designsystem.ThemeMode
import com.vibecodear.designsystem.VibecodearTheme
import com.vibecodear.projects.data.RoomProjectRepository
import com.vibecodear.projects.domain.ProjectDraft
import com.vibecodear.projects.domain.ProjectType
import kotlinx.coroutines.runBlocking
import org.junit.After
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
class ArchitectureUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private lateinit var db: VibecodearDatabase
    private lateinit var projects: RoomProjectRepository
    private lateinit var repo: BlueprintRepository
    private lateinit var id: String

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), VibecodearDatabase::class.java).build()
        projects = RoomProjectRepository(db.projectDao(), db.blueprintDao()) { System.currentTimeMillis() }
        repo = BlueprintRepository(db.blueprintDao(), db.auditDao(), db.agentReportDao(), projects) { System.currentTimeMillis() }
        id = runBlocking { projects.create(ProjectDraft(name = "Tienda", type = ProjectType.WEB)) }
    }

    @After fun tearDown() = db.close()

    private fun vm() = ArchitectureViewModel(SavedStateHandle(mapOf("projectId" to id)), repo, projects)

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

    @Test fun `wizard creates the plan and the diagram shows it`() {
        val vm = vm()
        compose.setContent { VibecodearTheme(ThemeMode.DARK) { Surface { DiagramTab(onOpenScreen = {}, viewModel = vm) } } }
        waitText("¿Qué necesita tu app?")
        shot("1-asistente")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Crear plano", substring = true))
        compose.onNodeWithText("Crear plano", substring = true).performClick()
        waitText("Añadir pieza")
        waitText("Web")
        shot("2-diagrama")
        check(runBlocking { repo.get(id) }!!.components.any { it.kind == ComponentKind.API })
    }

    @Test fun `adding a piece from the sheet puts it in the plan`() {
        runBlocking { repo.create(id, setOf(Feature.LOGIN, Feature.BACKEND)) }
        val vm = vm()
        compose.setContent { VibecodearTheme(ThemeMode.DARK) { Surface { DiagramTab(onOpenScreen = {}, viewModel = vm) } } }
        waitText("Añadir pieza")
        compose.onNodeWithText("Añadir pieza", substring = true).performClick()
        waitText("¿Qué pieza quieres añadir?")
        compose.onNode(hasScrollAction() and hasAnyDescendant(hasText("¿Qué pieza quieres añadir?"))).performScrollToNode(hasText("Caché"))
        compose.onNodeWithText("Caché").performClick()
        eventually { runBlocking { repo.get(id) }!!.components.any { it.kind == ComponentKind.CACHE } }
        waitText("Pieza del plano")
        shot("3-inspector")
    }

    @Test fun `screen designer links a button to what it does`() {
        runBlocking { repo.create(id, setOf(Feature.LOGIN, Feature.BACKEND)) }
        val vm = vm()
        compose.setContent { VibecodearTheme(ThemeMode.DARK) { Surface { ScreensTab(viewModel = vm) } } }
        waitText("Entrar")
        shot("4-pantallas")
        compose.onNodeWithText("Entrar").performClick()
        waitText("¿Qué hace?")
        shot("5-elemento")
        compose.onNode(hasText("Valida los datos e inicia sesión") and hasSetTextAction()).performTextReplacement("Comprueba la cuenta y entra")
        compose.onNodeWithText("Guardar").performClick()
        eventually { runBlocking { repo.get(id) }!!.screens.flatMap { it.elements }.any { it.label == "Entrar" && it.action == "Comprueba la cuenta y entra" } }
    }
}
