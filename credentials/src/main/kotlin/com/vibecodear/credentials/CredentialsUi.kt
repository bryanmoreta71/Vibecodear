package com.vibecodear.credentials

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.vibecodear.core.IoDispatcher
import com.vibecodear.designsystem.ConfirmDialog
import com.vibecodear.designsystem.EmptyState
import com.vibecodear.designsystem.SectionHeader
import com.vibecodear.designsystem.VcCard
import com.vibecodear.designsystem.VcChip
import com.vibecodear.designsystem.VcColors
import com.vibecodear.designsystem.VcSpacing
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** Asks for fingerprint/face or the device PIN, then runs [onSuccess]. Unlocks the credential key for 30 s. */
@Composable
fun rememberUnlock(): (title: String, onSuccess: () -> Unit) -> Unit {
    val activity = LocalContext.current as FragmentActivity
    return remember(activity) {
        { title, onSuccess ->
            val authenticators = if (Build.VERSION.SDK_INT >= 30) Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
            else Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL // STRONG + PIN isn't supported on Android 10
            BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
            }).authenticate(
                BiometricPrompt.PromptInfo.Builder().setTitle(title).setSubtitle("Vibecodear protege tus claves").setAllowedAuthenticators(authenticators).build(),
            )
        }
    }
}

data class EditorState(val id: String? = null, val name: String = "", val provider: String = "", val environment: Environment = Environment.DEVELOPMENT)

@HiltViewModel
class CredentialsViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repo: CredentialRepository,
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ViewModel() {
    val projectId: String = checkNotNull(savedStateHandle["projectId"])
    val credentials = repo.observe(projectId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val message = MutableStateFlow<String?>(null)
    val revealed = MutableStateFlow<Pair<String, String>?>(null)

    fun save(e: EditorState, value: String, done: () -> Unit) = run {
        repo.save(projectId, e.id, e.name, e.provider, e.environment, value)
        done()
    }

    fun reveal(id: String) = run {
        revealed.value = id to repo.reveal(id)
        kotlinx.coroutines.delay(20_000) // hide again automatically
        if (revealed.value?.first == id) revealed.value = null
    }

    fun copy(id: String, name: String) = run {
        val value = repo.reveal(id)
        val clip = ClipData.newPlainText(name, value).apply {
            // Keeps the value out of the clipboard preview (constant ClipDescription.EXTRA_IS_SENSITIVE, API 33).
            description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        message.value = "$name copiado"
    }

    fun delete(id: String) = run { repo.delete(id) }

    fun writeEnv(environment: Environment, uri: android.net.Uri) = run {
        val text = repo.envFile(projectId, environment)
        withContext(io) {
            // "w" on a new document from the picker: never overwrites an existing .env silently.
            (context.contentResolver.openOutputStream(uri, "w") ?: error("No se pudo abrir el destino")).use { it.write(text.toByteArray()) }
        }
        message.value = ".env de ${environment.label} guardado"
    }

    private fun run(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) {
                message.value = when (e) {
                    is CredentialException, is AuthRequiredException -> e.message
                    else -> "Error: ${e.message}"
                }
            }
        }
    }
}

/** Credentials tab. [requested] = variables the coding agent reported it needs (name to purpose). */
@Composable
fun CredentialsTab(requested: List<Pair<String, String>>, viewModel: CredentialsViewModel = hiltViewModel()) {
    val list by viewModel.credentials.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val revealed by viewModel.revealed.collectAsStateWithLifecycle()
    val unlock = rememberUnlock()
    var editor by remember { mutableStateOf<EditorState?>(null) }
    var deleting by remember { mutableStateOf<CredentialInfo?>(null) }
    var envFor by rememberSaveable { mutableStateOf<Environment?>(null) }
    var envWarning by remember { mutableStateOf<Environment?>(null) }
    val envLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val env = envFor
        if (uri != null && env != null) unlock("Generar .env") { viewModel.writeEnv(env, uri) }
    }
    val items = list ?: return
    val missing = requested.filter { (name, _) -> items.none { it.name == name } }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(VcSpacing.lg), verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
        item {
            Text(
                "Tus API keys y variables de entorno, cifradas en este teléfono. La IA solo recibe los nombres (en .env.example), nunca los valores.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        message?.let { item { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium) } }
        if (missing.isNotEmpty()) {
            item { SectionHeader("La IA necesita estas variables") }
            items(missing, key = { "m-" + it.first }) { (name, purpose) ->
                VcCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(name, fontFamily = FontFamily.Monospace, color = VcColors.Warning)
                            if (purpose.isNotBlank()) Text(purpose, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton({ editor = EditorState(name = name) }) { Text("Añadir") }
                    }
                }
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("Guardadas")
                TextButton({ editor = EditorState() }) { Icon(Icons.Default.Add, null); Text(" Añadir") }
            }
        }
        if (items.isEmpty()) item { EmptyState(Icons.Default.Key, "Sin credenciales", "Añade las claves que necesitará tu proyecto.") }
        items(items, key = { it.id }) { c ->
            VcCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(c.name, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.xs)) {
                            VcChip(c.environment.label)
                            if (c.provider.isNotBlank()) VcChip(c.provider, MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    IconButton({ unlock("Ver ${c.name}") { viewModel.reveal(c.id) } }) { Icon(Icons.Default.Visibility, "Ver") }
                    IconButton({ unlock("Copiar ${c.name}") { viewModel.copy(c.id, c.name) } }) { Icon(Icons.Default.ContentCopy, "Copiar") }
                    IconButton({ deleting = c }) { Icon(Icons.Default.Delete, "Eliminar", tint = MaterialTheme.colorScheme.error) }
                }
                if (revealed?.first == c.id) {
                    Text(revealed!!.second, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
                TextButton({ editor = EditorState(c.id, c.name, c.provider, c.environment) }) { Text("Reemplazar valor") }
            }
        }
        if (items.isNotEmpty()) {
            item { SectionHeader("Generar archivo .env") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                    Environment.entries.filter { e -> items.any { it.environment == e } }.forEach { e ->
                        OutlinedButton({ envWarning = e }) { Icon(Icons.Default.Save, null); Text(" ${e.label}") }
                    }
                }
            }
        }
    }

    editor?.let { e -> CredentialEditor(e, onDismiss = { editor = null }) { state, value ->
        unlock("Guardar ${state.name}") { viewModel.save(state, value) { editor = null } }
    } }
    deleting?.let { c ->
        ConfirmDialog("¿Eliminar ${c.name}?", "El valor se borrará de este teléfono.", "Eliminar",
            onConfirm = { viewModel.delete(c.id); deleting = null }, onDismiss = { deleting = null })
    }
    envWarning?.let { e ->
        ConfirmDialog(
            "Archivo con secretos",
            "El .env tendrá tus claves en texto plano. Guárdalo solo en la carpeta de tu proyecto y comprueba que .env está en .gitignore. Nunca lo subas a Git.",
            "Elegir carpeta", destructive = false,
            onConfirm = { envWarning = null; envFor = e; envLauncher.launch(".env") }, onDismiss = { envWarning = null },
        )
    }
}

@Composable
private fun CredentialEditor(initial: EditorState, onDismiss: () -> Unit, onSave: (EditorState, String) -> Unit) {
    var s by remember { mutableStateOf(initial) }
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == null) "Nueva credencial" else "Reemplazar ${initial.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(VcSpacing.sm)) {
                OutlinedTextField(s.name, { s = s.copy(name = it.uppercase().replace(' ', '_')) }, label = { Text("Nombre (STRIPE_SECRET_KEY)") },
                    singleLine = true, enabled = initial.id == null)
                OutlinedTextField(s.provider, { s = s.copy(provider = it) }, label = { Text("Proveedor (opcional)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(VcSpacing.xs)) {
                    Environment.entries.forEach { e ->
                        FilterChip(s.environment == e, { if (initial.id == null) s = s.copy(environment = e) }, label = { Text(e.label) })
                    }
                }
                OutlinedTextField(value, { value = it }, label = { Text("Valor") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
            }
        },
        confirmButton = { Button({ onSave(s, value) }, enabled = s.name.isNotBlank() && value.isNotEmpty()) { Text("Guardar") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancelar") } },
    )
}
