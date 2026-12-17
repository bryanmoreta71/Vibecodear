package com.vibecodear.credentials

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/** AES-256-GCM with a random IV per value; output is IV ‖ ciphertext+tag. */
class SecretCipher(private val key: () -> SecretKey) {
    fun encrypt(plain: String): ByteArray {
        val c = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return c.iv + c.doFinal(plain.toByteArray())
    }

    fun decrypt(data: ByteArray): String {
        require(data.size > IV_SIZE) { "Dato cifrado inválido" }
        val c = Cipher.getInstance(TRANSFORMATION)
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, IV_SIZE))
        return String(c.doFinal(data, IV_SIZE, data.size - IV_SIZE))
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
    }
}

/**
 * Local secret vault. The AES key is generated inside Android Keystore and never leaves it;
 * only ciphertext is written to disk, and app backup is disabled (see data_extraction_rules).
 * shortcut: no biometric prompt yet, add setUserAuthenticationRequired when the full credentials vault lands (phase 4).
 */
@Singleton
class SecretStore @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)
    private val cipher = SecretCipher(::keystoreKey)

    suspend fun put(name: String, value: String) = withContext(Dispatchers.IO) {
        prefs.edit().putString(name, Base64.encodeToString(cipher.encrypt(value), Base64.NO_WRAP)).apply()
    }

    /** Returns null if absent or if it can no longer be decrypted (e.g. Keystore key was wiped). */
    suspend fun get(name: String): String? = withContext(Dispatchers.IO) {
        val stored = prefs.getString(name, null) ?: return@withContext null
        runCatching { cipher.decrypt(Base64.decode(stored, Base64.NO_WRAP)) }.getOrNull()
    }

    suspend fun remove(name: String) = withContext(Dispatchers.IO) { prefs.edit().remove(name).apply() }

    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
        }.generateKey()
    }

    private companion object {
        const val ALIAS = "vibecodear_vault"
    }
}
