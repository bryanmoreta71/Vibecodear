package com.vibecodear.github

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vibecodear.designsystem.EmptyState
import com.vibecodear.designsystem.LoadingState
import com.vibecodear.designsystem.SectionHeader
import com.vibecodear.designsystem.VcCard
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcSpacing

// Fine-grained token page, pre-filled: the user only picks the repos and confirms.
private const val NEW_TOKEN_URL =
    "https://github.com/settings/personal-access-tokens/new?name=Vibecodear&description=Subir%20especificaciones%20desde%20Vibecodear&contents=write"
private const val NEW_REPO_URL = "https://github.com/new"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GitHubScreen(onBack: () -> Unit, viewModel: GitHubViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val open = { url: String -> context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    val saveZip = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri?.let { viewModel.exportZip(context.contentResolver, it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Subir a GitHub") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") } },
                actions = {
                    if (state.files.isNotEmpty()) IconButton({ saveZip.launch("vibecodear-${state.projectName.lowercase().filter { it.isLetterOrDigit() }.ifEmpty { "paquete" }}.zip") }) {
                        Icon(Icons.Default.Download, "Descargar paquete .zip")
                    }
                    if (state.login != null) IconButton(viewModel::load) { Icon(Icons.Default.Refresh, "Actualizar repos") }
                },
            )
        },
        bottomBar = {
            if (state.login != null && !state.loading) PushBar(state, onPush = viewModel::push, onOpen = open)
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            state.notice?.let {
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(it, Modifier.padding(VcSpacing.lg), color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
            state.error?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                    Text(it, Modifier.padding(VcSpacing.lg), color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
            when {
                state.loading -> LoadingState()
                state.login == null -> ConnectCard(state.connecting, onConnect = viewModel::connect, onOpen = open)
                else -> RepoPicker(state, viewModel, onOpen = open)
            }
        }
    }
}

@Composable
private fun ConnectCard(connecting: Boolean, onConnect: (String) -> Unit, onOpen: (String) -> Unit) {
    var token by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(VcSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(VcSpacing.md),
    ) {
        Text("Conecta tu cuenta", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Vibecodear sube las instrucciones y la arquitectura de tu proyecto al repositorio que elijas, " +
                "para que Claude Code las tenga listas al abrir una sesión.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        VcCard {
            Step(1, "Crea un token en GitHub", "En «Repository access» elige tus repos. El permiso «Contents: Read and write» ya viene marcado.")
            OutlinedButton({ onOpen(NEW_TOKEN_URL) }) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, null)
                Text("  Abrir GitHub")
            }
        }
        VcCard {
            Step(2, "Pega el token aquí", "Se guarda cifrado en este teléfono y solo se envía a GitHub.")
            OutlinedTextField(
                token, { token = it },
                label = { Text("Token (github_pat_…)") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            Button({ onConnect(token) }, enabled = token.isNotBlank() && !connecting, modifier = Modifier.fillMaxWidth()) {
                Text(if (connecting) "Comprobando…" else "Conectar")
            }
        }
    }
}

@Composable
private fun Step(n: Int, title: String, body: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm), verticalAlignment = Alignment.CenterVertically) {
        VcChip(n.toString(), MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleSmall)
    }
    Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun RepoPicker(state: GitHubState, viewModel: GitHubViewModel, onOpen: (String) -> Unit) {
    LazyColumn(contentPadding = PaddingValues(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Conectado como ", color = MaterialTheme.colorScheme.onSurfaceVariant)
                VcChip("@${state.login}", MaterialTheme.colorScheme.primary)
            }
        }
        item {
            OutlinedTextField(
                state.query, viewModel::setQuery, singleLine = true,
                leadingIcon = { Icon(Icons.Default.Search, null) }, placeholder = { Text("Buscar repositorio") },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Elige el repositorio")
                TextButton({ onOpen(NEW_REPO_URL) }) { Icon(Icons.Default.Add, null); Text(" Crear en GitHub") }
            }
        }
        if (state.visibleRepos.isEmpty()) item {
            EmptyState(
                Icons.Default.CloudUpload, "No hay repositorios",
                "Crea uno en GitHub y dale acceso al token; luego toca actualizar arriba.",
            )
        }
        items(state.visibleRepos, key = { it.fullName }) { repo ->
            val selected = repo.fullName == state.selected
            VcCard(Modifier.fillMaxWidth().selectable(selected, onClick = { viewModel.select(repo.fullName) })) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected, onClick = null)
                    Column(Modifier.weight(1f).padding(start = VcSpacing.sm)) {
                        Text(repo.fullName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        repo.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (repo.private) Icon(Icons.Default.Lock, "Privado", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item {
            SectionHeader("Qué se sube")
            VcCard {
                state.files.forEach { f ->
                    Text(
                        f.path + if (!f.overwrite) "  (solo si no existe)" else "",
                        style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    )
                }
                HorizontalDivider()
                Text(
                    "Un solo commit en la rama principal. El resto de archivos del repo no se toca. Nunca se suben secretos.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun PushBar(state: GitHubState, onPush: () -> Unit, onOpen: (String) -> Unit) {
    Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
            when (val r = state.result) {
                is PushResult.Pushed -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = VcColors.Success)
                        Text("  Subido a ${state.selected} (${r.branch})", style = MaterialTheme.typography.titleSmall)
                    }
                    Text("Abre una sesión de Claude Code con este repo y ya tendrá todo listo.", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton({ onOpen(r.commitUrl) }) { Text("Ver en GitHub") }
                }
                PushResult.NoChanges -> Text("El repo ya estaba al día. No hacía falta subir nada.", style = MaterialTheme.typography.bodyMedium)
                null -> Unit
            }
            if (state.pushing) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(onPush, enabled = state.selected != null && !state.pushing, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.CloudUpload, null)
                Text(
                    when {
                        state.pushing -> "  Subiendo…"
                        state.selected == null -> "  Elige un repositorio"
                        else -> "  Subir a ${state.selected!!.substringAfter('/')}"
                    },
                )
            }
        }
    }
}


/** Account row for the settings screen. */
@Composable
fun GitHubAccountSection(viewModel: GitHubAccountViewModel = hiltViewModel()) {
    val connected by viewModel.connected.collectAsStateWithLifecycle()
    val login by viewModel.login.collectAsStateWithLifecycle()
    VcCard {
        if (!connected) {
            Text("Sin conectar", style = MaterialTheme.typography.titleSmall)
            Text("Se conecta desde un proyecto con «Subir a GitHub».", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            Text(login?.let { "Conectado como @$it" } ?: "Conectado", style = MaterialTheme.typography.titleSmall)
            Text("El token está cifrado en este teléfono.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(viewModel::disconnect) { Text("Desconectar", color = MaterialTheme.colorScheme.error) }
        }
    }
}
