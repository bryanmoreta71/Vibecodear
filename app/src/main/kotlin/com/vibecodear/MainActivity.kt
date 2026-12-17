package com.vibecodear

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.vibecodear.architecture.HealthOverview
import com.vibecodear.architecture.HistoryCard
import com.vibecodear.designsystem.VibecodearTheme
import com.vibecodear.export.ProjectExportActions
import com.vibecodear.github.AgentProgressCard
import com.vibecodear.github.GitHubScreen
import com.vibecodear.projects.ui.DashboardScreen
import com.vibecodear.projects.ui.ProjectDetailScreen
import com.vibecodear.projects.ui.ProjectEditorScreen
import com.vibecodear.projects.ui.ProjectListScreen
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable data object DashboardRoute
@Serializable data object ProjectsRoute
@Serializable data object SettingsRoute
// Property name must stay "projectId": the projects ViewModels read it (PROJECT_ID_ARG).
@Serializable data class ProjectDetailRoute(val projectId: String, val tab: Int = 0)
@Serializable data class ProjectEditorRoute(val projectId: String? = null)
@Serializable data class GitHubRoute(val projectId: String)

private enum class TopLevel(val label: String, val icon: ImageVector, val route: Any, val routeClass: KClass<*>) {
    DASHBOARD("Inicio", Icons.Default.Dashboard, DashboardRoute, DashboardRoute::class),
    PROJECTS("Proyectos", Icons.Default.Folder, ProjectsRoute, ProjectsRoute::class),
    SETTINGS("Ajustes", Icons.Default.Settings, SettingsRoute, SettingsRoute::class),
}

@AndroidEntryPoint
// FragmentActivity: BiometricPrompt (key vault) needs it.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val settings: SettingsViewModel = hiltViewModel()
            val mode by settings.themeMode.collectAsStateWithLifecycle()
            // Wait for the stored theme so a light-theme user doesn't see a dark flash.
            mode?.let { VibecodearTheme(it) { App() } }
        }
    }
}

@Composable
private fun App() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination

    NavigationSuiteScaffold(
        navigationSuiteItems = {
            TopLevel.entries.forEach { item ->
                item(
                    selected = destination?.hierarchy?.any { it.hasRoute(item.routeClass) } == true,
                    onClick = {
                        nav.navigate(item.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                    icon = { Icon(item.icon, null) },
                    label = { Text(item.label) },
                )
            }
        },
    ) {
        NavHost(nav, startDestination = DashboardRoute) {
            composable<DashboardRoute> {
                DashboardScreen(
                    onOpenProject = { nav.navigate(ProjectDetailRoute(it)) },
                    onCreateProject = { nav.navigate(ProjectEditorRoute()) },
                    onSeeAll = { nav.navigate(ProjectsRoute) { launchSingleTop = true } },
                    health = { HealthOverview(onOpenProject = { nav.navigate(ProjectDetailRoute(it)) }) },
                )
            }
            composable<ProjectsRoute> {
                ProjectListScreen(
                    onOpenProject = { nav.navigate(ProjectDetailRoute(it)) },
                    onCreateProject = { nav.navigate(ProjectEditorRoute()) },
                )
            }
            composable<ProjectDetailRoute> { backStack ->
                val route = backStack.toRoute<ProjectDetailRoute>()
                ProjectDetailScreen(
                    onBack = { nav.popBackStack() },
                    onEdit = { nav.navigate(ProjectEditorRoute(it)) },
                    onOpenProject = { nav.navigate(ProjectDetailRoute(it)) },
                    exportActions = { ProjectExportActions(it) },
                    summaryExtras = { project ->
                        AgentProgressCard(onOpenGitHub = { nav.navigate(GitHubRoute(project.id)) })
                        HistoryCard()
                    },
                    tabs = { _, summary -> ProjectHub(route.tab, summary) },
                )
            }
            composable<ProjectEditorRoute> { backStack ->
                val isNew = backStack.toRoute<ProjectEditorRoute>().projectId == null
                ProjectEditorScreen(
                    onBack = { nav.popBackStack() },
                    onSaved = { id ->
                        nav.popBackStack()
                        // A new project opens on the Diagrama tab, where the "¿Qué necesita tu app?" wizard starts the plan.
                        if (isNew) nav.navigate(ProjectDetailRoute(id, HubTab.DIAGRAM.ordinal))
                    },
                )
            }
            composable<GitHubRoute> { GitHubScreen(onBack = { nav.popBackStack() }) }
            composable<SettingsRoute> { SettingsScreen() }
        }
    }
}
