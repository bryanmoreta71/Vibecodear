package com.vibecodear.projects

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.SavedStateHandle
import com.vibecodear.designsystem.VibecodearTheme
import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectDraft
import com.vibecodear.projects.domain.ProjectRepository
import com.vibecodear.projects.ui.ProjectEditorScreen
import com.vibecodear.projects.ui.ProjectEditorViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProjectEditorScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private class FakeRepository : ProjectRepository {
        val created = mutableListOf<ProjectDraft>()
        override fun observeProjects(includeArchived: Boolean): Flow<List<Project>> = emptyFlow()
        override fun observeProject(id: String): Flow<Project?> = emptyFlow()
        override suspend fun getProject(id: String): Project? = null
        override suspend fun create(draft: ProjectDraft): String { created += draft; return "new-id" }
        override suspend fun update(id: String, draft: ProjectDraft) = Unit
        override suspend fun setArchived(id: String, archived: Boolean) = Unit
        override suspend fun duplicate(id: String) = ""
        override suspend fun delete(id: String) = Unit
    }

    @Test fun `saving without a name shows error and stores nothing, then saves once named`() {
        val repo = FakeRepository()
        var savedId: String? = null
        val vm = ProjectEditorViewModel(SavedStateHandle(), repo)
        compose.setContent { VibecodearTheme { ProjectEditorScreen(onBack = {}, onSaved = { savedId = it }, viewModel = vm) } }

        compose.onNodeWithTag("save").performClick()
        compose.onNodeWithText("El nombre es obligatorio").assertIsDisplayed()
        assertEquals(0, repo.created.size)

        compose.onNodeWithTag("name").performTextInput("Mi API")
        compose.onNodeWithTag("save").performClick()
        compose.waitUntil { savedId != null }
        assertEquals("Mi API", repo.created.single().name)
        assertEquals("new-id", savedId)
    }
}
