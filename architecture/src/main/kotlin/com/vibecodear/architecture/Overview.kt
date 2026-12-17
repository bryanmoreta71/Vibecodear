package com.vibecodear.architecture

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vibecodear.blueprint.BlueprintDiff
import com.vibecodear.blueprint.BlueprintRepository
import com.vibecodear.blueprint.BlueprintVersion
import com.vibecodear.blueprint.Progress
import com.vibecodear.designsystem.ConfirmDialog
import com.vibecodear.designsystem.SectionHeader
import com.vibecodear.designsystem.VcCard
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcSpacing
import com.vibecodear.projects.domain.ProjectRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private fun ago(t: Long) = DateUtils.getRelativeTimeSpanString(t).toString().lowercase()

@HiltViewModel
class HistoryViewModel @Inject constructor(savedStateHandle: SavedStateHandle, private val repo: BlueprintRepository) : ViewModel() {
    private val projectId: String = checkNotNull(savedStateHandle["projectId"])
    val current = repo.observe(projectId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val versions = repo.observeVersions(projectId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val audit = repo.observeAudit(projectId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun snapshot(label: String) = viewModelScope.launch {
        repo.snapshot(projectId, label.trim().ifBlank { "Versión guardada" }.take(80))
        repo.log(projectId, "VERSION", "Versión guardada: ${label.trim()}")
    }

    fun restore(v: BlueprintVersion) = viewModelScope.launch { repo.restore(projectId, v.id) }
}

/** Summary card: saved versions of the blueprint (with what changed since) and the activity log. */
@Composable
fun HistoryCard(viewModel: HistoryViewModel = hiltViewModel()) {
    val current by viewModel.current.collectAsStateWithLifecycle()
    val versions by viewModel.versions.collectAsStateWithLifecycle()
    val audit by viewModel.audit.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<BlueprintVersion?>(null) }
    var showAll by remember { mutableStateOf(false) }

    VcCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Historial", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (current != null) OutlinedButton({ saving = true }) { Text("Guardar versión") }
        }
        if (versions.isEmpty()) Text("Cada subida a GitHub guarda una versión del plano. También puedes guardar una a mano.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        versions.take(if (showAll) 50 else 4).forEach { v ->
            Column(Modifier.fillMaxWidth().clickable { open = v }.padding(vertical = VcSpacing.xs)) {
                Text(v.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val changes = current?.let { BlueprintDiff.describe(v.blueprint, it).size } ?: 0
                Text(ago(v.createdAt) + if (changes > 0) " · $changes cambios desde entonces" else " · igual que ahora",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (audit.isNotEmpty()) {
            HorizontalDivider()
            SectionHeader("Actividad")
            audit.take(if (showAll) 200 else 6).forEach { e ->
                Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                    Text(e.message, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                    Text(ago(e.at), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (versions.size > 4 || audit.size > 6) TextButton({ showAll = !showAll }) { Text(if (showAll) "Ver menos" else "Ver todo") }
    }

    if (saving) {
        var label by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text("Guardar versión del plano") },
            text = { OutlinedTextField(label, { label = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Nombre (ej: antes de cambiar pagos)") }, singleLine = true) },
            confirmButton = { TextButton({ viewModel.snapshot(label); saving = false }) { Text("Guardar") } },
            dismissButton = { TextButton({ saving = false }) { Text("Cancelar") } },
        )
    }
    open?.let { v -> VersionDialog(v, current?.let { BlueprintDiff.describe(v.blueprint, it) }.orEmpty(), { viewModel.restore(v); open = null }) { open = null } }
}

@Composable
private fun VersionDialog(v: BlueprintVersion, changes: List<String>, onRestore: () -> Unit, onDismiss: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(v.label) },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(VcSpacing.xs)) {
                Text("Guardada ${ago(v.createdAt)}. Cambios de entonces a ahora:", style = MaterialTheme.typography.bodySmall)
                if (changes.isEmpty()) Text("Ninguno.", style = MaterialTheme.typography.bodySmall)
                changes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { if (changes.isNotEmpty()) TextButton({ confirm = true }) { Text("Restaurar esta versión") } },
        dismissButton = { TextButton(onDismiss) { Text("Cerrar") } },
    )
    if (confirm) ConfirmDialog("¿Restaurar «${v.label}»?", "El plano actual se guarda antes como versión, así puedes deshacerlo.", "Restaurar",
        { confirm = false; onRestore() }, { confirm = false }, destructive = false)
}

data class HealthRow(
    val projectId: String, val name: String, val tasksDone: Int, val tasks: Int,
    val verified: Int, val controls: Int, val issues: Int, val lastRead: Long?,
)

@HiltViewModel
class HealthViewModel @Inject constructor(projects: ProjectRepository, repo: BlueprintRepository) : ViewModel() {
    val rows = combine(projects.observeProjects(false), repo.observeAll(), repo.observeAllReports()) { ps, bps, reports ->
        ps.mapNotNull { p ->
            val bp = bps[p.id] ?: return@mapNotNull null
            val stored = reports[p.id]
            val pr = Progress(bp, stored?.report)
            HealthRow(p.id, p.name, pr.tasksDone, bp.tasks.size, pr.securityVerified, bp.security.size, pr.openIssues, stored?.fetchedAt)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

/** Dashboard section: progress, security and problems of each project that has a blueprint. */
@Composable
fun HealthOverview(onOpenProject: (String) -> Unit, viewModel: HealthViewModel = hiltViewModel()) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        SectionHeader("Salud de los proyectos")
        rows.forEach { r ->
            VcCard(Modifier.fillMaxWidth(), onClick = { onOpenProject(r.projectId) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (r.issues > 0) VcChip("⚠ ${r.issues}", VcColors.Danger)
                }
                Bar("Tareas hechas", r.tasksDone, r.tasks, VcColors.Success)
                Bar("Seguridad verificada", r.verified, r.controls, VcColors.Primary)
                Text(r.lastRead?.let { "Avances de la IA leídos ${ago(it)}" } ?: "Sin avances de la IA todavía",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Bar(label: String, done: Int, total: Int, color: androidx.compose.ui.graphics.Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.45f))
        LinearProgressIndicator({ if (total == 0) 0f else done / total.toFloat() }, Modifier.weight(0.4f), color = color)
        Text("$done/$total", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(0.15f))
    }
}
