package com.vibecodear.github

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vibecodear.blueprint.AutoLayout
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.blueprint.ComponentKind
import com.vibecodear.blueprint.ComponentReport
import com.vibecodear.blueprint.Component
import com.vibecodear.blueprint.IssueSeverity
import com.vibecodear.blueprint.Progress
import com.vibecodear.designsystem.SectionHeader
import com.vibecodear.designsystem.VcCard
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AgentProgressViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val github: GitHubSync,
    private val blueprints: BlueprintRepository,
) : ViewModel() {
    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    val repo = MutableStateFlow(github.linkedRepo(projectId))
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    val state = combine(blueprints.observe(projectId), blueprints.observeReport(projectId)) { bp, stored ->
        bp to stored
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun pull() {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            error.value = null
            try {
                github.pull(projectId)
            } catch (e: Exception) {
                error.value = (e as? GitHubException)?.message ?: if (e is java.io.IOException) "Sin conexión con GitHub." else "Error: ${e.message}"
            }
            repo.value = github.linkedRepo(projectId)
            busy.value = false
        }
    }

    /** The owner accepts a component the agent built outside the plan. */
    fun accept(c: ComponentReport) {
        viewModelScope.launch {
            val kind = ComponentKind.entries.firstOrNull { it.name.equals(c.kind, ignoreCase = true) } ?: ComponentKind.SERVICE
            blueprints.update(projectId) { bp ->
                if (bp.component(c.id) != null) bp
                else bp.copy(components = AutoLayout.append(bp.components, Component(c.id, c.name, kind, c.notes.take(300))))
            }
            blueprints.log(projectId, "PLAN", "Componente de la IA aprobado: ${c.name}")
        }
    }
}

/** "What did the AI do?" card of the project summary: read progress back from GitHub and show it. */
@Composable
fun AgentProgressCard(onOpenGitHub: () -> Unit, viewModel: AgentProgressViewModel = hiltViewModel()) {
    val data by viewModel.state.collectAsStateWithLifecycle()
    val repo by viewModel.repo.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val bp = data?.first
    val stored = data?.second

    VcCard(Modifier.fillMaxWidth()) {
        Text("Trabajo de la IA", style = MaterialTheme.typography.titleMedium)
        if (repo == null) {
            Text(
                "Sube el proyecto a un repositorio de GitHub. Abre una sesión de Claude Code con ese repo: la IA seguirá el plano " +
                    "y dejará su informe en .vibecodear/status.json, que verás aquí.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onOpenGitHub, Modifier.fillMaxWidth()) { Icon(Icons.Default.CloudUpload, null); Text("  Subir a GitHub") }
            return@VcCard
        }
        Text("Repositorio: $repo", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
            Button(viewModel::pull, enabled = !busy) { Icon(Icons.Default.CloudDownload, null); Text(if (busy) "  Leyendo…" else "  Leer avances") }
            OutlinedButton(onOpenGitHub) { Icon(Icons.Default.CloudUpload, null); Text("  Subir") }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        if (stored == null || bp == null) {
            Text("Aún no has leído avances.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@VcCard
        }
        val r = stored.report
        val p = Progress(bp, r)
        Text("Leído ${DateUtils.getRelativeTimeSpanString(stored.fetchedAt).toString().lowercase()}" + if (r.agent.isNotBlank()) " · informe de ${r.agent}" else "",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (r.summary.isNotBlank()) Text(r.summary, style = MaterialTheme.typography.bodyMedium)
        if (bp.tasks.isNotEmpty()) {
            Text("Tareas hechas: ${p.tasksDone} de ${bp.tasks.size}", style = MaterialTheme.typography.labelLarge)
            LinearProgressIndicator({ p.tasksDone / bp.tasks.size.toFloat() }, Modifier.fillMaxWidth(), color = VcColors.Success)
        }
        r.tests?.let { t ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                Text("Tests (según la IA):", style = MaterialTheme.typography.labelLarge)
                VcChip("${t.passed} ok", VcColors.Success)
                if (t.failed > 0) VcChip("${t.failed} fallan", VcColors.Danger)
            }
            if (t.command.isNotBlank()) Text(t.command, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (r.issues.isNotEmpty()) {
            HorizontalDivider()
            SectionHeader("Problemas reportados")
            r.issues.sortedBy { -it.severity.ordinal }.take(8).forEach { i ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                    Icon(Icons.Default.Warning, null, tint = if (i.severity >= IssueSeverity.HIGH) VcColors.Danger else VcColors.Warning)
                    Column(Modifier.weight(1f)) {
                        Text(i.title, style = MaterialTheme.typography.bodyMedium)
                        val where = listOfNotNull(bp.component(i.componentId)?.name, i.taskId).joinToString(" · ")
                        if (where.isNotBlank()) Text(where, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    VcChip(i.severity.label, if (i.severity >= IssueSeverity.HIGH) VcColors.Danger else VcColors.Warning)
                }
            }
        }
        val unplanned = p.unplannedComponents
        if (unplanned.isNotEmpty()) {
            HorizontalDivider()
            SectionHeader("Piezas que la IA añadió fuera del plano")
            unplanned.forEach { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.bodyMedium)
                        if (c.notes.isNotBlank()) Text(c.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton({ viewModel.accept(c) }) { Text("Aprobar") }
                }
            }
        }
        if (stored.commits.isNotEmpty()) {
            HorizontalDivider()
            SectionHeader("Últimos commits")
            stored.commits.take(5).forEach { c ->
                Column(Modifier.fillMaxWidth().clickable(enabled = c.url.startsWith("https://github.com/")) {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.url)))
                }) {
                    Text(c.message, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${c.author} · ${c.date.take(10)} · ${c.sha.take(7)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
