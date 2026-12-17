package com.vibecodear.credentials

import android.database.sqlite.SQLiteConstraintException
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import com.vibecodear.core.Clock
import com.vibecodear.database.AuditDao
import com.vibecodear.database.AuditEventEntity
import com.vibecodear.database.CredentialDao
import com.vibecodear.database.CredentialEntity
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.KeyStore
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

enum class Environment(val label: String) { DEVELOPMENT("Desarrollo"), STAGING("Pruebas"), PRODUCTION("Producción") }

/** What the UI may see of a credential: never the value. */
data class CredentialInfo(val id: String, val name: String, val provider: String, val environment: Environment, val updatedAt: Long)

class CredentialException(message: String) : Exception(message)

/** The user must unlock (fingerprint / face / PIN) before values can be read or written. */
class AuthRequiredException : Exception("Desbloquea con tu huella o PIN para continuar")

@Singleton
class CredentialRepository @Inject constructor(
    private val dao: CredentialDao,
    private val audit: AuditDao,
    @Named(CREDENTIAL_CIPHER) private val cipher: SecretCipher,
    private val clock: Clock,
) {
    fun observe(projectId: String): Flow<List<CredentialInfo>> = dao.observe(projectId).map { list -> list.map { it.info() } }

    /** Names, providers and environments for .env.example and the agent package. */
    suspend fun names(projectId: String): List<CredentialInfo> = dao.list(projectId).map { it.info() }

    /** Creates or replaces a value. Requires a recent unlock. */
    suspend fun save(projectId: String, id: String?, name: String, provider: String, environment: Environment, value: String): String {
        val clean = name.trim()
        if (!NAME.matches(clean)) throw CredentialException("Usa MAYÚSCULAS, números y _ (por ejemplo STRIPE_SECRET_KEY)")
        if (value.isEmpty()) throw CredentialException("El valor está vacío")
        val existing = id?.let { dao.get(it) }
        val now = clock.now()
        val entity = CredentialEntity(
            id = existing?.id ?: UUID.randomUUID().toString(), projectId = projectId, name = clean,
            provider = provider.trim().take(60), environment = environment.name,
            encryptedValue = crypto { cipher.encrypt(value) },
            createdAt = existing?.createdAt ?: now, updatedAt = now,
        )
        val clash = dao.find(projectId, clean, environment.name)
        if (clash != null && clash.id != existing?.id) throw CredentialException("Ya existe $clean en ${environment.label}")
        try {
            if (existing == null) dao.insert(entity) else dao.update(entity)
        } catch (e: SQLiteConstraintException) {
            throw CredentialException("Ya existe $clean en ${environment.label}")
        }
        log(projectId, if (existing == null) "Credencial añadida: $clean (${environment.label})" else "Credencial reemplazada: $clean (${environment.label})")
        return entity.id
    }

    /** Decrypts one value. Requires a recent unlock. */
    suspend fun reveal(id: String): String {
        val e = dao.get(id) ?: throw CredentialException("La credencial ya no existe")
        return crypto { cipher.decrypt(e.encryptedValue) }.also { log(e.projectId, "Credencial consultada: ${e.name}") }
    }

    suspend fun delete(id: String) {
        val e = dao.get(id) ?: return
        dao.delete(id)
        log(e.projectId, "Credencial eliminada: ${e.name} (${e.environment})")
    }

    /** Contents of a .env file for one environment. Requires a recent unlock. */
    suspend fun envFile(projectId: String, environment: Environment): String {
        val list = dao.list(projectId).filter { it.environment == environment.name }
        if (list.isEmpty()) throw CredentialException("No hay credenciales en ${environment.label}")
        val body = list.joinToString("\n", postfix = "\n") { "${it.name}=${quote(crypto { cipher.decrypt(it.encryptedValue) })}" }
        log(projectId, "Archivo .env generado (${environment.label}, ${list.size} variables)")
        return "# Generado por Vibecodear (${environment.label}). Contiene secretos: no lo subas a Git.\n$body"
    }

    private suspend fun log(projectId: String, message: String) =
        audit.insert(AuditEventEntity(projectId = projectId, at = clock.now(), type = "CREDENTIAL", message = message))

    private inline fun <T> crypto(block: () -> T): T = try {
        block()
    } catch (e: UserNotAuthenticatedException) {
        throw AuthRequiredException()
    } catch (e: KeyPermanentlyInvalidatedException) {
        throw CredentialException("La seguridad del teléfono cambió y las claves guardadas ya no se pueden leer. Vuelve a introducirlas.")
    } catch (e: java.security.InvalidAlgorithmParameterException) {
        // Keystore refuses auth-bound keys when the device has no secure lock screen.
        throw CredentialException("Activa un bloqueo de pantalla (PIN, patrón o huella) para guardar credenciales.")
    }

    private fun CredentialEntity.info() = CredentialInfo(
        id, name, provider, Environment.entries.firstOrNull { it.name == environment } ?: Environment.DEVELOPMENT, updatedAt,
    )

    companion object {
        const val CREDENTIAL_CIPHER = "credential_cipher"
        private val NAME = Regex("^[A-Z][A-Z0-9_]{0,63}$")

        /** dotenv quoting: plain when safe, otherwise double quotes with escapes. */
        internal fun quote(v: String): String =
            if (v.matches(Regex("^[A-Za-z0-9_./:@+-]*$"))) v
            else "\"" + v.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\""
    }
}

@Module
@InstallIn(SingletonComponent::class)
object CredentialsModule {
    private const val ALIAS = "vibecodear_credentials"
    const val AUTH_SECONDS = 30

    /** AES-256-GCM key that only works for [AUTH_SECONDS] after the user unlocks with biometrics or device PIN. */
    @Provides
    @Singleton
    @Named(CredentialRepository.CREDENTIAL_CIPHER)
    fun cipher(): SecretCipher = SecretCipher {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setUserAuthenticationRequired(true)
                    .apply {
                        if (Build.VERSION.SDK_INT >= 30) {
                            setUserAuthenticationParameters(AUTH_SECONDS, KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL)
                        } else {
                            @Suppress("DEPRECATION")
                            setUserAuthenticationValidityDurationSeconds(AUTH_SECONDS)
                        }
                    }
                    .build(),
            )
        }.generateKey()
    }
}
