package com.vibecodear.architecture

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.Component
import com.vibecodear.blueprint.ComponentKind
import com.vibecodear.blueprint.DataEntity
import com.vibecodear.blueprint.EntityField
import com.vibecodear.blueprint.Feature
import com.vibecodear.blueprint.Layer
import com.vibecodear.blueprint.Progress
import com.vibecodear.blueprint.SecurityStatus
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

fun Layer.color(): Color = when (this) {
    Layer.FRONTEND -> VcColors.Primary
    Layer.BACKEND -> Color(0xFF60A5FA)
    Layer.DATA -> VcColors.Success
    Layer.EXTERNAL -> VcColors.Warning
}

fun WorkStatus.color(): Color = when (this) {
    WorkStatus.TODO -> VcColors.Muted
    WorkStatus.IN_PROGRESS -> Color(0xFF60A5FA)
    WorkStatus.DONE -> VcColors.Success
    WorkStatus.BLOCKED -> VcColors.Warning
    WorkStatus.FAILED -> VcColors.Danger
}

fun ComponentKind.icon(): ImageVector = when (this) {
    ComponentKind.CLIENT_APP -> Icons.Default.PhoneAndroid
    ComponentKind.UI_MODULE -> Icons.Default.Dashboard
    ComponentKind.API -> Icons.Default.Api
    ComponentKind.SERVICE -> Icons.Default.Settings
    ComponentKind.AUTH -> Icons.Default.Lock
    ComponentKind.JOB -> Icons.Default.Schedule
    ComponentKind.DATABASE -> Icons.Default.Storage
    ComponentKind.LOCAL_DB -> Icons.Default.SdStorage
    ComponentKind.FILE_STORAGE -> Icons.Default.Folder
    ComponentKind.CACHE -> Icons.Default.Bolt
    ComponentKind.EXTERNAL_API -> Icons.Default.Public
    ComponentKind.AI_SERVICE -> Icons.Default.AutoAwesome
    ComponentKind.PAYMENTS -> Icons.Default.CreditCard
    ComponentKind.NOTIFICATIONS -> Icons.Default.Notifications
    ComponentKind.ANALYTICS -> Icons.Default.Insights
}

private val VERIFIED = setOf(SecurityStatus.PASSED, SecurityStatus.ACCEPTED_WITH_RISK)

/** Shows the wizard while the project has no blueprint, then [content]. */
@Composable
fun BlueprintGate(viewModel: ArchitectureViewModel, content: @Composable (ArchState, Blueprint) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(error) {
        error?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); viewModel.error.value = null }
    }
    val s = state
    when {
        s == null -> LoadingState()
        s.blueprint == null -> StarterWizard(s.defaults) { viewModel.create(it) {} }
        else -> content(s, s.blueprint)
    }
}

/** "¿Qué necesita tu app?": the answers build the first blueprint (diagram, screens, requirements, security). */
@Composable
fun StarterWizard(defaults: Set<Feature>, onCreate: (Set<Feature>) -> Unit) {
    var selected by remember(defaults) { mutableStateOf(defaults) }
    LazyColumn(contentPadding = PaddingValues(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        item {
            Text("¿Qué necesita tu app?", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Marca lo que aplique. Con eso armo el plano: diagrama, pantallas, requisitos y seguridad. Después puedes cambiar todo.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(Feature.entries) { f ->
            val toggle = { selected = if (f in selected) selected - f else selected + f }
            VcCard(Modifier.fillMaxWidth(), onClick = toggle) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(f.label, style = MaterialTheme.typography.titleSmall)
                        Text(f.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(f in selected, { toggle() })
                }
            }
        }
        item {
            Button({ onCreate(selected) }, Modifier.fillMaxWidth().padding(top = VcSpacing.sm)) {
                Icon(Icons.Default.AutoFixHigh, null); Text("  Crear plano")
            }
        }
    }
}

private enum class DiagramView(val label: String) { COMPONENTS("Componentes"), SCREENS("Pantallas"), DATA("Datos") }

/** Diagrama tab: the architecture (editable), the screen flow and the data model. */
@Composable
fun DiagramTab(onOpenScreen: () -> Unit, viewModel: ArchitectureViewModel = hiltViewModel()) {
    BlueprintGate(viewModel) { state, bp ->
        var view by rememberSaveable { mutableStateOf(DiagramView.COMPONENTS) }
        Column(Modifier.fillMaxSize()) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = VcSpacing.lg, vertical = VcSpacing.sm)) {
                DiagramView.entries.forEachIndexed { i, v ->
                    SegmentedButton(view == v, { view = v }, SegmentedButtonDefaults.itemShape(i, DiagramView.entries.size)) { Text(v.label) }
                }
            }
            when (view) {
                DiagramView.COMPONENTS -> ComponentsView(bp, state.progress, viewModel)
                DiagramView.SCREENS -> ScreenFlowView(bp) { id -> viewModel.selectedScreen.value = id; onOpenScreen() }
                DiagramView.DATA -> DataView(bp, viewModel)
            }
        }
    }
}

@Composable
private fun ComponentsView(bp: Blueprint, progress: Progress?, vm: ArchitectureViewModel) {
    var filter by rememberSaveable { mutableStateOf<Layer?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = VcSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm), verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterChip(filter == null, { filter = null }, { Text("Todo") })
            Layer.entries.forEach { l ->
                FilterChip(filter == l, { filter = if (filter == l) null else l }, { Text(l.label) },
                    leadingIcon = { Box(Modifier.size(10.dp).background(l.color(), CircleShape)) })
            }
        }
        Row(Modifier.padding(horizontal = VcSpacing.lg), horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
            Button({ adding = true }) { Icon(Icons.Default.Add, null); Text(" Añadir pieza") }
            OutlinedButton(vm::arrange) { Text("Ordenar") }
        }
        Text("Arrastra las piezas · toca una para editarla · 🛡 seguridad por verificar · ⚠ problemas de la IA",
            Modifier.padding(horizontal = VcSpacing.lg, vertical = VcSpacing.xs), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        val visible = bp.components.filter { filter == null || it.kind.layer == filter }
        val ids = visible.map { it.id }.toSet()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (bp.components.isEmpty()) {
                EmptyState(Icons.Default.ViewQuilt, "Diagrama vacío", "Añade las piezas de tu app: la app, la API, la base de datos… y conéctalas.")
            } else {
                DiagramCanvas(
                    nodes = visible.map { DiagramNode(it.id, it.x, it.y) },
                    edges = bp.connections.filter { it.from in ids && it.to in ids }.map { DiagramEdge(it.from, it.to, it.label) },
                    modifier = Modifier.fillMaxSize(),
                    description = "Diagrama de arquitectura con ${visible.size} piezas",
                    onMoved = vm::moveComponent,
                ) { id ->
                    val c = bp.component(id) ?: return@DiagramCanvas
                    ComponentNode(
                        c, progress?.component(id),
                        pendingSecurity = bp.security.count { id in it.componentIds && it.status !in VERIFIED },
                        issues = progress?.issues(id)?.size ?: 0,
                        selected = selected == id,
                    ) { selected = id }
                }
            }
        }
    }
    selected?.let { bp.component(it) }?.let { c -> ComponentInspector(c, bp, progress, vm) { selected = null } }
    if (adding) AddComponentSheet({ adding = false }) { kind -> selected = vm.addComponent(kind); adding = false }
}

@Composable
private fun ComponentNode(c: Component, status: WorkStatus?, pendingSecurity: Int, issues: Int, selected: Boolean, onClick: () -> Unit) {
    val color = c.kind.layer.color()
    Surface(
        onClick = onClick, modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else color.copy(alpha = 0.7f)),
    ) {
        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(c.kind.icon(), null, Modifier.size(18.dp), tint = color)
                Spacer(Modifier.width(6.dp))
                Text(c.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(c.technology.ifBlank { if (c.name == c.kind.label) c.kind.layer.label else c.kind.label }, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                status?.let { VcChip(it.label, it.color()) }
                if (issues > 0) VcChip("⚠ $issues", VcColors.Danger)
                if (pendingSecurity > 0) VcChip("🛡 $pendingSecurity", VcColors.Warning)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddComponentSheet(onDismiss: () -> Unit, onPick: (ComponentKind) -> Unit) {
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(contentPadding = PaddingValues(start = VcSpacing.lg, end = VcSpacing.lg, bottom = VcSpacing.xl)) {
            item { Text("¿Qué pieza quieres añadir?", style = MaterialTheme.typography.titleMedium) }
            Layer.entries.forEach { layer ->
                item { SectionHeader(layer.label) }
                items(ComponentKind.entries.filter { it.layer == layer }) { k ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(k) }.padding(vertical = VcSpacing.sm),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VcSpacing.md),
                    ) {
                        Icon(k.icon(), null, tint = layer.color())
                        Column {
                            Text(k.label, style = MaterialTheme.typography.bodyLarge)
                            Text(k.help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComponentInspector(c: Component, bp: Blueprint, progress: Progress?, vm: ArchitectureViewModel, onDismiss: () -> Unit) {
    var name by remember(c.id) { mutableStateOf(c.name) }
    var tech by remember(c.id) { mutableStateOf(c.technology) }
    var desc by remember(c.id) { mutableStateOf(c.description) }
    var kind by remember(c.id) { mutableStateOf(c.kind) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun close() {
        val edited = c.copy(name = name.trim().ifBlank { c.name }, technology = tech.trim(), description = desc.trim(), kind = kind)
        if (edited != c) vm.updateComponent(edited)
        onDismiss()
    }
    ModalBottomSheet(::close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = VcSpacing.lg, end = VcSpacing.lg, bottom = VcSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(VcSpacing.sm),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(kind.icon(), null, tint = kind.layer.color())
                Text("  Pieza del plano", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(::close) { Text("Listo") }
            }
            OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
            VcDropdown("Tipo", kind, ComponentKind.entries, { "${it.label} · ${it.layer.label}" }, Modifier.fillMaxWidth()) { kind = it }
            Text("¿Qué es esto? ${kind.help}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(tech, { tech = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Tecnología (opcional)") },
                placeholder = { Text("Ej: Ktor, PostgreSQL, React") }, singleLine = true)
            OutlinedTextField(desc, { desc = it.take(500) }, Modifier.fillMaxWidth(), label = { Text("¿Qué hace?") }, minLines = 2)

            SectionHeader("Conexiones")
            val related = bp.connections.filter { it.from == c.id || it.to == c.id }
            if (related.isEmpty()) Text("Sin conexiones todavía.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            related.forEach { con ->
                val outgoing = con.from == c.id
                val other = bp.component(if (outgoing) con.to else con.from)?.name ?: "?"
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text((if (outgoing) "→ $other" else "← $other") + if (con.label.isNotBlank()) " · ${con.label}" else "",
                        Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    IconButton({ vm.disconnect(con.id) }) { Icon(Icons.Default.Close, "Quitar conexión con $other") }
                }
            }
            ConnectRow(bp.components.filter { it.id != c.id }) { to, label -> vm.connect(c.id, to, label) }

            val status = progress?.component(c.id)
            val agent = progress?.report?.components?.firstOrNull { it.id == c.id }
            val issues = progress?.issues(c.id).orEmpty()
            if (status != null || agent != null || issues.isNotEmpty()) {
                SectionHeader("Lo que hizo la IA")
                status?.let { VcChip(it.label, it.color()) }
                agent?.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                agent?.files?.takeIf { it.isNotEmpty() }?.let { files ->
                    Text("Archivos: " + files.take(10).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                issues.forEach { Text("⚠ ${it.title} (${it.severity.label})", style = MaterialTheme.typography.bodySmall, color = VcColors.Danger) }
            }

            val controls = bp.security.filter { c.id in it.componentIds }
            if (controls.isNotEmpty()) {
                SectionHeader("Seguridad de esta pieza")
                controls.forEach { sc ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sc.title, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                        VcChip(sc.status.label, if (sc.status in VERIFIED) VcColors.Success else VcColors.Warning)
                    }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = VcSpacing.sm))
            TextButton({ confirmDelete = true }) { Text("Eliminar pieza", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirmDelete) ConfirmDialog(
        "¿Eliminar «${c.name}»?", "También se quitan sus conexiones y las referencias en pantallas y tareas. Puedes recuperarlo desde el historial.",
        "Eliminar", { confirmDelete = false; vm.deleteComponent(c.id); onDismiss() }, { confirmDelete = false },
    )
}

@Composable
private fun ConnectRow(others: List<Component>, onConnect: (String, String) -> Unit) {
    var target by remember { mutableStateOf<Component?>(null) }
    var label by remember { mutableStateOf("") }
    VcDropdown("Conectar con…", target, listOf<Component?>(null) + others, { it?.name ?: "Elige una pieza" }, Modifier.fillMaxWidth()) { target = it }
    if (target != null) {
        OutlinedTextField(label, { label = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("¿Qué envía? (opcional)") },
            placeholder = { Text("Ej: pedidos, inicia sesión") }, singleLine = true)
        OutlinedButton({ onConnect(target!!.id, label); target = null; label = "" }) { Text("Conectar") }
    }
}

/** Screens as boxes, navigation as arrows, backend calls as dashed lines. Derived, read-only. */
@Composable
private fun ScreenFlowView(bp: Blueprint, onOpen: (String) -> Unit) {
    if (bp.screens.isEmpty()) {
        EmptyState(Icons.Default.Smartphone, "Sin pantallas", "Diseña tus pantallas en la pestaña Pantallas y aquí verás cómo se conectan.")
        return
    }
    val cols = 2
    val called = bp.screens.flatMap { s -> s.elements.mapNotNull { it.calls } }.distinct().mapNotNull { bp.component(it) }
    val nodes = bp.screens.mapIndexed { i, s -> DiagramNode(s.id, (i % cols) * 250f, (i / cols) * 150f, 200f, 80f) } +
        called.mapIndexed { j, c -> DiagramNode(c.id, cols * 250f + 60f, j * 120f, 180f, 72f) }
    val edges = bp.screens.flatMap { s ->
        s.elements.flatMap { el ->
            listOfNotNull(
                el.navigateTo?.let { Triple(s.id, it, false) to el.label },
                el.calls?.let { Triple(s.id, it, true) to el.label },
            )
        }
    }.groupBy({ it.first }, { it.second }).map { (k, labels) ->
        DiagramEdge(k.first, k.second, labels.distinct().joinToString(", ").take(40), dashed = k.third, color = if (k.third) Layer.BACKEND.color() else null)
    }
    Column(Modifier.fillMaxSize()) {
        Text("Flechas: a qué pantalla lleva cada botón · Discontinua: qué parte del backend usa. Toca una pantalla para diseñarla.",
            Modifier.padding(horizontal = VcSpacing.lg), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        DiagramCanvas(nodes, edges, Modifier.weight(1f).fillMaxWidth(), "Flujo de pantallas") { id ->
            val s = bp.screen(id)
            val c = bp.component(id)
            Surface(
                onClick = { if (s != null) onOpen(id) }, modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, (c?.kind?.layer ?: Layer.FRONTEND).color().copy(alpha = 0.7f)),
            ) {
                Column(Modifier.padding(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(c?.kind?.icon() ?: Icons.Default.Smartphone, null, Modifier.size(18.dp), tint = (c?.kind?.layer ?: Layer.FRONTEND).color())
                        Text("  " + (s?.name ?: c?.name.orEmpty()), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(if (s != null) "${s.elements.size} elementos" else c?.kind?.label.orEmpty(),
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private val FIELD_TYPES = listOf("texto", "número", "decimal", "sí/no", "fecha", "fecha y hora", "id", "correo", "archivo", "lista")
private const val MAX_SHOWN_FIELDS = 8

private fun entityHeight(e: DataEntity) = 44f + minOf(e.fields.size, MAX_SHOWN_FIELDS + 1) * 18f + 10f

/** Data model: entities with their fields; arrows are relations between them. */
@Composable
private fun DataView(bp: Blueprint, vm: ArchitectureViewModel) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    val cols = 2
    val nodes = buildList {
        var y = 0f
        bp.entities.chunked(cols).forEach { row ->
            row.forEachIndexed { i, e -> add(DiagramNode(e.id, i * 270f, y, 220f, entityHeight(e))) }
            y += row.maxOf { entityHeight(it) } + 50f
        }
    }
    val edges = bp.entities.flatMap { e -> e.fields.mapNotNull { f -> f.references?.let { DiagramEdge(e.id, it, f.name) } } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = VcSpacing.lg), verticalAlignment = Alignment.CenterVertically) {
            Text("Qué datos guarda tu app. 🔒 = dato sensible.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button({ editing = vm.addEntity() }) { Icon(Icons.Default.Add, null); Text(" Entidad") }
        }
        if (bp.entities.isEmpty()) {
            EmptyState(Icons.Default.TableChart, "Sin datos definidos", "Añade las cosas que guarda tu app: Usuario, Pedido, Producto…")
        } else {
            DiagramCanvas(nodes, edges, Modifier.weight(1f).fillMaxWidth(), "Modelo de datos") { id ->
                val e = bp.entities.firstOrNull { it.id == id } ?: return@DiagramCanvas
                Surface(
                    onClick = { editing = id }, modifier = Modifier.fillMaxSize(), shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh, border = BorderStroke(1.dp, Layer.DATA.color().copy(alpha = 0.7f)),
                ) {
                    Column(Modifier.padding(10.dp)) {
                        Text(e.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        e.fields.take(MAX_SHOWN_FIELDS).forEach { f ->
                            Row {
                                Text((if (f.sensitive) "🔒 " else "") + f.name + if (f.required) "" else "?", Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(f.type, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (e.fields.size > MAX_SHOWN_FIELDS) Text("+${e.fields.size - MAX_SHOWN_FIELDS} más", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
    editing?.let { id -> bp.entities.firstOrNull { it.id == id } }?.let { e ->
        EntityEditor(e, bp, onSave = { vm.updateEntity(it); editing = null }, onDelete = { vm.deleteEntity(e.id); editing = null }) { editing = null }
    }
}

@Composable
private fun EntityEditor(e: DataEntity, bp: Blueprint, onSave: (DataEntity) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember(e.id) { mutableStateOf(e.name) }
    var desc by remember(e.id) { mutableStateOf(e.description) }
    var store by remember(e.id) { mutableStateOf(e.componentId) }
    val fields = remember(e.id) { mutableStateListOf(*e.fields.toTypedArray()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val stores = listOf<String?>(null) + bp.components.filter { it.kind.layer == Layer.DATA }.map { it.id }
    val others = listOf<String?>(null) + bp.entities.filter { it.id != e.id }.map { it.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Entidad de datos") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
                OutlinedTextField(desc, { desc = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("Descripción") })
                VcDropdown("Se guarda en", store, stores, { id -> bp.component(id)?.name ?: "Sin asignar" }, Modifier.fillMaxWidth()) { store = it }
                SectionHeader("Campos")
                fields.forEachIndexed { i, f ->
                    Surface(shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                        Column(Modifier.padding(VcSpacing.sm)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(f.name, { fields[i] = f.copy(name = it.take(40)) }, Modifier.weight(1f), label = { Text("Campo") }, singleLine = true)
                                IconButton({ fields.removeAt(i) }) { Icon(Icons.Default.Close, "Quitar campo ${f.name}") }
                            }
                            VcDropdown("Tipo", f.type, (FIELD_TYPES + f.type).distinct(), { it }, Modifier.fillMaxWidth()) { fields[i] = f.copy(type = it) }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(f.required, { fields[i] = f.copy(required = it) }); Text("Obligatorio", style = MaterialTheme.typography.bodySmall)
                                Checkbox(f.sensitive, { fields[i] = f.copy(sensitive = it) }); Text("Sensible", style = MaterialTheme.typography.bodySmall)
                            }
                            if (others.size > 1) VcDropdown("Relación con", f.references, others,
                                { id -> bp.entities.firstOrNull { it.id == id }?.name ?: "Ninguna" }, Modifier.fillMaxWidth()) { fields[i] = f.copy(references = it) }
                        }
                    }
                }
                TextButton({ fields += EntityField("campo${fields.size + 1}") }) { Icon(Icons.Default.Add, null); Text(" Añadir campo") }
                TextButton({ confirmDelete = true }) { Text("Eliminar entidad", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                onSave(e.copy(
                    name = name.trim().ifBlank { e.name }, description = desc.trim(), componentId = store,
                    fields = fields.map { it.copy(name = it.name.trim()) }.filter { it.name.isNotEmpty() }.distinctBy { it.name },
                ))
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
    if (confirmDelete) ConfirmDialog("¿Eliminar «${e.name}»?", "Se quitan sus campos y relaciones.", "Eliminar",
        { confirmDelete = false; onDelete() }, { confirmDelete = false })
}
