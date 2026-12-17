package com.vibecodear.architecture

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.ElementType
import com.vibecodear.blueprint.Layer
import com.vibecodear.blueprint.Screen
import com.vibecodear.blueprint.UiElement
import com.vibecodear.designsystem.ConfirmDialog
import com.vibecodear.designsystem.EmptyState
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcDropdown
import com.vibecodear.designsystem.VcSpacing

private val NEEDS_ACTION = setOf(ElementType.BUTTON, ElementType.LINK, ElementType.TOGGLE)

/**
 * Optional screen designer: what the user sees on each screen and what every element does
 * (which screen it opens, which backend piece it uses). Saved in the blueprint → screens.json for the agent.
 */
@Composable
fun ScreensTab(viewModel: ArchitectureViewModel = hiltViewModel()) {
    BlueprintGate(viewModel) { _, bp ->
        val selectedId by viewModel.selectedScreen.collectAsStateWithLifecycle()
        val screen = bp.screen(selectedId) ?: bp.screens.firstOrNull()
        var editingElement by remember { mutableStateOf<String?>(null) }
        var editingScreen by remember { mutableStateOf(false) }

        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = VcSpacing.lg, vertical = VcSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm),
            ) {
                bp.screens.forEach { s -> FilterChip(s.id == screen?.id, { viewModel.selectedScreen.value = s.id }, { Text(s.name) }) }
                AssistChip({ viewModel.selectedScreen.value = viewModel.addScreen() }, { Text("Nueva") }, leadingIcon = { Icon(Icons.Default.Add, null) })
            }
            if (screen == null) {
                EmptyState(
                    Icons.Default.Smartphone, "Sin pantallas",
                    "Diseña lo que verá el usuario y di qué hace cada botón. Es opcional: también puedes guiarte solo por el diagrama.",
                ) { Button({ viewModel.selectedScreen.value = viewModel.addScreen() }) { Text("Crear primera pantalla") } }
            } else {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = VcSpacing.lg),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(VcSpacing.md),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(screen.name, style = MaterialTheme.typography.titleLarge)
                            if (screen.description.isNotBlank()) Text(screen.description, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton({ editingScreen = true }) { Icon(Icons.Default.Edit, "Editar pantalla") }
                    }
                    Text("Toca un elemento para decir qué hace, a qué pantalla lleva y qué parte del backend usa.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PhoneFrame {
                        if (screen.elements.isEmpty()) Text("Pantalla vacía", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        screen.elements.forEach { el -> ElementPreview(el, bp) { editingElement = el.id } }
                    }
                    AddElementButton { type -> editingElement = viewModel.addElement(screen.id, type) }
                    Spacer(Modifier.height(VcSpacing.xl))
                }
            }
        }

        if (screen != null) {
            editingElement?.let { id -> screen.elements.firstOrNull { it.id == id } }?.let { el ->
                ElementEditor(
                    el, screen, bp,
                    onSave = { viewModel.updateElement(screen.id, it); editingElement = null },
                    onMove = { viewModel.moveElement(screen.id, el.id, it) },
                    onDelete = { viewModel.deleteElement(screen.id, el.id); editingElement = null },
                ) { editingElement = null }
            }
            if (editingScreen) ScreenEditor(screen, { n, d -> viewModel.updateScreen(screen.id, n, d); editingScreen = false },
                { viewModel.deleteScreen(screen.id); viewModel.selectedScreen.value = null; editingScreen = false }) { editingScreen = false }
        }
    }
}

@Composable
private fun PhoneFrame(content: @Composable () -> Unit) {
    Surface(
        Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 480.dp),
        shape = RoundedCornerShape(32.dp), color = MaterialTheme.colorScheme.background,
        border = BorderStroke(6.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(VcSpacing.md)) { content() }
    }
}

@Composable
private fun ElementPreview(el: UiElement, bp: Blueprint, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().clip(shape).clickable(onClickLabel = "Editar ${el.label}", onClick = onClick).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        when (el.type) {
            ElementType.TITLE -> Text(el.label, style = MaterialTheme.typography.headlineSmall)
            ElementType.TEXT -> Text(el.label, style = MaterialTheme.typography.bodyMedium)
            ElementType.INPUT, ElementType.PASSWORD -> Surface(
                Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.background, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.CenterStart) {
                    Text(if (el.type == ElementType.PASSWORD) "${el.label}  ••••••" else el.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            ElementType.BUTTON -> Box(
                Modifier.fillMaxWidth().height(46.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(23.dp)),
                contentAlignment = Alignment.Center,
            ) { Text(el.label, color = MaterialTheme.colorScheme.onPrimary, style = MaterialTheme.typography.labelLarge) }
            ElementType.LINK -> Text(el.label, color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
            ElementType.IMAGE -> Box(
                Modifier.fillMaxWidth().height(120.dp).background(MaterialTheme.colorScheme.surfaceVariant, shape),
                contentAlignment = Alignment.Center,
            ) { Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(Icons.Default.Image, null); Text(el.label, style = MaterialTheme.typography.labelSmall) } }
            ElementType.LIST -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(el.label, style = MaterialTheme.typography.titleSmall)
                repeat(3) { Box(Modifier.fillMaxWidth().height(34.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))) }
            }
            ElementType.TOGGLE -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(el.label, Modifier.weight(1f)); Switch(true, null)
            }
        }
        val links = listOfNotNull(
            el.navigateTo?.let { bp.screen(it)?.name }?.let { "→ $it" to MaterialTheme.colorScheme.secondary },
            el.calls?.let { bp.component(it)?.name }?.let { "⚙ $it" to Layer.BACKEND.color() },
        )
        if (links.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) { links.forEach { (t, c) -> VcChip(t, c) } }
        when {
            el.action.isNotBlank() -> Text("“${el.action}”", style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            el.type in NEEDS_ACTION && links.isEmpty() -> Text("Toca para decir qué hace", style = MaterialTheme.typography.labelSmall, color = VcColors.Warning)
        }
    }
}

@Composable
private fun AddElementButton(onAdd: (ElementType) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Button({ open = true }) { Icon(Icons.Default.Add, null); Text(" Añadir elemento") }
        DropdownMenu(open, { open = false }) {
            ElementType.entries.forEach { t -> DropdownMenuItem(text = { Text(t.label) }, onClick = { open = false; onAdd(t) }) }
        }
    }
}

@Composable
private fun ElementEditor(
    el: UiElement, screen: Screen, bp: Blueprint,
    onSave: (UiElement) -> Unit, onMove: (Int) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit,
) {
    var type by remember(el.id) { mutableStateOf(el.type) }
    var label by remember(el.id) { mutableStateOf(el.label) }
    var action by remember(el.id) { mutableStateOf(el.action) }
    var navigateTo by remember(el.id) { mutableStateOf(el.navigateTo) }
    var calls by remember(el.id) { mutableStateOf(el.calls) }
    var data by remember(el.id) { mutableStateOf(el.data) }
    val screens = listOf<String?>(null) + bp.screens.filter { it.id != screen.id }.map { it.id }
    val backend = listOf<String?>(null) + bp.components.filter { it.kind.layer != Layer.FRONTEND }.map { it.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Elemento de «${screen.name}»") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                VcDropdown("Tipo", type, ElementType.entries, { it.label }, Modifier.fillMaxWidth()) { type = it }
                OutlinedTextField(label, { label = it.take(80) }, Modifier.fillMaxWidth(), label = { Text("Texto que se ve") }, singleLine = true)
                OutlinedTextField(action, { action = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("¿Qué hace?") },
                    placeholder = { Text("Ej: inicia sesión con el correo y la contraseña") }, minLines = 2)
                VcDropdown("Lleva a la pantalla", navigateTo, screens, { id -> bp.screen(id)?.name ?: "Ninguna" }, Modifier.fillMaxWidth()) { navigateTo = it }
                VcDropdown("Usa del backend", calls, backend, { id -> bp.component(id)?.let { if (it.name == it.kind.label) it.name else "${it.name} (${it.kind.label})" } ?: "Nada" },
                    Modifier.fillMaxWidth()) { calls = it }
                if (backend.size == 1) Text("Añade piezas de backend en el Diagrama para enlazarlas aquí.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(data, { data = it.take(200) }, Modifier.fillMaxWidth(), label = { Text("Datos que envía o muestra") },
                    placeholder = { Text("Ej: correo, contraseña") })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ onMove(-1) }) { Icon(Icons.Default.ArrowUpward, "Subir") }
                    IconButton({ onMove(1) }) { Icon(Icons.Default.ArrowDownward, "Bajar") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onDelete) { Text("Eliminar", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {
            TextButton({
                onSave(el.copy(type = type, label = label.trim().ifBlank { type.label }, action = action.trim(),
                    navigateTo = navigateTo, calls = calls, data = data.trim()))
            }) { Text("Guardar") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}

@Composable
private fun ScreenEditor(screen: Screen, onSave: (String, String) -> Unit, onDelete: () -> Unit, onDismiss: () -> Unit) {
    var name by remember(screen.id) { mutableStateOf(screen.name) }
    var desc by remember(screen.id) { mutableStateOf(screen.description) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pantalla") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), label = { Text("Nombre") }, singleLine = true)
                OutlinedTextField(desc, { desc = it.take(300) }, Modifier.fillMaxWidth(), label = { Text("¿Para qué sirve?") }, minLines = 2)
                TextButton({ confirmDelete = true }) { Text("Eliminar pantalla", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton({ onSave(name.trim().ifBlank { screen.name }, desc.trim()) }) { Text("Guardar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
    if (confirmDelete) ConfirmDialog("¿Eliminar «${screen.name}»?", "Los botones que llevaban a esta pantalla quedarán sin destino.", "Eliminar",
        { confirmDelete = false; onDelete() }, { confirmDelete = false })
}
