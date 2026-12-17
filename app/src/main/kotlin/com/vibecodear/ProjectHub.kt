package com.vibecodear

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibecodear.architecture.ArchitectureViewModel
import com.vibecodear.architecture.DiagramTab
import com.vibecodear.architecture.ScreensTab
import com.vibecodear.credentials.CredentialsTab
import com.vibecodear.planning.SecurityTab
import com.vibecodear.planning.WorkTab

/** Order of the project workspace tabs; [ProjectDetailRoute.tab] uses these indexes. */
enum class HubTab(val label: String) { SUMMARY("Resumen"), DIAGRAM("Diagrama"), SCREENS("Pantallas"), WORK("Trabajo"), SECURITY("Seguridad"), KEYS("Claves") }

/** The project's workspace: one screen with a tab per area, all reading the same blueprint. */
@Composable
fun ProjectHub(initialTab: Int, summary: @Composable () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(initialTab.coerceIn(0, HubTab.entries.lastIndex)) }
    // Same back stack entry → the tabs share this ViewModel; used here for the env vars the agent asked for.
    val arch: ArchitectureViewModel = hiltViewModel()
    val state by arch.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
            HubTab.entries.forEachIndexed { i, t -> Tab(tab == i, { tab = i }, text = { Text(t.label) }) }
        }
        val go = { t: HubTab -> tab = t.ordinal }
        when (HubTab.entries[tab]) {
            HubTab.SUMMARY -> summary()
            HubTab.DIAGRAM -> DiagramTab(onOpenScreen = { go(HubTab.SCREENS) }, viewModel = arch)
            HubTab.SCREENS -> ScreensTab(viewModel = arch)
            HubTab.WORK -> WorkTab(onOpenDiagram = { go(HubTab.DIAGRAM) })
            HubTab.SECURITY -> SecurityTab(onOpenDiagram = { go(HubTab.DIAGRAM) })
            HubTab.KEYS -> CredentialsTab(state?.progress?.report?.env.orEmpty().map { it.name to it.purpose })
        }
    }
}
