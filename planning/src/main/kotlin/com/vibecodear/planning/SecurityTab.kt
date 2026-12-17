package com.vibecodear.planning

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import com.vibecodear.blueprint.Blueprint
import com.vibecodear.blueprint.ClaimStatus
import com.vibecodear.blueprint.EVIDENCE_REQUIRED
import com.vibecodear.blueprint.Progress
import com.vibecodear.blueprint.SecurityControl
import com.vibecodear.blueprint.SecurityStatus
import com.vibecodear.blueprint.Severity
import com.vibecodear.designsystem.ConfirmDialog
import com.vibecodear.designsystem.SectionHeader
import com.vibecodear.designsystem.VcCard
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcDropdown
import com.vibecodear.designsystem.VcSpacing

internal fun SecurityStatus.color() = when (this) {
    SecurityStatus.PASSED -> VcColors.Success
    SecurityStatus.ACCEPTED_WITH_RISK -> VcColors.Secondary
    SecurityStatus.FAILED -> VcColors.Danger
    SecurityStatus.NOT_VERIFIED, SecurityStatus.PENDING -> VcColors.Warning
    SecurityStatus.NOT_STARTED -> VcColors.Muted
}

internal fun Severity.color() = when (this) {
    Severity.CRITICAL, Severity.HIGH -> VcColors.Danger
    Severity.MEDIUM -> VcColors.Warning
    Severity.LOW -> VcColors.Muted
}

private enum class SecFilter(val label: String, val test: (SecurityControl) -> Boolean) {
    ALL("Todos", { true }),
    OPEN("Por verificar", { it.status !in EVIDENCE_REQUIRED && it.status != SecurityStatus.FAILED }),
    FAILED("Con fallos", { it.status == SecurityStatus.FAILED }),
    DONE("Verificados", { it.status in EVIDENCE_REQUIRED }),
}

/**
 * Seguridad tab: the controls suggested for this project. The agent's claim is shown apart from the owner's
 * status; only the owner marks a control verified, and only with evidence.
 */
@Composable
fun SecurityTab(onOpenDiagram: () -> Unit, viewModel: PlanningViewModel = hiltViewModel()) {
    val context = LocalContext.current
    PlanGate(viewModel, onOpenDiagram) { state, bp ->
        var filter by rememberSaveable { mutableStateOf(SecFilter.OPEN) }
        var open by rememberSaveable { mutableStateOf<String?>(null) }
        var adding by remember { mutableStateOf(false) }
        val verified = bp.security.count { it.status in EVIDENCE_REQUIRED }
        LazyColumn(contentPadding = PaddingValues(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
            item {
                VcCard(Modifier.fillMaxWidth()) {
                    Text("Verificados por ti: $verified de ${bp.security.size}", style = MaterialTheme.typography.titleMedium)
                    LinearProgressIndicator({ if (bp.security.isEmpty()) 0f else verified / bp.security.size.toFloat() }, Modifier.fillMaxWidth(), color = VcColors.Success)
                    Text("Sugerencias según OWASP para tu tipo de app y sus piezas. La IA solo puede decir que algo está hecho: " +
                        "tú lo marcas como verificado cuando tengas la prueba (un test, un archivo, una revisión).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button({ viewModel.auditPrompt()?.let { copyText(context, "Auditoría de seguridad", it) } }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.ContentCopy, null); Text("  Copiar pedido de auditoría para la IA")
                    }
                    OutlinedButton({ adding = true }, Modifier.fillMaxWidth()) { Icon(Icons.Default.Add, null); Text("  Añadir control propio") }
                }
            }
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                    SecFilter.entries.forEach { f ->
                        FilterChip(filter == f, { filter = f }, { Text("${f.label} (${bp.security.count(f.test)})") })
                    }
                }
            }
            items(bp.security.filter(filter.test).sortedBy { it.severity.ordinal }, key = { it.id }) { c ->
                val claim = state.progress?.claim(c)
                VcCard(Modifier.fillMaxWidth(), onClick = { open = c.id }) {
                    Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.xs), verticalAlignment = Alignment.CenterVertically) {
                        VcChip(c.id)
                        VcChip(c.severity.label, c.severity.color())
                        VcChip(c.status.label, c.status.color())
                    }
                    Text(c.title, style = MaterialTheme.typography.titleSmall)
                    Text(c.category, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    claim?.let { Text("IA: ${it.status.label}", style = MaterialTheme.typography.labelSmall, color = claimColor(it.status)) }
                }
            }
        }
        open?.let { id -> bp.security.firstOrNull { it.id == id } }?.let { c -> ControlSheet(c, bp, state.progress, viewModel) { open = null } }
        if (adding) AddControlDialog({ adding = false }) { t, r, s -> viewModel.addControl(t, r, s); adding = false }
    }
}

private fun claimColor(s: ClaimStatus) = when (s) {
    ClaimStatus.IMPLEMENTED -> VcColors.Success
    ClaimStatus.PARTIAL -> VcColors.Warning
    ClaimStatus.NOT_IMPLEMENTED -> VcColors.Danger
    ClaimStatus.NOT_APPLICABLE -> VcColors.Muted
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ControlSheet(c: SecurityControl, bp: Blueprint, progress: Progress?, vm: PlanningViewModel, onDismiss: () -> Unit) {
    var status by remember(c.id) { mutableStateOf(c.status) }
    var evidence by remember(c.id) { mutableStateOf(c.evidence) }
    var error by remember(c.id) { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = VcSpacing.lg, end = VcSpacing.lg, bottom = VcSpacing.xl),
            verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
            Text("${c.id} · ${c.title}", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.xs)) { VcChip(c.category); VcChip(c.severity.label, c.severity.color()) }
            Labeled("Qué hay que cumplir", c.requirement)
            Labeled("Por qué", c.rationale)
            Labeled("Cómo verificarlo", c.verification)
            if (c.componentIds.isNotEmpty()) Labeled("Piezas", c.componentIds.mapNotNull { bp.component(it)?.name }.joinToString(", "))
            if (c.references.isNotEmpty()) Labeled("Referencias", c.references.joinToString(" · "))

            SectionHeader("Lo que dice la IA")
            val claim = progress?.claim(c)
            if (claim == null) Text("Sin informe de la IA para este control.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                VcChip(claim.status.label, claimColor(claim.status))
                if (claim.evidence.isNotBlank()) Text(claim.evidence, style = MaterialTheme.typography.bodySmall)
                Text("Es lo que la IA afirma; revísalo antes de verificar.", style = MaterialTheme.typography.labelSmall, color = VcColors.Warning)
            }

            SectionHeader("Tu revisión")
            VcDropdown("Estado", status, SecurityStatus.entries, { it.label }, Modifier.fillMaxWidth()) { status = it; error = null }
            OutlinedTextField(
                evidence, { evidence = it.take(2_000); error = null }, Modifier.fillMaxWidth(),
                label = { Text(if (status in EVIDENCE_REQUIRED) "Evidencia (obligatoria)" else "Evidencia o notas") },
                placeholder = { Text("Ej: test AuthRateLimitTest, archivo server/auth.kt, revisé la config") },
                isError = error != null, supportingText = error?.let { { Text(it) } }, minLines = 2,
            )
            Button({ error = vm.review(c, status, evidence); if (error == null) onDismiss() }, Modifier.fillMaxWidth()) { Text("Guardar revisión") }
            if (c.custom) TextButton({ confirmDelete = true }) { Text("Eliminar control propio", color = MaterialTheme.colorScheme.error) }
        }
    }
    if (confirmDelete) ConfirmDialog("¿Eliminar ${c.id}?", "Es un control que añadiste tú.", "Eliminar",
        { confirmDelete = false; vm.deleteControl(c.id); onDismiss() }, { confirmDelete = false })
}

@Composable
private fun Labeled(label: String, text: String) {
    if (text.isBlank()) return
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AddControlDialog(onDismiss: () -> Unit, onAdd: (String, String, Severity) -> Unit) {
    var title by remember { mutableStateOf("") }
    var requirement by remember { mutableStateOf("") }
    var severity by remember { mutableStateOf(Severity.MEDIUM) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Control de seguridad propio") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                OutlinedTextField(title, { title = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Título") }, singleLine = true)
                OutlinedTextField(requirement, { requirement = it.take(1_000) }, Modifier.fillMaxWidth(), label = { Text("Qué hay que cumplir") }, minLines = 2)
                VcDropdown("Gravedad", severity, Severity.entries, { it.label }, Modifier.fillMaxWidth()) { severity = it }
            }
        },
        confirmButton = { TextButton({ onAdd(title, requirement, severity) }, enabled = title.isNotBlank() && requirement.isNotBlank()) { Text("Añadir") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
