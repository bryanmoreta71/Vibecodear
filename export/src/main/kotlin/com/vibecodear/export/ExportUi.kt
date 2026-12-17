package com.vibecodear.export

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vibecodear.core.IoDispatcher
import com.vibecodear.designsystem.VcSpacing
import com.vibecodear.projects.domain.Project
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

enum class ExportFormat(val extension: String, val mime: String) { JSON("json", "application/json"), MARKDOWN("md", "text/markdown") }

@HiltViewModel
class ExportViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    val message = MutableStateFlow<String?>(null)

    /** Writes to a document the user picked through the Storage Access Framework; nothing else is touched. */
    fun export(project: Project, format: ExportFormat, uri: Uri) {
        viewModelScope.launch {
            message.value = try {
                val text = when (format) {
                    ExportFormat.JSON -> ProjectFormats.toJson(project).also(ProjectFormats::parse) // validate before writing
                    ExportFormat.MARKDOWN -> ProjectFormats.toMarkdown(project)
                }
                withContext(io) {
                    val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No se pudo abrir el destino")
                    out.use { it.write(text.toByteArray()) }
                }
                "Exportado: ${uri.lastPathSegment ?: format.extension}"
            } catch (e: Exception) {
                "Error al exportar: ${e.message}"
            }
        }
    }
}

@Composable
fun ProjectExportActions(project: Project, viewModel: ExportViewModel = hiltViewModel()) {
    val message by viewModel.message.collectAsStateWithLifecycle()
    val json = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.JSON.mime)) { uri ->
        uri?.let { viewModel.export(project, ExportFormat.JSON, it) }
    }
    val md = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(ExportFormat.MARKDOWN.mime)) { uri ->
        uri?.let { viewModel.export(project, ExportFormat.MARKDOWN, it) }
    }
    Column(verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
            OutlinedButton({ json.launch(ProjectFormats.fileName(project, "json")) }) {
                Icon(Icons.Default.Code, null); Text("  JSON")
            }
            OutlinedButton({ md.launch(ProjectFormats.fileName(project, "md")) }) {
                Icon(Icons.Default.Description, null); Text("  Markdown")
            }
        }
        message?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
