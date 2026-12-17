package com.vibecodear.planning

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.Decision
import com.vibecodear.blueprint.Priority
import com.vibecodear.blueprint.Progress
import com.vibecodear.blueprint.Requirement
import com.vibecodear.blueprint.RequirementCategory
import com.vibecodear.blueprint.Task
import com.vibecodear.blueprint.WorkStatus
import com.vibecodear.designsystem.ConfirmDialog
import com.vibecodear.designsystem.EmptyState
import com.vibecodear.designsystem.LoadingState
import com.vibecodear.designsystem.SectionHeader
import com.vibecodear.designsystem.VcCard
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcDropdown
import com.vibecodear.designsystem.VcSpacing

internal fun copyText(context: Context, label: String, text: String) {
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, text))
    // Android 13+ shows its own "copied" confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, "Copiado", Toast.LENGTH_SHORT).show()
}

internal fun WorkStatus.chipColor() = when (this) {
    WorkStatus.DONE -> VcColors.Success
    WorkStatus.FAILED -> VcColors.Danger
    WorkStatus.BLOCKED -> VcColors.Warning
    WorkStatus.IN_PROGRESS -> VcColors.Secondary
    WorkStatus.TODO -> VcColors.Muted
}

/** Shows [content] once the project has a blueprint; otherwise points to the Diagrama tab, which creates it. */
@Composable
internal fun PlanGate(viewModel: PlanningViewModel, onOpenDiagram: () -> Unit, content: @Composable (PlanState, Blueprint) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(message) {
        message?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); viewModel.message.value = null }
    }
    val s = state
    when {
        s == null -> LoadingState()
        s.blueprint == null -> EmptyState(Icons.Default.Map, "Aún no hay plano", "Crea el plano en la pestaña Diagrama: de ahí salen los requisitos, las tareas y la seguridad.") {
            Button(onOpenDiagram) { Text("Crear plano") }
        }
        else -> content(s, s.blueprint)
    }
}

private enum class WorkView(val label: String) { TASKS("Tareas"), REQUIREMENTS("Requisitos"), DECISIONS("Decisiones") }

/** Trabajo tab: tasks for the coding agent, requirements and architecture decisions. */
@Composable
fun WorkTab(onOpenDiagram: () -> Unit, viewModel: PlanningViewModel = hiltViewModel()) {
    PlanGate(viewModel, onOpenDiagram) { state, bp ->
        var view by rememberSaveable { mutableStateOf(WorkView.TASKS) }
        Column(Modifier.fillMaxSize()) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = VcSpacing.lg, vertical = VcSpacing.sm)) {
                WorkView.entries.forEachIndexed { i, v ->
                    SegmentedButton(view == v, { view = v }, SegmentedButtonDefaults.itemShape(i, WorkView.entries.size)) { Text(v.label) }
                }
            }
            when (view) {
                WorkView.TASKS -> TasksView(bp, state.progress, viewModel)
                WorkView.REQUIREMENTS -> RequirementsView(bp, viewModel)
                WorkView.DECISIONS -> DecisionsView(bp, viewModel)
            }
        }
    }
}

// ---------------- Tasks ----------------

@Composable
private fun TasksView(bp: Blueprint, progress: Progress?, vm: PlanningViewModel) {
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Task?>(null) }
    LazyColumn(contentPadding = PaddingValues(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        item {
            Text("Cada tarea es una instrucción para la IA. Cópiala en Claude Code o deja que la IA las lea del repo.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm), modifier = Modifier.padding(top = VcSpacing.sm)) {
                Button(vm::generateTasks) { Icon(Icons.Default.AutoFixHigh, null); Text(" Generar del plano") }
                OutlinedButton({ editing = vm.newTask(bp) }) { Icon(Icons.Default.Add, null); Text(" Nueva") }
            }
            if (bp.tasks.isNotEmpty() && progress != null) {
                val done = progress.tasksDone
                Text("Hechas según la IA: $done de ${bp.tasks.size} · aprobadas por ti: ${bp.tasks.count { it.approved }}",
                    style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = VcSpacing.sm))
                LinearProgressIndicator({ done / bp.tasks.size.toFloat() }, Modifier.fillMaxWidth(), color = VcColors.Success)
            }
        }
        if (bp.tasks.isEmpty()) item { EmptyState(Icons.Default.AutoFixHigh, "Sin tareas", "Pulsa «Generar del plano»: creo una tarea por cada pieza y pantalla.") }
        items(bp.tasks, key = { it.id }) { t ->
            val status = progress?.task(t) ?: WorkStatus.TODO
            VcCard(Modifier.fillMaxWidth(), onClick = { open = t.id }) {
                Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                    VcChip(t.code)
                    VcChip(status.label, status.chipColor())
                    if (t.approved) VcChip("Aprobada", VcColors.Success)
                }
                Text(t.title, style = MaterialTheme.typography.titleSmall)
                if (t.description.isNotBlank()) Text(t.description, style = MaterialTheme.typography.bodySmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    open?.let { id -> bp.tasks.firstOrNull { it.id == id } }?.let { t -> TaskSheet(t, bp, progress, vm, onEdit = { editing = t; open = null }) { open = null } }
    editing?.let { t -> TaskEditor(t, bp, onSave = { vm.saveTask(it); editing = null }) { editing = null } }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskSheet(t: Task, bp: Blueprint, progress: Progress?, vm: PlanningViewModel, onEdit: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = VcSpacing.lg, end = VcSpacing.lg, bottom = VcSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
            Text("${t.code} · ${t.title}", style = MaterialTheme.typography.titleMedium)
            if (t.description.isNotBlank()) Text(t.description, style = MaterialTheme.typography.bodyMedium)
            Refs("Piezas", t.componentIds.mapNotNull { bp.component(it)?.name })
            Refs("Pantallas", t.screenIds.mapNotNull { bp.screen(it)?.name })
            Refs("Requisitos", t.requirementIds.mapNotNull { id -> bp.requirements.firstOrNull { it.id == id }?.code })
            Refs("Solo puede tocar", t.allowedPaths)
            if (t.acceptance.isNotEmpty()) {
                SectionHeader("Criterios de aceptación")
                t.acceptance.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
            val report = progress?.taskReport(t)
            SectionHeader("Lo que dice la IA")
            if (report == null) Text("Sin informe todavía.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                VcChip(report.status.label, report.status.chipColor())
                if (report.notes.isNotBlank()) Text(report.notes, style = MaterialTheme.typography.bodySmall)
                if (report.files.isNotEmpty()) Text("Archivos: " + report.files.joinToString(", "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button({ vm.taskPrompt(t)?.let { copyText(context, "Tarea ${t.code}", it) } }, Modifier.fillMaxWidth()) {
                Icon(Icons.Default.ContentCopy, null); Text("  Copiar instrucción para la IA")
            }
            OutlinedButton({ vm.setApproved(t, !t.approved) }, Modifier.fillMaxWidth()) {
                Text(if (t.approved) "Quitar mi aprobación" else "La revisé: aprobar")
            }
            Row {
                TextButton(onEdit) { Text("Editar") }
                TextButton({ confirmDelete = true }) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
            }
        }
    }
    if (confirmDelete) ConfirmDialog("¿Eliminar ${t.code}?", "La tarea desaparece del plano y del repo en la próxima subida.", "Eliminar",
        { confirmDelete = false; vm.deleteTask(t.id); onDismiss() }, { confirmDelete = false })
}

@Composable
private fun Refs(label: String, values: List<String>) {
    if (values.isNotEmpty()) Text("$label: ${values.joinToString(", ")}", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun TaskEditor(t: Task, bp: Blueprint, onSave: (Task) -> Unit, onDismiss: () -> Unit) {
    var title by remember(t.id) { mutableStateOf(t.title) }
    var desc by remember(t.id) { mutableStateOf(t.description) }
    var components by remember(t.id) { mutableStateOf(t.componentIds) }
    var acceptance by remember(t.id) { mutableStateOf(t.acceptance.joinToString("\n")) }
    var paths by remember(t.id) { mutableStateOf(t.allowedPaths.joinToString("\n")) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (t.title.isEmpty()) "Nueva tarea" else t.code) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Título") }, singleLine = true)
                OutlinedTextField(desc, { desc = it.take(2_000) }, Modifier.fillMaxWidth(), label = { Text("Qué debe hacer la IA") }, minLines = 3)
                ComponentPicker(bp, components) { components = it }
                OutlinedTextField(acceptance, { acceptance = it.take(3_000) }, Modifier.fillMaxWidth(), label = { Text("Criterios de aceptación (uno por línea)") }, minLines = 2)
                OutlinedTextField(paths, { paths = it.take(1_000) }, Modifier.fillMaxWidth(), label = { Text("Carpetas que puede tocar (opcional, una por línea)") })
            }
        },
        confirmButton = {
            TextButton({
                onSave(t.copy(title = title.trim(), description = desc.trim(), componentIds = components,
                    acceptance = lines(acceptance), allowedPaths = lines(paths)))
            }, enabled = title.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

internal fun lines(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

@Composable
private fun ComponentPicker(bp: Blueprint, selected: List<String>, onChange: (List<String>) -> Unit) {
    if (bp.components.isEmpty()) return
    Text("Piezas relacionadas", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(VcSpacing.xs)) {
        bp.components.forEach { c ->
            FilterChip(c.id in selected, { onChange(if (c.id in selected) selected - c.id else selected + c.id) }, { Text(c.name) })
        }
    }
}

// ---------------- Requirements ----------------

@Composable
private fun RequirementsView(bp: Blueprint, vm: PlanningViewModel) {
    var editing by remember { mutableStateOf<Requirement?>(null) }
    LazyColumn(contentPadding = PaddingValues(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        item {
            OutlinedButton({ editing = vm.newRequirement(RequirementCategory.FUNCTIONAL, bp) }) { Icon(Icons.Default.Add, null); Text(" Nuevo requisito") }
        }
        RequirementCategory.entries.forEach { cat ->
            val list = bp.requirements.filter { it.category == cat }
            if (list.isNotEmpty()) {
                item { SectionHeader(cat.label) }
                items(list, key = { it.id }) { r ->
                    VcCard(Modifier.fillMaxWidth(), onClick = { editing = r }) {
                        Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.xs)) {
                            VcChip(r.code)
                            VcChip(r.priority.label, if (r.priority == Priority.MUST) VcColors.Primary else VcColors.Muted)
                        }
                        Text(r.title, style = MaterialTheme.typography.titleSmall)
                        val names = r.componentIds.mapNotNull { bp.component(it)?.name }
                        if (names.isNotEmpty()) Text(names.joinToString(", "), style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    editing?.let { r ->
        RequirementEditor(r, bp, onSave = { vm.saveRequirement(it); editing = null },
            onDelete = { vm.deleteRequirement(r.id); editing = null }) { editing = null }
    }
}

@Composable
private fun RequirementEditor(r: Requirement, bp: Blueprint, onSave: (Requirement) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var title by remember(r.id) { mutableStateOf(r.title) }
    var desc by remember(r.id) { mutableStateOf(r.description) }
    var category by remember(r.id) { mutableStateOf(r.category) }
    var priority by remember(r.id) { mutableStateOf(r.priority) }
    var components by remember(r.id) { mutableStateOf(r.componentIds) }
    var acceptance by remember(r.id) { mutableStateOf(r.acceptance.joinToString("\n")) }
    var confirmDelete by remember { mutableStateOf(false) }
    val exists = bp.requirements.any { it.id == r.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (exists) r.code else "Nuevo requisito") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                OutlinedTextField(title, { title = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("¿Qué debe cumplir?") })
                VcDropdown("Tipo", category, RequirementCategory.entries, { it.label }, Modifier.fillMaxWidth()) { category = it }
                VcDropdown("Prioridad", priority, Priority.entries, { it.label }, Modifier.fillMaxWidth()) { priority = it }
                OutlinedTextField(desc, { desc = it.take(2_000) }, Modifier.fillMaxWidth(), label = { Text("Detalle (opcional)") }, minLines = 2)
                ComponentPicker(bp, components) { components = it }
                OutlinedTextField(acceptance, { acceptance = it.take(3_000) }, Modifier.fillMaxWidth(),
                    label = { Text("Cómo se comprueba (uno por línea)") }, minLines = 2)
                if (exists) TextButton({ confirmDelete = true }) { Text("Eliminar requisito", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                onSave(r.copy(title = title.trim(), description = desc.trim(), category = category, priority = priority,
                    componentIds = components, acceptance = lines(acceptance)))
            }, enabled = title.isNotBlank()) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
    if (confirmDelete) ConfirmDialog("¿Eliminar ${r.code}?", "Las tareas dejarán de referenciarlo.", "Eliminar",
        { confirmDelete = false; onDelete() }, { confirmDelete = false })
}

// ---------------- Decisions ----------------

@Composable
private fun DecisionsView(bp: Blueprint, vm: PlanningViewModel) {
    var editing by remember { mutableStateOf<Decision?>(null) }
    LazyColumn(contentPadding = PaddingValues(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        item {
            Text("Decisiones de arquitectura (ADR): qué elegiste y por qué. La IA las respeta.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton({ editing = vm.newDecision(bp) }, Modifier.padding(top = VcSpacing.sm)) { Icon(Icons.Default.Add, null); Text(" Nueva decisión") }
        }
        items(bp.decisions, key = { it.id }) { d ->
            VcCard(Modifier.fillMaxWidth(), onClick = { editing = d }) {
                VcChip(d.code)
                Text(d.title, style = MaterialTheme.typography.titleSmall)
                if (d.decision.isNotBlank()) Text(d.decision, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    editing?.let { d ->
        var title by remember(d.id) { mutableStateOf(d.title) }
        var context by remember(d.id) { mutableStateOf(d.context) }
        var decision by remember(d.id) { mutableStateOf(d.decision) }
        var consequences by remember(d.id) { mutableStateOf(d.consequences) }
        var confirmDelete by remember { mutableStateOf(false) }
        val exists = bp.decisions.any { it.id == d.id }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (exists) d.code else "Nueva decisión") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                    OutlinedTextField(title, { title = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("Título") }, singleLine = true)
                    OutlinedTextField(context, { context = it.take(2_000) }, Modifier.fillMaxWidth(), label = { Text("Contexto: ¿qué problema hay?") }, minLines = 2)
                    OutlinedTextField(decision, { decision = it.take(2_000) }, Modifier.fillMaxWidth(), label = { Text("Decisión") }, minLines = 2)
                    OutlinedTextField(consequences, { consequences = it.take(2_000) }, Modifier.fillMaxWidth(), label = { Text("Consecuencias") }, minLines = 2)
                    if (exists) TextButton({ confirmDelete = true }) { Text("Eliminar decisión", color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton({
                    vm.saveDecision(d.copy(title = title.trim(), context = context.trim(), decision = decision.trim(), consequences = consequences.trim()))
                    editing = null
                }, enabled = title.isNotBlank()) { Text("Guardar") }
            },
            dismissButton = { TextButton({ editing = null }) { Text("Cancelar") } },
        )
        if (confirmDelete) ConfirmDialog("¿Eliminar ${d.code}?", "", "Eliminar",
            { confirmDelete = false; vm.deleteDecision(d.id); editing = null }, { confirmDelete = false })
    }
}
