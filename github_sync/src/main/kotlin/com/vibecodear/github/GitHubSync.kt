package com.vibecodear.github

import android.content.Context
import com.vibecodear.agent.AgentFile
import com.vibecodear.core.IoDispatcher
import com.vibecodear.credentials.SecretStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** App-facing GitHub integration: token kept in the encrypted vault, one linked repo remembered per project. */
@Singleton
class GitHubSync @Inject constructor(
    @ApplicationContext context: Context,
    private val vault: SecretStore,
    @IoDispatcher private val io: CoroutineDispatcher,
) {
    private val client = GitHubClient(UrlConnectionTransport)
    private val links = context.getSharedPreferences("github_links", Context.MODE_PRIVATE)

    suspend fun isConnected() = vault.get(TOKEN) != null

    /** Validates the token against GitHub before storing it. Returns the account login. */
    suspend fun connect(token: String): String = withContext(io) {
        val clean = token.trim()
        require(clean.isNotEmpty()) { "Pega el token" }
        client.login(clean).also { vault.put(TOKEN, clean) }
    }

    suspend fun disconnect() = vault.remove(TOKEN)

    suspend fun login(): String = withContext(io) { client.login(token()) }

    suspend fun repos(): List<GitHubRepo> = withContext(io) { client.repos(token()) }

    suspend fun push(repo: String, files: List<AgentFile>, message: String): PushResult = withContext(io) {
        client.push(token(), repo, files, message)
    }

    fun linkedRepo(projectId: String): String? = links.getString(projectId, null)

    fun link(projectId: String, repo: String) = links.edit().putString(projectId, repo).apply()

    private suspend fun token() = vault.get(TOKEN) ?: throw GitHubException("Conecta tu cuenta de GitHub primero.")

    private companion object {
        const val TOKEN = "github_token"
    }
}
