package com.vibecodear.projects.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibecodear.designsystem.ConfirmDialog
import com.vibecodear.designsystem.EmptyState
import com.vibecodear.designsystem.LoadingState
import com.vibecodear.designsystem.SectionHeader
import com.vibecodear.designsystem.VcCard
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcSpacing
import com.vibecodear.projects.domain.DraftError
import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectStatus
import com.vibecodear.projects.domain.ProjectType

// ---------- Dashboard ----------

@Composable
fun DashboardScreen(onOpenProject: (String) -> Unit, onCreateProject: () -> Unit, onSeeAll: () -> Unit, viewModel: DashboardViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val stats = state.stats
    Scaffold(
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onCreateProject, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Nuevo proyecto") })
        },
    ) { padding ->
        if (state.loading || stats == null) return@Scaffold LoadingState(Modifier.padding(padding))
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(VcSpacing.lg, VcSpacing.lg, VcSpacing.lg, 96.dp),
            verticalArrangement = Arrangement.spacedBy(VcSpacing.md),
        ) {
            item {
                Text("Vibecodear", style = MaterialTheme.typography.headlineMedium)
                Text("Centro de control de ingeniería con IA", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.md)) {
                    StatCard("Activos", stats.active.toString(), Modifier.weight(1f))
                    StatCard("En desarrollo", (stats.byStatus[ProjectStatus.IN_DEVELOPMENT] ?: 0).toString(), Modifier.weight(1f))
                    StatCard("Archivados", stats.archived.toString(), Modifier.weight(1f))
                }
            }
            if (stats.byStatus.isNotEmpty()) item {
                VcCard {
                    Text("Proyectos por estado", style = MaterialTheme.typography.titleSmall)
                    ProjectStatus.entries.forEach { s ->
                        val n = stats.byStatus[s] ?: 0
                        if (n > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            StatusChip(s); Text(n.toString())
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("Proyectos recientes")
                    if (stats.recent.isNotEmpty()) androidx.compose.material3.TextButton(onSeeAll) { Text("Ver todos") }
                }
            }
            if (stats.recent.isEmpty()) item {
                EmptyState(Icons.Default.FolderOpen, "Aún no hay proyectos", "Crea tu primer proyecto para definir objetivos, tecnologías y restricciones.")
            }
            items(stats.recent, key = { it.id }) { ProjectRow(it) { onOpenProject(it.id) } }
            item {
                Text(
                    "Salud del proyecto, arquitectura y seguridad aparecerán aquí cuando esos módulos estén disponibles.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: String, modifier: Modifier = Modifier) {
    VcCard(modifier) {
        Text(value, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---------- List ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectListScreen(onOpenProject: (String) -> Unit, onCreateProject: () -> Unit, viewModel: ProjectListViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { TopAppBar(title = { Text("Proyectos") }) },
        floatingActionButton = {
            ExtendedFloatingActionButton(onClick = onCreateProject, icon = { Icon(Icons.Default.Add, null) }, text = { Text("Nuevo") })
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            FilterChip(
                selected = state.showArchived,
                onClick = { viewModel.setShowArchived(!state.showArchived) },
                label = { Text("Mostrar archivados") },
                modifier = Modifier.padding(horizontal = VcSpacing.lg),
            )
            when {
                state.loading -> LoadingState()
                state.projects.isEmpty() -> EmptyState(
                    Icons.Default.FolderOpen, "Sin proyectos", "Los proyectos que crees aparecerán aquí.",
                    action = { Button(onCreateProject) { Text("Crear proyecto") } },
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(VcSpacing.lg, VcSpacing.sm, VcSpacing.lg, 96.dp),
                    verticalArrangement = Arrangement.spacedBy(VcSpacing.md),
                ) {
                    items(state.projects, key = { it.id }) { ProjectRow(it) { onOpenProject(it.id) } }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectRow(project: Project, onClick: () -> Unit) {
    VcCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(project.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (project.archived) VcChip("Archivado", MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (project.description.isNotEmpty()) {
            Text(project.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm), verticalArrangement = Arrangement.spacedBy(VcSpacing.xs)) {
            VcChip(project.type.label, MaterialTheme.colorScheme.primary)
            StatusChip(project.status)
        }
        Text("Actualizado ${relative(project.updatedAt)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun StatusChip(status: ProjectStatus) {
    val color = when (status) {
        ProjectStatus.RELEASED -> VcColors.Success
        ProjectStatus.PAUSED -> VcColors.Warning
        ProjectStatus.IN_DEVELOPMENT, ProjectStatus.TESTING -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.secondary
    }
    VcChip(status.label, color)
}

private fun relative(time: Long): String = DateUtils.getRelativeTimeSpanString(time).toString().lowercase()

// ---------- Detail ----------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProjectDetailScreen(
    onBack: () -> Unit,
    onEdit: (String) -> Unit,
    onOpenProject: (String) -> Unit,
    onOpenGitHub: (String) -> Unit,
    exportActions: @Composable (Project) -> Unit,
    viewModel: ProjectDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var menuOpen by remember { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.eventFlow.collect { e ->
            when (e) {
                is DetailEvent.Duplicated -> onOpenProject(e.newId)
                DetailEvent.Deleted -> onBack()
                is DetailEvent.Error -> snackbar.showSnackbar(e.message)
            }
        }
    }

    val project = state.project
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text(project?.name ?: "", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    if (project != null) {
                        IconButton({ onEdit(project.id) }) { Icon(Icons.Default.Edit, "Editar") }
                        IconButton({ menuOpen = true }) { Icon(Icons.Default.MoreVert, "Más acciones") }
                        DropdownMenu(menuOpen, { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Duplicar") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                                onClick = { menuOpen = false; viewModel.duplicate() },
                            )
                            DropdownMenuItem(
                                text = { Text(if (project.archived) "Desarchivar" else "Archivar") },
                                leadingIcon = { Icon(if (project.archived) Icons.Default.Unarchive else Icons.Default.Archive, null) },
                                onClick = { menuOpen = false; viewModel.setArchived(!project.archived) },
                            )
                            DropdownMenuItem(
                                text = { Text("Eliminar", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { menuOpen = false; confirmDelete = true },
                            )
                        }
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.loading -> LoadingState(Modifier.padding(padding))
            project == null -> EmptyState(Icons.Default.FolderOpen, "Proyecto no encontrado", "Puede haber sido eliminado.", Modifier.padding(padding))
            else -> Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(VcSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(VcSpacing.md),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                    VcChip(project.type.label, MaterialTheme.colorScheme.primary)
                    StatusChip(project.status)
                    if (project.archived) VcChip("Archivado", MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button({ onOpenGitHub(project.id) }, Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.CloudUpload, null)
                    Text("  Subir a GitHub para la IA")
                }
                Field("Descripción", project.description)
                Field("Objetivos", project.objectives)
                Field("Usuarios objetivo", project.targetUsers)
                Field("Restricciones técnicas", project.constraints)
                SectionHeader("Tecnologías")
                if (project.technologies.isEmpty()) Text("Sin definir", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else FlowRow(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm), verticalArrangement = Arrangement.spacedBy(VcSpacing.xs)) {
                    project.technologies.forEach { VcChip(it) }
                }
                SectionHeader("Exportar")
                exportActions(project)
                SectionHeader("Metadatos")
                Text("ID: ${project.id}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Creado ${relative(project.createdAt)} · Actualizado ${relative(project.updatedAt)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (confirmDelete && project != null) {
        ConfirmDialog(
            title = "¿Eliminar proyecto?",
            message = "\"${project.name}\" se eliminará de forma permanente. Esta acción no se puede deshacer. Si solo quieres ocultarlo, archívalo.",
            confirmLabel = "Eliminar",
            onConfirm = { confirmDelete = false; viewModel.delete() },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun Field(label: String, value: String) {
    SectionHeader(label)
    Text(value.ifEmpty { "Sin definir" }, color = if (value.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
}

// ---------- Editor ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectEditorScreen(onBack: () -> Unit, onSaved: (String) -> Unit, viewModel: ProjectEditorViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.savedProjectId) { state.savedProjectId?.let(onSaved) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isNew) "Nuevo proyecto" else "Editar proyecto") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    Button(onClick = viewModel::save, enabled = !state.saving && !state.loading, modifier = Modifier.testTag("save")) { Text("Guardar") }
                    Spacer(Modifier.width(VcSpacing.sm))
                },
            )
        },
    ) { padding ->
        if (state.loading) return@Scaffold LoadingState(Modifier.padding(padding))
        val d = state.draft
        Column(
            Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(VcSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(VcSpacing.md),
        ) {
            state.failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val nameError = state.errors.firstOrNull { it == DraftError.NameRequired || it == DraftError.NameTooLong }
            OutlinedTextField(
                d.name, { v -> viewModel.edit { it.copy(name = v) } },
                label = { Text("Nombre *") }, singleLine = true, isError = nameError != null,
                supportingText = nameError?.let { { Text(it.message) } },
                modifier = Modifier.fillMaxWidth().testTag("name"),
            )
            OutlinedTextField(d.description, { v -> viewModel.edit { it.copy(description = v) } }, label = { Text("Descripción") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            EnumDropdown("Tipo de proyecto", d.type, ProjectType.entries, { it.label }) { v -> viewModel.edit { it.copy(type = v) } }
            EnumDropdown("Estado", d.status, ProjectStatus.entries, { it.label }) { v -> viewModel.edit { it.copy(status = v) } }
            OutlinedTextField(d.objectives, { v -> viewModel.edit { it.copy(objectives = v) } }, label = { Text("Objetivos") }, minLines = 3, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(d.targetUsers, { v -> viewModel.edit { it.copy(targetUsers = v) } }, label = { Text("Usuarios objetivo") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(d.constraints, { v -> viewModel.edit { it.copy(constraints = v) } }, label = { Text("Restricciones técnicas") }, minLines = 2, modifier = Modifier.fillMaxWidth())
            val techError = state.errors.firstOrNull { it == DraftError.TooManyTechnologies }
            OutlinedTextField(
                state.technologiesText, viewModel::setTechnologiesText,
                label = { Text("Tecnologías") }, isError = techError != null,
                supportingText = { Text(techError?.message ?: "Separadas por comas: Kotlin, Room, Compose") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> EnumDropdown(label: String, value: T, options: List<T>, text: (T) -> String, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            text(value), {}, readOnly = true, label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            options.forEach { o -> DropdownMenuItem(text = { Text(text(o)) }, onClick = { onSelect(o); expanded = false }) }
        }
    }
}
